using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Threading;

namespace KotibDesktop
{
    /// <summary>Start (Win) bosilganda o'ng chetda chiqadigan ixcham panel</summary>
    public class PanelWindow : Window
    {
        private readonly Store store;
        private readonly Action<string> openMain;
        private readonly TextBlock dateText = Ui.T("", 13, Ui.Dim);
        private readonly ContentControl statusHost = new ContentControl();
        private readonly TextBlock syncText = Ui.T("", 11, Ui.Muted);
        private readonly Border pinBtn;
        private readonly StackPanel body = new StackPanel();
        private readonly ContentControl formHost = new ContentControl();
        private readonly WrapPanel modeChips = new WrapPanel { Margin = new Thickness(0, 12, 0, 6) };
        private readonly TaskForm taskForm;
        private readonly ExpenseForm expenseForm;
        private readonly TextBlock footer = Ui.T("", 11, Ui.Muted);
        private bool expenseMode;
        public bool Pinned { get; private set; }

        public PanelWindow(Store store, Action<string> openMain)
        {
            this.store = store;
            this.openMain = openMain;
            Title = "Kotib";
            Width = 360;
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ResizeMode = ResizeMode.NoResize;
            ShowInTaskbar = false;
            ShowActivated = false;
            Topmost = true;
            FontFamily = Ui.Font;
            Foreground = Ui.Text;

            taskForm = new TaskForm(store, true);
            expenseForm = new ExpenseForm(store, true);

            // ---- Sarlavha ----
            var head = new Grid();
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var logo = Ui.Logo(36);
            logo.Margin = new Thickness(0, 0, 10, 0);
            head.Children.Add(logo);
            var titleCol = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            titleCol.Children.Add(Ui.T("Kotib", 18, bold: true));
            titleCol.Children.Add(dateText);
            Grid.SetColumn(titleCol, 1);
            head.Children.Add(titleCol);
            pinBtn = IconBtn("📌", "Ochiq qoldirish", () => { Pinned = !Pinned; UpdatePin(); });
            var buttons = Ui.H(2,
                IconBtn("↗", "Kotibni ochish", () => { Hide(); openMain(null); }),
                IconBtn("⟳", "Yangilash", () => _ = store.Load(true)),
                pinBtn,
                IconBtn("✕", "Yopish", () => { Pinned = false; UpdatePin(); Hide(); }));
            buttons.VerticalAlignment = VerticalAlignment.Top;
            Grid.SetColumn(buttons, 2);
            head.Children.Add(buttons);

            var statusRow = Ui.H(8, statusHost, syncText);
            statusRow.Margin = new Thickness(0, 10, 0, 0);

            var top = new StackPanel();
            top.Children.Add(head);
            top.Children.Add(statusRow);
            top.Children.Add(modeChips);
            top.Children.Add(formHost);
            DockPanel.SetDock(top, Dock.Top);

            footer.Margin = new Thickness(0, 8, 0, 0);
            DockPanel.SetDock(footer, Dock.Bottom);

            var scroll = new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = body, Margin = new Thickness(0, 6, 0, 0) };
            var dock = new DockPanel { LastChildFill = true };
            dock.Children.Add(top);
            dock.Children.Add(footer);
            dock.Children.Add(scroll);

            Content = new Border
            {
                CornerRadius = new CornerRadius(16),
                Background = Ui.Hex("#FA1C1D20"),
                BorderBrush = Ui.Line,
                BorderThickness = new Thickness(1),
                Padding = new Thickness(18, 16, 18, 12),
                Margin = new Thickness(10),
                Effect = new DropShadowEffect { BlurRadius = 18, ShadowDepth = 0, Opacity = 0.45, Color = Colors.Black },
                Child = dock,
            };

            Deactivated += (s, e) => { if (!Pinned && !Win32.IsStartMenuForeground()) Hide(); };
            store.Changed += () => Dispatcher.BeginInvoke(new Action(() => { if (IsVisible) Render(); }));
            var timer = new DispatcherTimer { Interval = TimeSpan.FromMinutes(1) };
            timer.Tick += (s, e) => { if (IsVisible) _ = store.Load(false); };
            timer.Start();
            RenderMode();
        }

        private static Border IconBtn(string icon, string tip, Action onClick)
        {
            var b = new Border
            {
                Width = 28,
                Height = 28,
                CornerRadius = new CornerRadius(8),
                Background = Brushes.Transparent,
                Cursor = Cursors.Hand,
                ToolTip = tip,
                Child = new TextBlock { Text = icon, FontSize = 13, Foreground = Ui.Dim, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center },
            };
            b.MouseEnter += (s, e) => b.Background = Ui.CardHover;
            b.MouseLeave += (s, e) => b.Background = Brushes.Transparent;
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
            return b;
        }

        private void UpdatePin() => ((TextBlock)pinBtn.Child).Foreground = Pinned ? Ui.Accent : Ui.Dim;

        private void RenderMode()
        {
            modeChips.Children.Clear();
            modeChips.Children.Add(Ui.Chip("✓ Vazifa", !expenseMode, () => { expenseMode = false; RenderMode(); taskForm.Focus(); }));
            modeChips.Children.Add(Ui.Chip("💸 Harajat", expenseMode, () => { expenseMode = true; RenderMode(); expenseForm.Focus(); }));
            formHost.Content = expenseMode ? expenseForm.Root : taskForm.Root;
        }

        private string lastRect;

        /// <summary>
        /// O'ng chetga, ish maydoni balandligida. Start menyusi ochiq bo'lsa — uning o'ng tomoniga,
        /// ustma-ust tushmasligi uchun (joy kam bo'lsa panel torayadi).
        /// </summary>
        public void PlaceAtRightEdge()
        {
            var wa = SystemParameters.WorkArea;
            double width = 360;
            double left = wa.Right - width - 2;
            var r = Win32.StartRect();
            if (r != null)
            {
                double scale = 1.0;
                try { scale = VisualTreeHelper.GetDpi(this).DpiScaleX; } catch { }
                if (scale <= 0) scale = 1.0;
                double startRight = r.Value.Right / scale;
                double free = wa.Right - startRight - 4;
                if (startRight > wa.Left + wa.Width * 0.3 && startRight < wa.Right - 40 && free >= 270)
                {
                    width = Math.Min(380, free);
                    left = startRight + 2;
                }
                string key = r.Value + " @" + scale.ToString("0.##");
                if (key != lastRect)
                {
                    lastRect = key;
                    Log.Write("Start: " + key + " → panel x=" + left.ToString("0") + " w=" + width.ToString("0"));
                }
            }
            double height = Math.Min(920, wa.Height - 8);
            if (Math.Abs(Width - width) > 1) Width = width;
            if (Math.Abs(Height - height) > 1) Height = height;
            if (Math.Abs(Left - left) > 1) Left = left;
            double top = wa.Bottom - height - 2;
            if (Math.Abs(Top - top) > 1) Top = top;
        }

        public void ShowPassive()
        {
            PlaceAtRightEdge();
            ShowActivated = false;
            Show();
            Render();
            _ = store.Load(false);
        }

        public void ShowActive()
        {
            PlaceAtRightEdge();
            Show();
            Activate();
            Render();
            if (expenseMode) expenseForm.Focus(); else taskForm.Focus();
            _ = store.Load(false);
        }

        private void Render()
        {
            var d = DateTime.Today;
            dateText.Text = Store.WeekdaysUz[(int)d.DayOfWeek] + ", " + d.Day + "-" + Store.MonthsUz[d.Month - 1].ToLowerInvariant();
            statusHost.Content = PageUi.StatusChip(store, d);
            syncText.Text = store.Loading ? "yangilanmoqda…" : store.LastLoad == DateTime.MinValue ? "" : "Notion · " + store.LastLoad.ToString("HH:mm", Store.Inv);
            footer.Text = "Telefon: " + store.S("Yangilangan") + "  ·  Win yoki Win+Shift+K";
            expenseForm.Refresh();

            body.Children.Clear();
            if (store.Error != null)
            {
                var err = Ui.Wrap(store.Error, 12, Ui.Red);
                err.Margin = new Thickness(0, 4, 0, 6);
                body.Children.Add(err);
            }

            // ---- Pul ----
            var money = new Grid { Margin = new Thickness(0, 4, 0, 0) };
            money.ColumnDefinitions.Add(new ColumnDefinition());
            money.ColumnDefinitions.Add(new ColumnDefinition());
            bool cur = store.Month.Year == d.Year && store.Month.Month == d.Month;
            var m1 = MiniStat("Bugun sarflandi", cur ? Store.Som(store.SpentOn(d)) : store.S("Bugun sarflandi"));
            var m2 = MiniStat("⏰ Budilnik", store.S("Keyingi budilnik"));
            m2.Margin = new Thickness(6, 0, 0, 0);
            Grid.SetColumn(m2, 1);
            money.Children.Add(m1);
            money.Children.Add(m2);
            body.Children.Add(money);

            // ---- Har kuni ----
            var habits = store.Habits.Where(h => store.HabitActive(h, d)).ToList();
            if (habits.Count > 0)
            {
                int done = habits.Count(h => store.IsChecked(h, d));
                var sec = Ui.Section("Har kuni · " + done + " / " + habits.Count);
                if (done == habits.Count) sec.Foreground = Ui.Green;
                body.Children.Add(sec);
                foreach (var h in habits) body.Children.Add(Views.HabitRow(store, h, d, false));
            }

            // ---- Bugungi vazifalar ----
            var due = store.Tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Date <= d)
                .OrderBy(t => t.Date).ThenBy(t => t.Time ?? "99").ThenByDescending(t => t.Priority).ToList();
            var doneToday = store.Tasks.Where(t => t.Done && t.Date?.Date == d).ToList();
            body.Children.Add(Ui.Section("Bugun · " + doneToday.Count + " / " + (due.Count + doneToday.Count)));
            if (due.Count + doneToday.Count == 0) body.Children.Add(Ui.T("Bugunga vazifa yo'q", 12.5, Ui.Muted));
            foreach (var t in due.Concat(doneToday)) body.Children.Add(Views.TaskRow(store, t, () => { Hide(); openMain("tasks"); }, t.Date?.Date != d));

            var up = store.Tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Date > d && t.Date.Value.Date <= d.AddDays(3))
                .OrderBy(t => t.Date).ThenBy(t => t.Time ?? "99").Take(4).ToList();
            if (up.Count > 0)
            {
                body.Children.Add(Ui.Section("Yaqin kunlarda"));
                foreach (var t in up) body.Children.Add(Views.TaskRow(store, t, () => { Hide(); openMain("tasks"); }));
            }

            // ---- Kalendar ----
            body.Children.Add(Ui.Section(Store.MonthsUz[d.Month - 1]));
            body.Children.Add(Views.MonthGrid(store, new DateTime(d.Year, d.Month, 1), d, x => { Hide(); openMain("cal"); }, 34));
        }

        private static Border MiniStat(string label, string value)
        {
            var sp = new StackPanel();
            sp.Children.Add(Ui.T(label, 11, Ui.Muted));
            sp.Children.Add(Ui.T(value, 14, Ui.Text, semi: true));
            return new Border { Background = Ui.Card, CornerRadius = new CornerRadius(10), Padding = new Thickness(10, 8, 10, 8), Child = sp };
        }
    }
}
