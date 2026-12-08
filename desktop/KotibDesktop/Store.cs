using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text;
using System.Threading.Tasks;

namespace KotibDesktop
{
    /// <summary>
    /// Barcha ma'lumotlar (Notion'dan): vazifalar, har kungi vazifalar, harajat, qarz, qo'shimcha ish, holat.
    /// Oyna va panel shu yerdan o'qiydi; o'zgarishlar darhol ko'rinadi, so'ng Notion'ga yoziladi.
    /// </summary>
    public class Store
    {
        public static readonly CultureInfo Inv = CultureInfo.InvariantCulture;
        public static readonly string[] MonthsUz = { "Yanvar", "Fevral", "Mart", "Aprel", "May", "Iyun", "Iyul", "Avgust", "Sentabr", "Oktabr", "Noyabr", "Dekabr" };
        public static readonly string[] WeekdaysUz = { "Yakshanba", "Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba" };

        private static readonly string[] DefaultCategories =
        {
            "🛒 Oziq-ovqat", "🚕 Yo'l haqqi", "👨‍👩‍👧 Oila uchun", "🎮 Game club", "🍽 Kafe/restoran", "🏠 Uy-joy va kommunal",
            "📱 Aloqa va internet", "👕 Kiyim", "💊 Sog'liq", "🎬 Ko'ngilochar", "🔁 Obunalar", "💼 Ish/biznes", "↔ O'tkazma", "📦 Boshqa",
        };

        public AppSettings Settings { get; }
        public List<TaskItem> Tasks = new List<TaskItem>();
        public List<HabitItem> Habits = new List<HabitItem>();
        public List<CheckItem> Checks = new List<CheckItem>();
        public List<ExpenseItem> Expenses = new List<ExpenseItem>();
        public List<DebtItem> Debts = new List<DebtItem>();
        public List<WorkItem> Work = new List<WorkItem>();
        public List<TripItem> Trips = new List<TripItem>();
        public Dictionary<string, string> Status = new Dictionary<string, string>();

        /// <summary>Harajat va qo'shimcha ish shu oy uchun yuklanadi</summary>
        public DateTime Month { get; private set; } = new DateTime(DateTime.Today.Year, DateTime.Today.Month, 1);

        public DateTime LastLoad = DateTime.MinValue;
        public string Error;
        public bool Loading;
        public event Action Changed;

        public Store(AppSettings settings) { Settings = settings; }

        private NotionClient Client => new NotionClient(Settings.Token);
        public bool HasToken => !string.IsNullOrWhiteSpace(Settings.Token);

        private void Notify() => Changed?.Invoke();

        private async Task Run(Func<NotionClient, Task> work, bool reload = false)
        {
            try
            {
                await work(Client);
                Error = null;
            }
            catch (Exception ex)
            {
                Error = ex.Message;
            }
            Notify();
            if (reload) await Load(true);
        }

        // ===================== Yuklash =====================

        public async Task Load(bool force = false)
        {
            if (Loading) return;
            if (!force && (DateTime.Now - LastLoad).TotalSeconds < 20) return;
            if (!HasToken)
            {
                Error = "Notion kaliti kiritilmagan — tray belgisi menyusidan \"Notion kaliti…\"";
                Notify();
                return;
            }
            Loading = true;
            Notify();
            try
            {
                var c = Client;
                var s = Settings;
                var tTasks = c.GetTasks(s.TasksDb);
                var tStatus = c.GetStatus(s.StatusDb);
                var tHabits = c.GetHabits(s.HabitsDb);
                var tChecks = c.GetChecks(s.ChecksDb, DateTime.Today.AddDays(-75));
                var tDebts = c.GetDebts(s.DebtsDb);
                var tExp = c.GetExpenses(s.ExpensesDb, Month, Month.AddMonths(1));
                var tWork = c.GetWork(s.WorkDb, Month, Month.AddMonths(1));
                var tTrips = c.GetTrips(s.TripsDb, Month, Month.AddMonths(1));
                await Task.WhenAll(tTasks, tStatus, tHabits, tChecks, tDebts, tExp, tWork, tTrips);
                Trips = tTrips.Result;
                Tasks = tTasks.Result;
                Status = tStatus.Result;
                Habits = tHabits.Result;
                Checks = tChecks.Result;
                Debts = tDebts.Result;
                Expenses = tExp.Result;
                Work = tWork.Result;
                LastLoad = DateTime.Now;
                Error = null;
            }
            catch (Exception ex)
            {
                Error = ex.Message;
            }
            finally
            {
                Loading = false;
                Notify();
            }
        }

        public async Task SetMonth(DateTime m)
        {
            Month = new DateTime(m.Year, m.Month, 1);
            Notify();
            if (!HasToken) return;
            try
            {
                var c = Client;
                var tExp = c.GetExpenses(Settings.ExpensesDb, Month, Month.AddMonths(1));
                var tWork = c.GetWork(Settings.WorkDb, Month, Month.AddMonths(1));
                var tTrips = c.GetTrips(Settings.TripsDb, Month, Month.AddMonths(1));
                await Task.WhenAll(tExp, tWork, tTrips);
                Trips = tTrips.Result;
                Expenses = tExp.Result;
                Work = tWork.Result;
                Error = null;
            }
            catch (Exception ex)
            {
                Error = ex.Message;
            }
            Notify();
        }

        // ===================== Holatdan olinadiganlar =====================

        public string S(string key, string def = "—") => Status.TryGetValue(key, out var v) && !string.IsNullOrWhiteSpace(v) ? v : def;

        private HashSet<string> offDays;
        private string offRaw;

        /// <summary>Dam kunimi (telefon hisoblagan ro'yxat; undan tashqarida — shanba/yakshanba)</summary>
        public bool IsOff(DateTime d)
        {
            string raw = S("Dam kunlari", "");
            if (offDays == null || raw != offRaw)
            {
                offRaw = raw;
                offDays = new HashSet<string>(raw.Split(',', StringSplitOptions.RemoveEmptyEntries).Select(x => x.Trim()));
            }
            if (offDays.Count > 0)
            {
                var first = offDays.Min();
                var last = offDays.Max();
                string k = NotionClient.Ymd(d);
                if (string.CompareOrdinal(k, first.Substring(0, 8) + "01") >= 0 && string.CompareOrdinal(k, last) <= 0) return offDays.Contains(k);
            }
            return d.DayOfWeek == DayOfWeek.Sunday || d.DayOfWeek == DayOfWeek.Saturday;
        }

        public List<(string Emoji, string Name)> Categories()
        {
            var raw = S("Kategoriyalar", "");
            var items = raw.Length > 0 ? raw.Split('|') : DefaultCategories;
            var list = new List<(string, string)>();
            foreach (var it in items)
            {
                var x = it.Trim();
                if (x.Length == 0) continue;
                int sp = x.IndexOf(' ');
                if (sp <= 0) list.Add(("🏷", x));
                else list.Add((x.Substring(0, sp), x.Substring(sp + 1).Trim()));
            }
            return list;
        }

        public string EmojiOf(string category) =>
            category == null ? "❔" : Categories().FirstOrDefault(c => c.Name == category).Emoji ?? "📦";

        /// <summary>"3770" → "Humo" (telefondagi kartalar ro'yxati)</summary>
        public List<(string Last4, string Name)> Cards()
        {
            var list = new List<(string, string)>();
            foreach (var it in S("Kartalar", "").Split('|', StringSplitOptions.RemoveEmptyEntries))
            {
                var kv = it.Split('=');
                if (kv.Length >= 1 && kv[0].Trim().Length > 0) list.Add((kv[0].Trim(), kv.Length > 1 ? kv[1].Trim() : "*" + kv[0].Trim()));
            }
            return list;
        }

        public string CardLabel(string card)
        {
            if (string.IsNullOrEmpty(card)) return "Karta";
            if (card == "NAQD") return "Naqd";
            var c = Cards().FirstOrDefault(x => x.Last4 == card);
            return c.Name ?? "*" + card;
        }

        public string DefaultPay => S("Standart to'lov", "NAQD");
        public long Rate => long.TryParse(S("Soat narxi", "0"), NumberStyles.Any, Inv, out var r) ? r : 0;
        public double Multiplier => double.TryParse(S("Koeffitsient", "2"), NumberStyles.Any, Inv, out var m) ? m : 2;
        public string WorkStart => S("Ish vaqti", "09:00-18:00").Split('-')[0].Trim();
        public string WorkEnd => S("Ish vaqti", "09:00-18:00").Split('-').Last().Trim();

        // ===================== Hisoblar =====================

        public long SpentOn(DateTime d) => Expenses.Where(e => !e.Income && e.When.Date == d.Date).Sum(e => e.Amount);
        public long SpentMonth() => Expenses.Where(e => !e.Income).Sum(e => e.Amount);

        public static string Som(long v) => v.ToString("#,0", Inv).Replace(',', ' ') + " so'm";
        public static string Grouped(long v) => v.ToString("#,0", Inv).Replace(',', ' ');

        public static string DayTitle(DateTime d)
        {
            var t = DateTime.Today;
            if (d.Date == t) return "Bugun";
            if (d.Date == t.AddDays(1)) return "Ertaga";
            if (d.Date == t.AddDays(-1)) return "Kecha";
            return d.Day + "-" + MonthsUz[d.Month - 1].ToLowerInvariant() + ", " + WeekdaysUz[(int)d.DayOfWeek].ToLowerInvariant();
        }

        private static string N(string id) => (id ?? "").Replace("-", "");

        public bool HabitActive(HabitItem h, DateTime d) => d.Date >= h.Start.Date && (h.Repeat != "WORKDAYS" || !IsOff(d));
        public CheckItem CheckOf(HabitItem h, DateTime d) => Checks.FirstOrDefault(c => c.HabitId == N(h.Id) && c.Date == d.Date);
        public bool IsChecked(HabitItem h, DateTime d) => CheckOf(h, d) != null;

        public int Streak(HabitItem h)
        {
            var d = DateTime.Today;
            if (!IsChecked(h, d)) d = d.AddDays(-1);
            int n = 0;
            for (int i = 0; i < 75 && d >= h.Start.Date; i++, d = d.AddDays(-1))
            {
                if (!HabitActive(h, d)) continue;
                if (IsChecked(h, d)) n++; else break;
            }
            return n;
        }

        public (int Done, int Due) HabitMonth(HabitItem h)
        {
            int done = 0, due = 0;
            var m = new DateTime(DateTime.Today.Year, DateTime.Today.Month, 1);
            for (var d = m; d <= DateTime.Today; d = d.AddDays(1))
            {
                if (!HabitActive(h, d)) continue;
                due++;
                if (IsChecked(h, d)) done++;
            }
            return (done, due);
        }

        public static double HoursBetween(string start, string end)
        {
            int? Min(string t)
            {
                if (string.IsNullOrWhiteSpace(t)) return null;
                var p = t.Split(':');
                if (!int.TryParse(p[0], out int h)) return null;
                int m = p.Length > 1 && int.TryParse(p[1], out int mm) ? mm : 0;
                return h * 60 + m;
            }
            var s = Min(start);
            var e = Min(end);
            if (s == null || e == null) return 0;
            int diff = e.Value - s.Value;
            if (diff <= 0) diff += 24 * 60;
            return diff / 60.0;
        }

        public static string Short(string t) => t != null && t.Length == 5 && t[0] == '0' ? t.Substring(1) : t;

        /// <summary>Buxgalterga — telefondagi bilan aynan bir xil shakl, summasiz</summary>
        public string WorkReportText()
        {
            var sorted = Work.OrderBy(w => w.Date).ToList();
            var full = sorted.Where(w => w.FullDay).ToList();
            var hourly = sorted.Where(w => (w.Start != null && w.End != null) || (!w.FullDay && w.Hours > 0)).ToList();
            var sb = new StringBuilder();
            if (full.Count > 0)
            {
                sb.Append("Полный день (").Append(Short(WorkStart)).Append(" до ").Append(Short(WorkEnd)).Append(")\n");
                foreach (var w in full) sb.Append(w.Date.ToString("dd.MM.yyyy", Inv)).Append('\n');
            }
            if (hourly.Count > 0)
            {
                if (full.Count > 0) sb.Append('\n');
                sb.Append("По часу\n");
                foreach (var w in hourly)
                {
                    string d = w.Date.ToString("dd.MM.yyyy", Inv);
                    if (w.Start != null && w.End != null) sb.Append(d).Append(' ').Append(Short(w.Start)).Append(" до ").Append(Short(w.End)).Append('\n');
                    else sb.Append(d).Append(" — ").Append(w.Hours.ToString("0.#", Inv)).Append(" ч\n");
                }
            }
            return sb.ToString().TrimEnd();
        }

        // ===================== Amallar =====================

        public Task ToggleTask(TaskItem t)
        {
            t.Done = !t.Done;
            Notify();
            return Run(async c =>
            {
                try { await c.SetDone(t.Id, t.Done); }
                catch { t.Done = !t.Done; throw; }
            });
        }

        public Task AddTask(ParsedTask p) => Run(async c =>
        {
            if (p.Repeat == "DAILY" || p.Repeat == "WORKDAYS")
            {
                string id = await c.CreateHabit(Settings.HabitsDb, p.Title, p.Repeat, p.Time);
                Habits.Add(new HabitItem { Id = id, Title = p.Title, Repeat = p.Repeat, Time = p.Time, Start = DateTime.Today });
            }
            else
            {
                string id = await c.CreateTask(Settings.TasksDb, p);
                Tasks.Add(new TaskItem { Id = id, Title = p.Title, Date = p.Date, Time = p.Time, Priority = p.Priority, Tag = p.Project, Repeat = p.Repeat });
            }
        });

        public Task UpdateTask(TaskItem t, ParsedTask p) => Run(async c =>
        {
            await c.UpdateTask(t.Id, p);
            t.Title = p.Title; t.Date = p.Date; t.Time = p.Time; t.Priority = p.Priority; t.Tag = p.Project; t.Repeat = p.Repeat;
        });

        public Task DeleteTask(TaskItem t) => Run(async c =>
        {
            await c.Archive(t.Id);
            Tasks.Remove(t);
        });

        public Task ToggleHabit(HabitItem h, DateTime d)
        {
            var existing = CheckOf(h, d);
            var tmp = new CheckItem { Id = "", HabitId = N(h.Id), Date = d.Date };
            if (existing != null) Checks.Remove(existing); else Checks.Add(tmp);
            Notify();
            return Run(async c =>
            {
                try
                {
                    if (existing != null)
                    {
                        if (existing.Id.Length > 0) await c.MarkDeleted(existing.Id);
                    }
                    else
                    {
                        tmp.Id = await c.AddCheck(Settings.ChecksDb, h, d);
                    }
                }
                catch
                {
                    if (existing != null) Checks.Add(existing); else Checks.Remove(tmp);
                    throw;
                }
            });
        }

        public Task AddHabit(string title, string repeat, string time) =>
            AddTask(new ParsedTask { Title = title, Repeat = repeat, Time = time, Date = DateTime.Today });

        public Task DeleteHabit(HabitItem h) => Run(async c =>
        {
            await c.MarkDeleted(h.Id);
            Habits.Remove(h);
        });

        public Task AddExpense(ExpenseItem e) => Run(async c =>
        {
            e.Id = await c.CreateExpense(Settings.ExpensesDb, e);
            if (e.When >= Month && e.When < Month.AddMonths(1)) Expenses.Insert(0, e);
        });

        public Task DeleteExpense(ExpenseItem e) => Run(async c =>
        {
            await c.MarkDeleted(e.Id);
            Expenses.Remove(e);
        });

        public Task AddDebt(DebtItem d) => Run(async c =>
        {
            d.Id = await c.CreateDebt(Settings.DebtsDb, d);
            Debts.Insert(0, d);
        });

        public Task DeleteDebt(DebtItem d) => Run(async c =>
        {
            await c.MarkDeleted(d.Id);
            Debts.Remove(d);
        });

        public Task SaveWork(WorkItem w) => Run(async c =>
        {
            var same = Work.FirstOrDefault(x => x.Date == w.Date.Date && x != w);
            if (same != null && string.IsNullOrEmpty(w.Id)) w.Id = same.Id;
            w.Id = await c.SaveWork(Settings.WorkDb, w);
            Work.RemoveAll(x => x.Date == w.Date.Date);
            if (w.Date >= Month && w.Date < Month.AddMonths(1)) Work.Add(w);
            Work = Work.OrderBy(x => x.Date).ToList();
        });

        public Task ToggleCompensated(TripItem t)
        {
            t.Compensated = !t.Compensated;
            Notify();
            return Run(async c =>
            {
                try { await c.SetCompensated(t.Id, t.Compensated); }
                catch { t.Compensated = !t.Compensated; throw; }
            });
        }

        /// <summary>Skrinshotlarni papkaga yuklab oladi: Rasmlar\Kotib\Ish yo'li\2026-12</summary>
        public async Task<string> SaveTripImages(IEnumerable<TripItem> trips)
        {
            string dir = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyPictures), "Kotib", "Ish yo'li", Month.ToString("yyyy-MM", Inv));
            System.IO.Directory.CreateDirectory(dir);
            int n = 0;
            try
            {
                foreach (var t in trips)
                {
                    int i = 0;
                    foreach (var (name, url) in t.Images)
                    {
                        i++;
                        string file = System.IO.Path.Combine(dir, t.When.ToString("yyyy-MM-dd_HHmm", Inv) + "_" + t.Amount + "_" + i + ".jpg");
                        if (System.IO.File.Exists(file)) { n++; continue; }
                        var bytes = await NotionClient.Download(url);
                        await System.IO.File.WriteAllBytesAsync(file, bytes);
                        n++;
                    }
                }
                Error = null;
            }
            catch (Exception ex)
            {
                Error = "Rasmlarni yuklab bo'lmadi: " + ex.Message;
            }
            Notify();
            return n > 0 ? dir : null;
        }

        public Task DeleteWork(WorkItem w) => Run(async c =>
        {
            await c.MarkDeleted(w.Id);
            Work.Remove(w);
        });
    }
}
