using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Threading.Tasks;

namespace KotibDesktop
{
    public class TaskItem
    {
        public string Id = "";
        public string Url = "";
        public string Title = "";
        public bool Done;
        public DateTime? Date;
        public string Time;
        public int Priority;
        public string Tag = "";
        public string Repeat = "";
    }

    /// <summary>Notion API (2022-06-28) — "Kotib vazifalar" va "Kotib holati" bazalari</summary>
    public class NotionClient
    {
        private static readonly HttpClient Http = new HttpClient { Timeout = TimeSpan.FromSeconds(20) };
        private static readonly string[] Prio = { "Oddiy", "O'rta", "Muhim" };
        private static readonly Dictionary<string, string> RepeatNames = new Dictionary<string, string>
        {
            { "DAILY", "Har kuni" }, { "WORKDAYS", "Ish kunlari" }, { "WEEKLY", "Har hafta" }, { "MONTHLY", "Har oy" },
        };

        private readonly string token;
        public NotionClient(string token) { this.token = token.Trim(); }

        private async Task<JsonNode> Call(HttpMethod method, string path, JsonNode body = null)
        {
            using var req = new HttpRequestMessage(method, "https://api.notion.com/v1" + path);
            req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
            req.Headers.Add("Notion-Version", "2022-06-28");
            if (body != null) req.Content = new StringContent(body.ToJsonString(), Encoding.UTF8, "application/json");
            using var res = await Http.SendAsync(req).ConfigureAwait(false);
            string text = await res.Content.ReadAsStringAsync().ConfigureAwait(false);
            if (!res.IsSuccessStatusCode)
            {
                string msg = text;
                try { msg = JsonNode.Parse(text)?["message"]?.GetValue<string>() ?? text; } catch { }
                throw new Exception("Notion " + (int)res.StatusCode + ": " + msg);
            }
            return string.IsNullOrWhiteSpace(text) ? new JsonObject() : JsonNode.Parse(text);
        }

        private async Task<List<JsonNode>> QueryAll(string db, JsonNode filter = null)
        {
            var list = new List<JsonNode>();
            string cursor = null;
            do
            {
                var body = new JsonObject { ["page_size"] = 100 };
                if (filter != null) body["filter"] = filter;
                if (cursor != null) body["start_cursor"] = cursor;
                var r = await Call(HttpMethod.Post, "/databases/" + db + "/query", body).ConfigureAwait(false);
                if (r["results"] is JsonArray arr) foreach (var p in arr) list.Add(p);
                cursor = (r["has_more"]?.GetValue<bool>() ?? false) ? r["next_cursor"]?.GetValue<string>() : null;
            } while (cursor != null);
            return list;
        }

        private static string Plain(JsonNode arr)
        {
            if (arr is not JsonArray a) return "";
            var sb = new StringBuilder();
            foreach (var x in a) sb.Append(x?["plain_text"]?.GetValue<string>() ?? "");
            return sb.ToString();
        }

        private static JsonArray Text(string s) =>
            string.IsNullOrEmpty(s) ? new JsonArray() : new JsonArray(new JsonObject { ["text"] = new JsonObject { ["content"] = s } });

        /// <summary>Bajarilmagan barcha vazifalar + bugungi bajarilganlar</summary>
        public async Task<List<TaskItem>> GetTasks(string db)
        {
            string today = DateTime.Today.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
            var filter = new JsonObject
            {
                ["or"] = new JsonArray(
                    new JsonObject { ["property"] = "Bajarildi", ["checkbox"] = new JsonObject { ["equals"] = false } },
                    new JsonObject { ["property"] = "Sana", ["date"] = new JsonObject { ["equals"] = today } }
                ),
            };
            var pages = await QueryAll(db, filter).ConfigureAwait(false);
            var result = new List<TaskItem>();
            foreach (var page in pages)
            {
                var p = page["properties"];
                if (p == null) continue;
                var t = new TaskItem
                {
                    Id = page["id"]?.GetValue<string>() ?? "",
                    Url = page["url"]?.GetValue<string>() ?? "",
                    Title = Plain(p["Vazifa"]?["title"]),
                    Done = p["Bajarildi"]?["checkbox"]?.GetValue<bool>() ?? false,
                    Tag = p["Teg"]?["select"]?["name"]?.GetValue<string>() ?? "",
                };
                string prio = p["Muhimlik"]?["select"]?["name"]?.GetValue<string>();
                t.Priority = Math.Max(0, Array.IndexOf(Prio, prio));
                string rep = p["Takror"]?["select"]?["name"]?.GetValue<string>();
                t.Repeat = RepeatNames.FirstOrDefault(kv => kv.Value == rep).Key ?? "";
                string start = p["Sana"]?["date"]?["start"]?.GetValue<string>();
                if (!string.IsNullOrEmpty(start))
                {
                    if (start.Contains('T') && DateTimeOffset.TryParse(start, CultureInfo.InvariantCulture, DateTimeStyles.None, out var dto))
                    {
                        var local = dto.ToLocalTime();
                        t.Date = local.Date;
                        t.Time = local.ToString("HH:mm", CultureInfo.InvariantCulture);
                    }
                    else if (DateTime.TryParseExact(start.Substring(0, Math.Min(10, start.Length)), "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out var d))
                    {
                        t.Date = d;
                    }
                }
                if (!string.IsNullOrWhiteSpace(t.Title)) result.Add(t);
            }
            return result;
        }

        public async Task<Dictionary<string, string>> GetStatus(string db)
        {
            var map = new Dictionary<string, string>();
            if (string.IsNullOrWhiteSpace(db)) return map;
            foreach (var page in await QueryAll(db).ConfigureAwait(false))
            {
                var p = page["properties"];
                string k = Plain(p?["Nomi"]?["title"]);
                if (!string.IsNullOrEmpty(k)) map[k] = Plain(p?["Qiymat"]?["rich_text"]);
            }
            return map;
        }

        public async Task CreateTask(string db, ParsedTask t)
        {
            var props = new JsonObject
            {
                ["Vazifa"] = new JsonObject { ["title"] = Text(t.Title) },
                ["Bajarildi"] = new JsonObject { ["checkbox"] = false },
                ["Muhimlik"] = new JsonObject { ["select"] = new JsonObject { ["name"] = Prio[Math.Clamp(t.Priority, 0, 2)] } },
            };
            if (!string.IsNullOrEmpty(t.Project)) props["Teg"] = new JsonObject { ["select"] = new JsonObject { ["name"] = t.Project } };
            if (RepeatNames.TryGetValue(t.Repeat ?? "", out var rep)) props["Takror"] = new JsonObject { ["select"] = new JsonObject { ["name"] = rep } };
            if (t.Date != null)
            {
                string d = t.Date.Value.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
                string start = d;
                if (t.Time != null)
                {
                    var off = TimeZoneInfo.Local.GetUtcOffset(t.Date.Value);
                    string sign = off < TimeSpan.Zero ? "-" : "+";
                    start = d + "T" + t.Time + ":00" + sign + off.ToString(@"hh\:mm", CultureInfo.InvariantCulture);
                }
                props["Sana"] = new JsonObject { ["date"] = new JsonObject { ["start"] = start } };
            }
            var body = new JsonObject { ["parent"] = new JsonObject { ["database_id"] = db }, ["properties"] = props };
            await Call(HttpMethod.Post, "/pages", body).ConfigureAwait(false);
        }

        public async Task SetDone(string pageId, bool done)
        {
            var body = new JsonObject { ["properties"] = new JsonObject { ["Bajarildi"] = new JsonObject { ["checkbox"] = done } } };
            await Call(HttpMethod.Patch, "/pages/" + pageId, body).ConfigureAwait(false);
        }
    }
}
