using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Text;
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
        public string Note = "";
        /// <summary>Telefondan biriktirilgan rasm, video, ovoz (Notion "Fayllar" ustuni)</summary>
        public List<(string Name, string Url)> Files = new List<(string, string)>();
    }

    public class HabitItem
    {
        public string Id = "";
        public string Title = "";
        public string Repeat = "DAILY";
        public string Time;
        public DateTime Start = DateTime.Today;
    }

    public class CheckItem
    {
        public string Id = "";
        public string HabitId = "";
        public DateTime Date;
    }

    public class ExpenseItem
    {
        public string Id = "";
        public string Merchant = "";
        public long Amount;
        public string Category;
        public DateTime When;
        public string Card;
        public bool Income;
        public string Source = "";
        public string Note = "";
    }

    public class DebtItem
    {
        public string Id = "";
        public string Person = "";
        public long Amount;
        public string Kind = "Qarz berdim";
        public DateTime When;
        public string Note = "";

        /// <summary>Musbat — sizga qarzdor, manfiy — siz qarzdorsiz</summary>
        public long Signed => Kind switch
        {
            "Qarz berdim" => Amount,
            "Qaytarib berdi" => -Amount,
            "Qarz oldim" => -Amount,
            "Qaytarib berdim" => Amount,
            _ => 0,
        };
    }

    public class WorkItem
    {
        public string Id = "";
        public DateTime Date;
        public bool FullDay;
        public string Start;
        public string End;
        public double Hours;
        public long Amount;
        public string Note = "";
    }

    public class TripItem
    {
        public string Id = "";
        public DateTime When;
        public long Amount;
        public string Route = "";
        public string Note = "";
        public bool Compensated;
        public List<(string Name, string Url)> Images = new List<(string, string)>();
    }

    /// <summary>Notion API (2022-06-28) — "Kotib" sahifasidagi barcha jadvallar</summary>
    public class NotionClient
    {
        private static readonly HttpClient Http = new HttpClient { Timeout = TimeSpan.FromSeconds(25) };
        public static readonly string[] Prio = { "Oddiy", "O'rta", "Muhim" };
        private static readonly Dictionary<string, string> RepeatNames = new Dictionary<string, string>
        {
            { "DAILY", "Har kuni" }, { "WORKDAYS", "Ish kunlari" }, { "WEEKLY", "Har hafta" }, { "MONTHLY", "Har oy" },
        };
        private static readonly CultureInfo Inv = CultureInfo.InvariantCulture;

        private readonly string token;
        public NotionClient(string token) { this.token = (token ?? "").Trim(); }

        // ===================== HTTP =====================

        private async Task<JsonNode> Call(HttpMethod method, string path, JsonNode body = null)
        {
            for (int attempt = 0; ; attempt++)
            {
                using var req = new HttpRequestMessage(method, "https://api.notion.com/v1" + path);
                req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
                req.Headers.Add("Notion-Version", "2022-06-28");
                if (body != null) req.Content = new StringContent(body.ToJsonString(), Encoding.UTF8, "application/json");
                using var res = await Http.SendAsync(req).ConfigureAwait(false);
                string text = await res.Content.ReadAsStringAsync().ConfigureAwait(false);
                if ((int)res.StatusCode == 429 && attempt < 3)
                {
                    await Task.Delay(1200 * (attempt + 1)).ConfigureAwait(false);
                    continue;
                }
                if (!res.IsSuccessStatusCode)
                {
                    string msg = text;
                    try { msg = JsonNode.Parse(text)?["message"]?.GetValue<string>() ?? text; } catch { }
                    if ((int)res.StatusCode == 401) msg = "Notion kaliti noto'g'ri (401). Tray menyusi → \"Notion kaliti…\"";
                    if ((int)res.StatusCode == 404) msg = "Jadval topilmadi (404). Notion'da \"Kotib\" sahifasini integratsiyaga ulang (••• → Connections).";
                    throw new Exception(msg);
                }
                return string.IsNullOrWhiteSpace(text) ? new JsonObject() : JsonNode.Parse(text);
            }
        }

        private async Task<List<JsonNode>> QueryAll(string db, JsonNode filter = null, JsonNode sorts = null)
        {
            var list = new List<JsonNode>();
            string cursor = null;
            do
            {
                var body = new JsonObject { ["page_size"] = 100 };
                if (filter != null) body["filter"] = filter;
                if (sorts != null) body["sorts"] = sorts;
                if (cursor != null) body["start_cursor"] = cursor;
                var r = await Call(HttpMethod.Post, "/databases/" + db + "/query", body).ConfigureAwait(false);
                if (r["results"] is JsonArray arr) foreach (var p in arr) list.Add(p);
                cursor = (r["has_more"]?.GetValue<bool>() ?? false) ? r["next_cursor"]?.GetValue<string>() : null;
            } while (cursor != null);
            return list;
        }

        private async Task<string> Create(string db, JsonObject props)
        {
            var body = new JsonObject { ["parent"] = new JsonObject { ["database_id"] = db }, ["properties"] = props };
            var r = await Call(HttpMethod.Post, "/pages", body).ConfigureAwait(false);
            return r["id"]?.GetValue<string>() ?? "";
        }

        private Task Patch(string pageId, JsonObject props) =>
            Call(HttpMethod.Patch, "/pages/" + pageId, new JsonObject { ["properties"] = props });

        /// <summary>Kompyuterda o'chirish: belgi qo'yiladi, telefon o'zi o'chiradi va arxivlaydi</summary>
        public Task MarkDeleted(string pageId) =>
            Patch(pageId, new JsonObject { ["O'chirilgan"] = Check(true) });

        public Task Archive(string pageId) =>
            Call(HttpMethod.Patch, "/pages/" + pageId, new JsonObject { ["archived"] = true });

        // ===================== Xususiyatlar =====================

        private static string Plain(JsonNode arr)
        {
            if (arr is not JsonArray a) return "";
            var sb = new StringBuilder();
            foreach (var x in a) sb.Append(x?["plain_text"]?.GetValue<string>() ?? "");
            return sb.ToString();
        }

        private static JsonArray TextArr(string s) =>
            string.IsNullOrEmpty(s) ? new JsonArray() : new JsonArray(new JsonObject { ["text"] = new JsonObject { ["content"] = s.Length > 1900 ? s.Substring(0, 1900) : s } });

        private static JsonObject Title(string s) => new JsonObject { ["title"] = TextArr(s) };
        private static JsonObject Rich(string s) => new JsonObject { ["rich_text"] = TextArr(s ?? "") };
        private static JsonObject Num(double v) => new JsonObject { ["number"] = v };
        private static JsonObject Check(bool b) => new JsonObject { ["checkbox"] = b };
        private static JsonObject Select(string name) =>
            string.IsNullOrWhiteSpace(name) ? new JsonObject { ["select"] = null } : new JsonObject { ["select"] = new JsonObject { ["name"] = name.Replace(",", " ") } };
        private static JsonObject DateProp(string start) =>
            start == null ? new JsonObject { ["date"] = null } : new JsonObject { ["date"] = new JsonObject { ["start"] = start } };

        public static string Ymd(DateTime d) => d.ToString("yyyy-MM-dd", Inv);

        private static string IsoLocal(DateTime local)
        {
            var off = TimeZoneInfo.Local.GetUtcOffset(local);
            string sign = off < TimeSpan.Zero ? "-" : "+";
            return local.ToString("yyyy-MM-dd'T'HH:mm:ss", Inv) + sign + off.ToString(@"hh\:mm", Inv);
        }

        private static string S(JsonNode props, string name)
        {
            var p = props?[name];
            if (p == null) return "";
            return Plain(p["title"] ?? p["rich_text"]);
        }

        private static bool B(JsonNode props, string name) => props?[name]?["checkbox"]?.GetValue<bool>() ?? false;
        private static double N(JsonNode props, string name)
        {
            var n = props?[name]?["number"];
            if (n == null) return 0;
            try { return n.GetValue<double>(); } catch { return 0; }
        }
        private static string Sel(JsonNode props, string name) => props?[name]?["select"]?["name"]?.GetValue<string>();
        private static string DateStart(JsonNode props, string name) => props?[name]?["date"]?["start"]?.GetValue<string>();

        /// <summary>"2026-12-09" yoki "2026-12-09T18:30:00+05:00" → mahalliy vaqt</summary>
        private static DateTime? ParseWhen(string s, out bool hasTime)
        {
            hasTime = false;
            if (string.IsNullOrEmpty(s)) return null;
            if (s.Contains('T') && DateTimeOffset.TryParse(s, Inv, DateTimeStyles.None, out var dto))
            {
                hasTime = true;
                return dto.ToLocalTime().DateTime;
            }
            if (DateTime.TryParseExact(s.Substring(0, Math.Min(10, s.Length)), "yyyy-MM-dd", Inv, DateTimeStyles.None, out var d)) return d;
            return null;
        }

        private static JsonObject NotDeleted() =>
            new JsonObject { ["property"] = "O'chirilgan", ["checkbox"] = new JsonObject { ["equals"] = false } };

        private static JsonObject DateOnOrAfter(string prop, DateTime d) =>
            new JsonObject { ["property"] = prop, ["date"] = new JsonObject { ["on_or_after"] = Ymd(d) } };

        private static JsonObject DateBefore(string prop, DateTime d) =>
            new JsonObject { ["property"] = prop, ["date"] = new JsonObject { ["before"] = Ymd(d) } };

        private static string Id(JsonNode page) => page["id"]?.GetValue<string>() ?? "";

        // ===================== Holat =====================

        public async Task<Dictionary<string, string>> GetStatus(string db)
        {
            var map = new Dictionary<string, string>();
            if (string.IsNullOrWhiteSpace(db)) return map;
            foreach (var page in await QueryAll(db).ConfigureAwait(false))
            {
                var p = page["properties"];
                string k = S(p, "Nomi");
                if (!string.IsNullOrEmpty(k)) map[k] = S(p, "Qiymat");
            }
            return map;
        }

        // ===================== Vazifalar =====================

        /// <summary>Bajarilmagan barcha vazifalar + oxirgi 40 kunda bajarilganlar</summary>
        public async Task<List<TaskItem>> GetTasks(string db)
        {
            var filter = new JsonObject
            {
                ["or"] = new JsonArray(
                    new JsonObject { ["property"] = "Bajarildi", ["checkbox"] = new JsonObject { ["equals"] = false } },
                    DateOnOrAfter("Sana", DateTime.Today.AddDays(-40))
                ),
            };
            var result = new List<TaskItem>();
            foreach (var page in await QueryAll(db, filter).ConfigureAwait(false))
            {
                var p = page["properties"];
                if (p == null) continue;
                var t = new TaskItem
                {
                    Id = Id(page),
                    Url = page["url"]?.GetValue<string>() ?? "",
                    Title = S(p, "Vazifa"),
                    Done = B(p, "Bajarildi"),
                    Tag = Sel(p, "Teg") ?? "",
                    Note = S(p, "Izoh"),
                };
                t.Priority = Math.Max(0, Array.IndexOf(Prio, Sel(p, "Muhimlik")));
                string rep = Sel(p, "Takror");
                t.Repeat = RepeatNames.FirstOrDefault(kv => kv.Value == rep).Key ?? "";
                var when = ParseWhen(DateStart(p, "Sana"), out bool hasTime);
                if (when != null)
                {
                    t.Date = when.Value.Date;
                    if (hasTime) t.Time = when.Value.ToString("HH:mm", Inv);
                }
                if (p?["Fayllar"]?["files"] is JsonArray files)
                {
                    foreach (var f in files)
                    {
                        string url = f?["file"]?["url"]?.GetValue<string>() ?? f?["external"]?["url"]?.GetValue<string>();
                        if (!string.IsNullOrEmpty(url)) t.Files.Add((f?["name"]?.GetValue<string>() ?? "fayl", url));
                    }
                }
                if (!string.IsNullOrWhiteSpace(t.Title)) result.Add(t);
            }
            return result;
        }

        private static JsonObject TaskProps(ParsedTask t)
        {
            var props = new JsonObject
            {
                ["Vazifa"] = Title(t.Title),
                ["Bajarildi"] = Check(false),
                ["Muhimlik"] = Select(Prio[Math.Clamp(t.Priority, 0, 2)]),
                ["Teg"] = Select(t.Project),
                ["Takror"] = Select(RepeatNames.TryGetValue(t.Repeat ?? "", out var rep) ? rep : null),
            };
            if (t.Date != null)
            {
                string start = Ymd(t.Date.Value);
                if (t.Time != null && TimeSpan.TryParse(t.Time, Inv, out var ts)) start = IsoLocal(t.Date.Value.Date + ts);
                props["Sana"] = DateProp(start);
            }
            else props["Sana"] = DateProp(null);
            return props;
        }

        public Task<string> CreateTask(string db, ParsedTask t) => Create(db, TaskProps(t));

        public Task UpdateTask(string pageId, ParsedTask t) => Patch(pageId, TaskProps(t));

        public Task SetDone(string pageId, bool done) =>
            Patch(pageId, new JsonObject { ["Bajarildi"] = Check(done) });

        // ===================== Har kungi =====================

        public async Task<List<HabitItem>> GetHabits(string db)
        {
            var list = new List<HabitItem>();
            foreach (var page in await QueryAll(db, NotDeleted()).ConfigureAwait(false))
            {
                var p = page["properties"];
                var h = new HabitItem
                {
                    Id = Id(page),
                    Title = S(p, "Nomi").Trim(),
                    Repeat = Sel(p, "Takror") == "Ish kunlari" ? "WORKDAYS" : "DAILY",
                    Time = string.IsNullOrWhiteSpace(S(p, "Vaqt")) ? null : S(p, "Vaqt").Trim(),
                };
                var st = ParseWhen(DateStart(p, "Boshlangan"), out _);
                h.Start = st?.Date ?? DateTime.Today;
                if (h.Title.Length > 0) list.Add(h);
            }
            return list.OrderBy(h => h.Time ?? "99").ThenBy(h => h.Title).ToList();
        }

        public Task<string> CreateHabit(string db, string title, string repeat, string time) =>
            Create(db, new JsonObject
            {
                ["Nomi"] = Title(title),
                ["Takror"] = Select(repeat == "WORKDAYS" ? "Ish kunlari" : "Har kuni"),
                ["Vaqt"] = Rich(time),
                ["Boshlangan"] = DateProp(Ymd(DateTime.Today)),
                ["O'chirilgan"] = Check(false),
            });

        public async Task<List<CheckItem>> GetChecks(string db, DateTime from)
        {
            var filter = new JsonObject { ["and"] = new JsonArray(NotDeleted(), DateOnOrAfter("Sana", from)) };
            var list = new List<CheckItem>();
            foreach (var page in await QueryAll(db, filter).ConfigureAwait(false))
            {
                var p = page["properties"];
                var d = ParseWhen(DateStart(p, "Sana"), out _);
                if (d == null) continue;
                list.Add(new CheckItem { Id = Id(page), HabitId = S(p, "Odat").Replace("-", "").Trim(), Date = d.Value.Date });
            }
            return list;
        }

        public Task<string> AddCheck(string db, HabitItem h, DateTime date) =>
            Create(db, new JsonObject
            {
                ["Nomi"] = Title(h.Title),
                ["Odat"] = Rich(h.Id.Replace("-", "")),
                ["Sana"] = DateProp(Ymd(date)),
                ["O'chirilgan"] = Check(false),
            });

        // ===================== Harajatlar =====================

        public async Task<List<ExpenseItem>> GetExpenses(string db, DateTime from, DateTime to)
        {
            var filter = new JsonObject { ["and"] = new JsonArray(NotDeleted(), DateOnOrAfter("Sana", from), DateBefore("Sana", to)) };
            var sorts = new JsonArray(new JsonObject { ["property"] = "Sana", ["direction"] = "descending" });
            var list = new List<ExpenseItem>();
            foreach (var page in await QueryAll(db, filter, sorts).ConfigureAwait(false))
            {
                var p = page["properties"];
                var e = new ExpenseItem
                {
                    Id = Id(page),
                    Merchant = S(p, "Qayerga"),
                    Amount = (long)N(p, "Summa"),
                    Category = Sel(p, "Kategoriya"),
                    Card = string.IsNullOrWhiteSpace(S(p, "To'lov")) ? null : S(p, "To'lov"),
                    Income = B(p, "Kirim"),
                    Source = S(p, "Manba"),
                    Note = S(p, "Izoh"),
                };
                e.When = ParseWhen(DateStart(p, "Sana"), out _) ?? DateTime.Today;
                if (e.Amount > 0) list.Add(e);
            }
            return list;
        }

        public Task<string> CreateExpense(string db, ExpenseItem e) =>
            Create(db, new JsonObject
            {
                ["Qayerga"] = Title(e.Merchant),
                ["Summa"] = Num(e.Amount),
                ["Kategoriya"] = Select(e.Income ? null : e.Category),
                ["Sana"] = DateProp(IsoLocal(e.When)),
                ["To'lov"] = Rich(e.Card),
                ["Kirim"] = Check(e.Income),
                ["Manba"] = Rich("PC"),
                ["Izoh"] = Rich(e.Note),
                ["O'chirilgan"] = Check(false),
            });

        // ===================== Qarzlar =====================

        public async Task<List<DebtItem>> GetDebts(string db)
        {
            var list = new List<DebtItem>();
            foreach (var page in await QueryAll(db, NotDeleted()).ConfigureAwait(false))
            {
                var p = page["properties"];
                var d = new DebtItem
                {
                    Id = Id(page),
                    Person = S(p, "Ism").Trim(),
                    Amount = (long)N(p, "Summa"),
                    Kind = Sel(p, "Turi") ?? "Qarz berdim",
                    Note = S(p, "Izoh"),
                };
                d.When = ParseWhen(DateStart(p, "Sana"), out _) ?? DateTime.Today;
                if (d.Person.Length > 0 && d.Amount > 0) list.Add(d);
            }
            return list.OrderByDescending(d => d.When).ToList();
        }

        public Task<string> CreateDebt(string db, DebtItem d) =>
            Create(db, new JsonObject
            {
                ["Ism"] = Title(d.Person),
                ["Summa"] = Num(d.Amount),
                ["Turi"] = Select(d.Kind),
                ["Sana"] = DateProp(IsoLocal(d.When)),
                ["Izoh"] = Rich(d.Note),
                ["O'chirilgan"] = Check(false),
            });

        // ===================== Qo'shimcha ish =====================

        public async Task<List<WorkItem>> GetWork(string db, DateTime from, DateTime to)
        {
            var filter = new JsonObject { ["and"] = new JsonArray(NotDeleted(), DateOnOrAfter("Sana", from), DateBefore("Sana", to)) };
            var list = new List<WorkItem>();
            foreach (var page in await QueryAll(db, filter).ConfigureAwait(false))
            {
                var p = page["properties"];
                var d = ParseWhen(DateStart(p, "Sana"), out _);
                if (d == null) continue;
                list.Add(new WorkItem
                {
                    Id = Id(page),
                    Date = d.Value.Date,
                    FullDay = B(p, "To'liq kun"),
                    Start = string.IsNullOrWhiteSpace(S(p, "Boshlanish")) ? null : S(p, "Boshlanish").Trim(),
                    End = string.IsNullOrWhiteSpace(S(p, "Tugash")) ? null : S(p, "Tugash").Trim(),
                    Hours = N(p, "Soat"),
                    Amount = (long)N(p, "Summa"),
                    Note = S(p, "Izoh"),
                });
            }
            return list.OrderBy(w => w.Date).ToList();
        }

        private static JsonObject WorkProps(WorkItem w) => new JsonObject
        {
            ["Kun"] = Title(Ymd(w.Date)),
            ["Sana"] = DateProp(Ymd(w.Date)),
            ["To'liq kun"] = Check(w.FullDay),
            ["Boshlanish"] = Rich(w.Start),
            ["Tugash"] = Rich(w.End),
            ["Soat"] = Num(w.Hours),
            ["Summa"] = Num(w.Amount),
            ["Izoh"] = Rich(w.Note),
            ["O'chirilgan"] = Check(false),
        };

        public async Task<string> SaveWork(string db, WorkItem w)
        {
            if (!string.IsNullOrEmpty(w.Id))
            {
                await Patch(w.Id, WorkProps(w)).ConfigureAwait(false);
                return w.Id;
            }
            return await Create(db, WorkProps(w)).ConfigureAwait(false);
        }

        // ===================== Ish yo'li (taksi) =====================

        public async Task<List<TripItem>> GetTrips(string db, DateTime from, DateTime to)
        {
            var filter = new JsonObject { ["and"] = new JsonArray(NotDeleted(), DateOnOrAfter("Sana", from), DateBefore("Sana", to)) };
            var sorts = new JsonArray(new JsonObject { ["property"] = "Sana", ["direction"] = "descending" });
            var list = new List<TripItem>();
            foreach (var page in await QueryAll(db, filter, sorts).ConfigureAwait(false))
            {
                var p = page["properties"];
                var t = new TripItem
                {
                    Id = Id(page),
                    Amount = (long)N(p, "Summa"),
                    Route = S(p, "Marshrut"),
                    Note = S(p, "Izoh"),
                    Compensated = B(p, "Kompensatsiya"),
                };
                t.When = ParseWhen(DateStart(p, "Sana"), out _) ?? DateTime.Today;
                if (p?["Rasmlar"]?["files"] is JsonArray files)
                {
                    foreach (var f in files)
                    {
                        string url = f?["file"]?["url"]?.GetValue<string>() ?? f?["external"]?["url"]?.GetValue<string>();
                        if (!string.IsNullOrEmpty(url)) t.Images.Add((f?["name"]?.GetValue<string>() ?? "rasm.jpg", url));
                    }
                }
                list.Add(t);
            }
            return list;
        }

        public Task SetCompensated(string pageId, bool value) =>
            Patch(pageId, new JsonObject { ["Kompensatsiya"] = Check(value) });

        public static async Task<byte[]> Download(string url)
        {
            using var res = await Http.GetAsync(url).ConfigureAwait(false);
            res.EnsureSuccessStatusCode();
            return await res.Content.ReadAsByteArrayAsync().ConfigureAwait(false);
        }
    }
}
