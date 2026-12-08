using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;
using System.Windows.Threading;

namespace KotibDesktop
{
    public partial class PanelWindow : Window
    {
        private static readonly string[] WeekdaysUz = { "Yakshanba", "Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba" };
        private static readonly string[] MonthsUz = { "yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr" };
        private static readonly string[] WeekShort = { "Du", "Se", "Ch", "Pa", "Ju", "Sh", "Ya" };

        private static readonly Brush Muted = Hex("#9AA0A8");
        private static readonly Brush TextMain = Hex("#F3F3F3");
        private static readonly Brush TextDim = Hex("#8A9098");
        private static readonly Brush Accent = Hex("#4C7DF0");
        private static readonly Brush Red = Hex("#F26B5B");
        private static readonly Brush Orange = Hex("#F5A524");
        private static readonly Brush Gray = Hex("#6B7078");
        private static readonly Brush Card = Hex("#2B2B2B");
        private static readonly Brush Line = Hex("#2E2E2E");

        private readonly AppSettings settings;
        private List<TaskItem> tasks = new List<TaskItem>();
        private Dictionary<string, string> status = new Dictionary<string, string>();
        private DateTime lastLoad = DateTime.MinValue;
        private string error;
        private bool loading;
        public bool Pinned { get; private set; }

        public PanelWindow(AppSettings settings)
        {
            this.settings = settings;
            InitializeComponent();
            AddBox.TextChanged += (s, e) => AddHint.Visibility = string.IsNullOrEmpty(AddBox.Text) ? Visibility.Visible : Visibility.Collapsed;
            AddBox.KeyDown += async (s, e) => { if (e.Key == Key.Enter) await AddTask(); };
            AddBtn.Click += async (s, e) => await AddTask();
            RefreshBtn.Click += async (s, e) => await Reload(true);
            CloseBtn.Click += (s, e) => { Pinned = false; UpdatePin(); Hide(); };
            PinBtn.Click += (s, e) => { Pinned = !Pinned; UpdatePin(); };
            Deactivated += (s, e) => { if (!Pinned && !Win32.IsStartMenuForeground()) Hide(); };
            var timer = new DispatcherTimer { Interval = TimeSpan.FromMinutes(1) };
            timer.Tick += async (s, e) => { if (IsVisible) await Reload(false); };
            timer.Start();
            Render();
        }

        private void UpdatePin() => PinBtn.Foreground = Pinned ? Accent : Hex("#C8CCD2");

        private static Brush Hex(string h) => (Brush)new BrushConverter().ConvertFromString(h);

        /// <summary>O'ng chetga, ish maydoni balandligida joylashtirish</summary>
        public void PlaceAtRightEdge()
        {
            var wa = SystemParameters.WorkArea;
            Height = Math.Min(900, wa.Height - 24);
            Left = wa.Right - Width - 12;
            Top = wa.Bottom - Height - 12;
        }

        public void ShowPassive()
        {
            PlaceAtRightEdge();
            ShowActivated = false;
            Show();
            Render();
            _ = Reload(false);
        }

        public void ShowActive()
        {
            PlaceAtRightEdge();
            Show();
            Activate();
            AddBox.Focus();
            Render();
            _ = Reload(false);
        }

        public async Task Reload(bool force)
        {
            if (loading) return;
            if (!force && (DateTime.Now - lastLoad).TotalSeconds < 20) return;
            if (string.IsNullOrWhiteSpace(settings.Token))
            {
                error = "Notion kaliti kiritilmagan — tray belgisidagi menyudan \"Notion kaliti…\"";
                Render();
                return;
            }
            loading = true;
            SyncText.Text = "yangilanmoqda…";
            try
            {
                var client = new NotionClient(settings.Token);
                var t1 = client.GetTasks(settings.TasksDb);
                var t2 = client.GetStatus(settings.StatusDb);
                await Task.WhenAll(t1, t2);
                tasks = t1.Result;
                status = t2.Result;
                lastLoad = DateTime.Now;
                error = null;
            }
            catch (Exception ex)
            {
                error = ex.Message;
            }
            finally
            {
                loading = false;
                Render();
            }
        }

        private async Task AddTask()
        {
            string raw = AddBox.Text.Trim();
            if (raw.Length == 0) return;
            var p = QuickParse.Parse(raw);
            if (string.IsNullOrWhiteSpace(p.Title)) return;
            if (p.Date == null) p.Date = DateTime.Today;
            AddBox.Text = "";
            try
            {
                await new NotionClient(settings.Token).CreateTask(settings.TasksDb, p);
                await Reload(true);
            }
            catch (Exception ex)
            {
                error = ex.Message;
                Render();
            }
        }

        private async Task Toggle(TaskItem t)
        {
            t.Done = !t.Done;
            Render();
            try
            {
                await new NotionClient(settings.Token).SetDone(t.Id, t.Done);
            }
            catch (Exception ex)
            {
                t.Done = !t.Done;
                error = ex.Message;
                Render();
            }
        }

        private string S(string key, string def = "—") => status.TryGetValue(key, out var v) && !string.IsNullOrWhiteSpace(v) ? v : def;

        // ===================== Chizish =====================

        private void Render()
        {
            var today = DateTime.Today;
            DateText.Text = WeekdaysUz[(int)today.DayOfWeek] + ", " + today.Day + "-" + MonthsUz[today.Month - 1];
            var offDays = new HashSet<string>(S("Dam kunlari", "").Split(',', StringSplitOptions.RemoveEmptyEntries).Select(x => x.Trim()));
            bool off = offDays.Contains(today.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));
            StatusText.Text = S("Kun holati", off ? "Dam olish kuni" : "Ish kuni");
            StatusChip.Background = off ? Hex("#4A1F1B") : Hex("#22304F");
            StatusText.Foreground = off ? Hex("#FFB4A8") : Hex("#B9C9FF");
            SyncText.Text = loading ? "yangilanmoqda…" : lastLoad == DateTime.MinValue ? "Notion" : "Notion · " + lastLoad.ToString("HH:mm", CultureInfo.InvariantCulture);
            FooterText.Text = "Telefondan: " + S("Yangilangan") + "  ·  Win yoki Win+Shift+K";

            Body.Children.Clear();
            if (error != null)
            {
                Body.Children.Add(new TextBlock { Text = error, Foreground = Red, FontSize = 12, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 0, 0, 10) });
            }

            // ---- Bugun ----
            var due = tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Date <= today)
                .OrderBy(t => t.Date).ThenBy(t => t.Time ?? "99").ThenByDescending(t => t.Priority).ToList();
            var doneToday = tasks.Where(t => t.Done && t.Date != null && t.Date.Value.Date == today).ToList();
            Body.Children.Add(SectionHeader("Bugun", doneToday.Count + " / " + (due.Count + doneToday.Count)));
            if (due.Count + doneToday.Count == 0)
                Body.Children.Add(new TextBlock { Text = "Bugunga vazifa yo'q", Foreground = TextDim, FontSize = 12, Margin = new Thickness(0, 2, 0, 6) });
            foreach (var t in due.Concat(doneToday)) Body.Children.Add(TaskRow(t, today));

            // ---- Kelgusi ----
            var upcoming = tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Date > today && t.Date.Value.Date <= today.AddDays(7))
                .OrderBy(t => t.Date).ThenBy(t => t.Time ?? "99").Take(5).ToList();
            var noDate = tasks.Where(t => !t.Done && t.Date == null).Take(3).ToList();
            if (upcoming.Count > 0)
            {
                Body.Children.Add(SectionHeader("Kelgusi 7 kun", ""));
                foreach (var t in upcoming) Body.Children.Add(TaskRow(t, today));
            }
            if (noDate.Count > 0)
            {
                Body.Children.Add(SectionHeader("Sanasiz", ""));
                foreach (var t in noDate) Body.Children.Add(TaskRow(t, today));
            }

            // ---- Kalendar ----
            Body.Children.Add(SectionHeader(Cap(MonthsUz[today.Month - 1]), ""));
            Body.Children.Add(Calendar(today, offDays));

            // ---- Pul ----
            var money = new UniformGrid { Columns = 2, Margin = new Thickness(0, 12, 0, 0) };
            money.Children.Add(MoneyCard("Bugun", S("Bugun sarflandi")));
            money.Children.Add(MoneyCard(S("Oy nomi", Cap(MonthsUz[today.Month - 1])), S("Oy harajati")));
            Body.Children.Add(money);

            // ---- Budilnik va joylar ----
            Body.Children.Add(new TextBlock { Text = "⏰  Budilnik: " + S("Keyingi budilnik"), Foreground = Hex("#C8CCD2"), FontSize = 12, Margin = new Thickness(0, 12, 0, 0) });
            string places = S("Joy eslatmalari", "");
            if (places.Length > 0)
                foreach (var pl in places.Split('|'))
                    Body.Children.Add(new TextBlock { Text = "📍  " + pl.Trim(), Foreground = Hex("#C8CCD2"), FontSize = 12, Margin = new Thickness(0, 4, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis });
        }

        private static string Cap(string s) => string.IsNullOrEmpty(s) ? s : char.ToUpper(s[0]) + s.Substring(1);

        private UIElement SectionHeader(string left, string right)
        {
            var g = new Grid { Margin = new Thickness(0, 12, 0, 4) };
            g.Children.Add(new TextBlock { Text = left.ToUpperInvariant(), FontSize = 11, FontWeight = FontWeights.Bold, Foreground = Muted });
            g.Children.Add(new TextBlock { Text = right, FontSize = 11, FontWeight = FontWeights.Bold, Foreground = Muted, HorizontalAlignment = HorizontalAlignment.Right });
            return g;
        }

        private string DateLabel(TaskItem t, DateTime today)
        {
            if (t.Date == null) return t.Time ?? "";
            var d = t.Date.Value.Date;
            string day = d == today ? "" : d == today.AddDays(1) ? "ertaga" : d == today.AddDays(-1) ? "kecha"
                : (d > today && d < today.AddDays(7)) ? WeekdaysUz[(int)d.DayOfWeek].ToLowerInvariant() : d.Day + "-" + MonthsUz[d.Month - 1];
            return string.Join(", ", new[] { day, t.Time }.Where(x => !string.IsNullOrEmpty(x)));
        }

        private UIElement TaskRow(TaskItem t, DateTime today)
        {
            var g = new Grid { Margin = new Thickness(0, 1, 0, 1) };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

            var ringBrush = t.Done ? Accent : t.Priority == 2 ? Red : t.Priority == 1 ? Orange : Gray;
            var circle = new Ellipse { Width = 16, Height = 16, StrokeThickness = 2, Stroke = ringBrush, Fill = t.Done ? Accent : Brushes.Transparent };
            var check = new Button
            {
                Content = circle, Background = Brushes.Transparent, BorderThickness = new Thickness(0), Cursor = Cursors.Hand,
                Padding = new Thickness(0), Margin = new Thickness(0, 4, 10, 4), VerticalAlignment = VerticalAlignment.Top,
                ToolTip = t.Done ? "Qayta ochish" : "Bajarildi",
            };
            check.Click += async (s, e) => await Toggle(t);
            g.Children.Add(check);

            var col = new StackPanel { Margin = new Thickness(0, 3, 0, 5) };
            var title = new TextBlock
            {
                Text = t.Title, FontSize = 13, TextWrapping = TextWrapping.Wrap, Cursor = Cursors.Hand,
                Foreground = t.Done ? TextDim : TextMain,
                TextDecorations = t.Done ? TextDecorations.Strikethrough : null,
                ToolTip = "Notion'da ochish",
            };
            title.MouseLeftButtonUp += (s, e) => { try { Process.Start(new ProcessStartInfo(t.Url) { UseShellExecute = true }); } catch { } };
            col.Children.Add(title);
            bool late = !t.Done && t.Date != null && t.Date.Value.Date < today;
            var meta = string.Join(" · ", new[] { DateLabel(t, today), t.Tag, t.Repeat != "" ? "↻" : "" }.Where(x => !string.IsNullOrEmpty(x)));
            if (meta.Length > 0) col.Children.Add(new TextBlock { Text = meta, FontSize = 11, Foreground = late ? Red : Muted });
            Grid.SetColumn(col, 1);
            g.Children.Add(col);

            var border = new Border { BorderBrush = Line, BorderThickness = new Thickness(0, 0, 0, 1), Child = g };
            return border;
        }

        private UIElement Calendar(DateTime today, HashSet<string> offDays)
        {
            var grid = new UniformGrid { Columns = 7 };
            for (int i = 0; i < 7; i++)
                grid.Children.Add(new TextBlock { Text = WeekShort[i], FontSize = 11, Foreground = i >= 5 ? Red : Muted, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 0, 0, 2) });
            var first = new DateTime(today.Year, today.Month, 1);
            int offset = ((int)first.DayOfWeek + 6) % 7;
            int days = DateTime.DaysInMonth(today.Year, today.Month);
            var taskDays = new HashSet<int>(tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Month == today.Month && t.Date.Value.Year == today.Year).Select(t => t.Date.Value.Day));
            int cells = ((offset + days + 6) / 7) * 7;
            for (int i = 0; i < cells; i++)
            {
                int d = i - offset + 1;
                var cell = new Grid { Height = 28 };
                if (d >= 1 && d <= days)
                {
                    var date = new DateTime(today.Year, today.Month, d);
                    bool isOff = offDays.Contains(date.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture)) || (offDays.Count == 0 && i % 7 >= 5);
                    if (date == today)
                        cell.Children.Add(new Ellipse { Width = 24, Height = 24, Fill = Accent, HorizontalAlignment = HorizontalAlignment.Center });
                    cell.Children.Add(new TextBlock
                    {
                        Text = d.ToString(CultureInfo.InvariantCulture), FontSize = 11,
                        Foreground = date == today ? Brushes.White : isOff ? Red : Hex("#E6E6E6"),
                        FontWeight = date == today ? FontWeights.Bold : FontWeights.Normal,
                        HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
                    });
                    if (taskDays.Contains(d) && date != today)
                        cell.Children.Add(new Ellipse { Width = 4, Height = 4, Fill = Accent, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 0, 1) });
                }
                grid.Children.Add(cell);
            }
            return grid;
        }

        private UIElement MoneyCard(string label, string value)
        {
            var sp = new StackPanel();
            sp.Children.Add(new TextBlock { Text = label, FontSize = 11, Foreground = Muted });
            sp.Children.Add(new TextBlock { Text = value, FontSize = 14, FontWeight = FontWeights.SemiBold, Foreground = TextMain, Margin = new Thickness(0, 2, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis });
            return new Border { Background = Card, CornerRadius = new CornerRadius(8), Padding = new Thickness(10, 8, 10, 8), Margin = new Thickness(0, 0, 4, 0), Child = sp };
        }
    }
}
