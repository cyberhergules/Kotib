using System;
using System.Globalization;
using System.Linq;
using System.Text.RegularExpressions;

namespace KotibDesktop
{
    /// <summary>"ertaga 15:00 hisobot ! #ish" -> sarlavha, sana, vaqt, muhimlik, teg (telefondagi bilan bir xil)</summary>
    public class ParsedTask
    {
        public string Title = "";
        public DateTime? Date;
        public string Time;
        public int Priority;
        public string Project = "";
        public string Repeat = "";
    }

    public static class QuickParse
    {
        private static readonly string[] Weekdays = { "dushanba", "seshanba", "chorshanba", "payshanba", "juma", "shanba", "yakshanba" };
        private static readonly string[] Months = { "yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr" };
        private const RegexOptions IC = RegexOptions.IgnoreCase | RegexOptions.CultureInvariant;

        public static ParsedTask Parse(string input)
        {
            var r = new ParsedTask();
            string s = " " + input.Trim() + " ";
            DateTime today = DateTime.Today;

            bool Take(string pattern, Action<Match> act)
            {
                var m = Regex.Match(s, pattern, IC);
                if (!m.Success) return false;
                act(m);
                s = " " + s.Remove(m.Index, m.Length).Trim() + " ";
                return true;
            }

            Take(@"\s#([\p{L}0-9_-]+)", m => r.Project = Cap(m.Groups[1].Value));
            Take(@"\s(!{1,3}|muhim)(?=\s)", m => r.Priority = 2);
            Take(@"\shar\s+kuni(?=\s)", m => r.Repeat = "DAILY");
            Take(@"\shar\s+hafta(?=\s)", m => r.Repeat = "WEEKLY");
            Take(@"\shar\s+oy(?=\s)", m => r.Repeat = "MONTHLY");
            Take(@"\sish\s+kunlari(?=\s)", m => r.Repeat = "WORKDAYS");
            if (!Take(@"\s(?:soat\s+)?([01]?\d|2[0-3]):([0-5]\d)(?=\s)", m => r.Time = int.Parse(m.Groups[1].Value).ToString("00") + ":" + m.Groups[2].Value))
                Take(@"\ssoat\s+([01]?\d|2[0-3])(?=\s)", m => r.Time = int.Parse(m.Groups[1].Value).ToString("00") + ":00");

            Take(@"\s(bugun|ertaga|indinga)(?=\s)", m =>
            {
                string w = m.Groups[1].Value.ToLowerInvariant();
                r.Date = w == "bugun" ? today : w == "ertaga" ? today.AddDays(1) : today.AddDays(2);
            });
            if (r.Date == null)
            {
                for (int i = 0; i < Weekdays.Length && r.Date == null; i++)
                {
                    int idx = i;
                    Take(@"\s" + Weekdays[i] + @"(?:ga|da)?(?=\s)", m =>
                    {
                        int target = (idx + 1) % 7; // DayOfWeek: Sunday=0
                        int diff = (target - (int)today.DayOfWeek + 7) % 7;
                        r.Date = today.AddDays(diff);
                    });
                }
            }
            if (r.Date == null)
            {
                Take(@"\s(\d{1,2})[-\s]?(" + string.Join("|", Months) + @")(?:ga|da|gacha)?(?=\s)", m =>
                {
                    int day = int.Parse(m.Groups[1].Value);
                    int month = Array.IndexOf(Months, m.Groups[2].Value.ToLowerInvariant()) + 1;
                    r.Date = SafeDate(today, day, month, null);
                });
            }
            if (r.Date == null)
            {
                Take(@"\s(\d{1,2})\.(\d{1,2})(?:\.(\d{4}))?(?=\s)", m =>
                {
                    int? y = m.Groups[3].Success ? int.Parse(m.Groups[3].Value) : (int?)null;
                    r.Date = SafeDate(today, int.Parse(m.Groups[1].Value), int.Parse(m.Groups[2].Value), y);
                });
            }
            if (r.Date == null && (r.Time != null || r.Repeat != "")) r.Date = today;

            r.Title = Cap(Regex.Replace(s.Trim(), @"\s+", " "));
            return r;
        }

        private static DateTime? SafeDate(DateTime today, int day, int month, int? year)
        {
            try
            {
                var d = new DateTime(year ?? today.Year, month, day);
                if (year == null && d < today) d = d.AddYears(1);
                return d;
            }
            catch { return null; }
        }

        private static string Cap(string s) => string.IsNullOrEmpty(s) ? s : char.ToUpper(s[0], CultureInfo.InvariantCulture) + s.Substring(1);
    }
}
