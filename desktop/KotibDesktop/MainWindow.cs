using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;

namespace KotibDesktop
{
    /// <summary>To'liq Kotib oynasi: Bosh, Vazifalar, Kalendar, Harajatlar, Qarzlar, Qo'shimcha ish</summary>
    public class MainWindow : Window
    {
        private readonly Store store;
        private readonly StackPanel nav = new StackPanel();
        private readonly ContentControl content = new ContentControl();
        private readonly TextBlock syncText = Ui.T("", 11.5, Ui.Muted);
        private readonly TextBlock errorText = Ui.Wrap("", 11.5, Ui.Red);
        private string page = "home";
        private readonly Dictionary<string, IPage> pages = new Dictionary<string, IPage>();

        private static readonly (string Id, string Icon, string Label)[] Items =
        {
            ("home", "🏠", "Bosh"), ("tasks", "✓", "Vazifalar"), ("cal", "📅", "Kalendar"),
            ("money", "💸", "Harajatlar"), ("debts", "🤝", "Qarzlar"), ("work", "⏱", "Qo'shimcha ish"), ("trips", "🚕", "Ish yo'li"),
        };

        public MainWindow(Store store)
        {
            this.store = store;
            Title = "Kotib";
            Width = 1180;
            Height = 780;
            MinWidth = 920;
            MinHeight = 600;
            Background = Ui.Bg;
            FontFamily = Ui.Font;
            Foreground = Ui.Text;
            WindowStartupLocation = WindowStartupLocation.CenterScreen;
            try { Icon = System.Windows.Media.Imaging.BitmapFrame.Create(new Uri("pack://application:,,,/kotib.ico")); } catch { }

            var root = new Grid();
            root.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(220) });
            root.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

            // ---- Chap menyu ----
            var side = new DockPanel { Background = Ui.Panel, LastChildFill = false };
            var brand = Ui.H(10, Ui.Logo(30), Ui.T("Kotib", 20, bold: true));
            brand.Margin = new Thickness(20, 22, 0, 24);
            DockPanel.SetDock(brand, Dock.Top);
            side.Children.Add(brand);
            DockPanel.SetDock(nav, Dock.Top);
            nav.Margin = new Thickness(10, 0, 10, 0);
            side.Children.Add(nav);
            var foot = new StackPanel { Margin = new Thickness(18, 0, 14, 18) };
            foot.Children.Add(errorText);
            foot.Children.Add(syncText);
            var refresh = Ui.Btn("⟳  Yangilash", () => _ = store.Load(true), size: 12, pad: new Thickness(10, 6, 10, 6));
            refresh.HorizontalAlignment = HorizontalAlignment.Left;
            refresh.Margin = new Thickness(0, 8, 0, 0);
            foot.Children.Add(refresh);
            DockPanel.SetDock(foot, Dock.Bottom);
            side.Children.Add(foot);
            root.Children.Add(side);

            // ---- Asosiy qism ----
            var scroll = new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = content, Padding = new Thickness(32, 24, 32, 24) };
            Grid.SetColumn(scroll, 1);
            root.Children.Add(scroll);
            Content = root;

            store.Changed += () => Dispatcher.BeginInvoke(new Action(RefreshAll));
            KeyDown += (s, e) => { if (e.Key == Key.F5) _ = store.Load(true); };
            Activated += (s, e) => _ = store.Load(false);
            Go("home");
        }

        public bool Quitting;

        protected override void OnClosing(CancelEventArgs e)
        {
            // Yopilmaydi — tray'ga yashirinadi (dasturdan chiqish: tray menyusi → Chiqish)
            if (Quitting) return;
            e.Cancel = true;
            Hide();
        }

        public void ShowAndFocus(string to = null)
        {
            if (to != null) Go(to);
            Show();
            if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
            Activate();
            _ = store.Load(false);
        }

        private void Go(string id)
        {
            page = id;
            if (!pages.TryGetValue(id, out var p))
            {
                p = id switch
                {
                    "tasks" => new TasksPage(store, this),
                    "cal" => new CalendarPage(store, this),
                    "money" => new MoneyPage(store),
                    "debts" => new DebtsPage(store),
                    "work" => new WorkPage(store),
                    "trips" => new TripsPage(store),
                    _ => new HomePage(store, this, Go),
                };
                pages[id] = p;
            }
            content.Content = p.Root;
            RenderNav();
            p.Refresh();
        }

        private void RenderNav()
        {
            nav.Children.Clear();
            foreach (var (id, icon, label) in Items)
            {
                bool sel = id == page;
                var row = Ui.H(12, new TextBlock { Text = icon, FontSize = 15, Width = 20, TextAlignment = TextAlignment.Center, Foreground = sel ? Ui.Text : Ui.Dim },
                    Ui.T(label, 14, sel ? Ui.Text : Ui.Dim, semi: sel));
                var b = new Border
                {
                    Child = row,
                    Padding = new Thickness(12, 9, 12, 9),
                    Margin = new Thickness(0, 0, 0, 2),
                    CornerRadius = new CornerRadius(10),
                    Background = sel ? Ui.AccentSoft : Brushes.Transparent,
                    Cursor = Cursors.Hand,
                };
                var target = id;
                if (!sel)
                {
                    b.MouseEnter += (s, e) => b.Background = Ui.CardHover;
                    b.MouseLeave += (s, e) => b.Background = Brushes.Transparent;
                }
                b.MouseLeftButtonUp += (s, e) => Go(target);
                nav.Children.Add(b);
            }
        }

        private void RefreshAll()
        {
            syncText.Text = store.Loading ? "Yangilanmoqda…" : store.LastLoad == DateTime.MinValue ? "Notion" : "Notion · " + store.LastLoad.ToString("HH:mm", Store.Inv) +
                "\nTelefon: " + store.S("Yangilangan");
            errorText.Text = store.Error ?? "";
            errorText.Visibility = store.Error == null ? Visibility.Collapsed : Visibility.Visible;
            if (pages.TryGetValue(page, out var p)) p.Refresh();
        }

        public void EditTask(TaskItem t) => new TaskDialog(store, t) { Owner = this }.ShowDialog();
    }

    public interface IPage
    {
        UIElement Root { get; }
        void Refresh();
    }

    internal static class PageUi
    {
        public static StackPanel Header(string title, string sub, UIElement right = null)
        {
            var g = new Grid { Margin = new Thickness(0, 0, 0, 16) };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var col = new StackPanel();
            col.Children.Add(Ui.T(title, 26, bold: true));
            if (sub != null) col.Children.Add(Ui.T(sub, 13, Ui.Muted));
            g.Children.Add(col);
            if (right != null)
            {
                Grid.SetColumn(right, 1);
                g.Children.Add(right);
            }
            var sp = new StackPanel();
            sp.Children.Add(g);
            return sp;
        }

        public static UIElement MonthNav(Store store, Action after = null)
        {
            var m = store.Month;
            return Ui.H(6,
                Ui.Btn("‹", () => { _ = store.SetMonth(m.AddMonths(-1)); after?.Invoke(); }, pad: new Thickness(12, 4, 12, 4)),
                Ui.T(Store.MonthsUz[m.Month - 1] + " " + m.Year, 15, semi: true),
                Ui.Btn("›", () => { _ = store.SetMonth(m.AddMonths(1)); after?.Invoke(); }, pad: new Thickness(12, 4, 12, 4)));
        }

        public static Grid Columns(UIElement left, UIElement right, double leftStar = 1.15, double rightStar = 1)
        {
            var g = new Grid();
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(leftStar, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(18) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(rightStar, GridUnitType.Star) });
            g.Children.Add(left);
            Grid.SetColumn(right, 2);
            g.Children.Add(right);
            return g;
        }

        public static Border StatusChip(Store store, DateTime day)
        {
            bool off = store.IsOff(day);
            string text = day.Date == DateTime.Today ? store.S("Kun holati", off ? "Dam olish kuni" : "Ish kuni") : off ? "Dam olish kuni" : "Ish kuni";
            return new Border
            {
                Background = off ? Ui.RedSoft : Ui.AccentSoft,
                CornerRadius = new CornerRadius(10),
                Padding = new Thickness(10, 3, 10, 3),
                HorizontalAlignment = HorizontalAlignment.Left,
                Child = Ui.T(text, 11.5, off ? Ui.Hex("#FFB4A8") : Ui.Hex("#B9C9FF"), semi: true),
            };
        }
    }

    // ===================== Bosh =====================

    internal class HomePage : IPage
    {
        private readonly Store store;
        private readonly MainWindow win;
        private readonly Action<string> go;
        private readonly StackPanel root = new StackPanel();
        private readonly StackPanel head = new StackPanel();
        private readonly WrapPanel stats = new WrapPanel();
        private readonly StackPanel today = new StackPanel();
        private readonly StackPanel recent = new StackPanel();
        private readonly TaskForm taskForm;
        private readonly ExpenseForm expForm;
        public UIElement Root => root;

        public HomePage(Store store, MainWindow win, Action<string> go)
        {
            this.store = store;
            this.win = win;
            this.go = go;
            taskForm = new TaskForm(store, false, () => win);
            expForm = new ExpenseForm(store, true);
            root.Children.Add(head);
            root.Children.Add(stats);

            var left = new StackPanel();
            var todayBox = new StackPanel();
            todayBox.Children.Add(Ui.T("Bugun", 16, semi: true));
            todayBox.Children.Add(today);
            taskForm.Root.Margin = new Thickness(0, 10, 0, 0);
            todayBox.Children.Add(taskForm.Root);
            left.Children.Add(Ui.CardBox(todayBox));

            var right = new StackPanel();
            var expBox = new StackPanel();
            expBox.Children.Add(Ui.T("Harajat qo'shish", 16, semi: true));
            expForm.Root.Margin = new Thickness(0, 10, 0, 0);
            expBox.Children.Add(expForm.Root);
            right.Children.Add(Ui.CardBox(expBox));
            var recBox = new StackPanel();
            recBox.Children.Add(Ui.T("Oxirgi harajatlar", 16, semi: true));
            recBox.Children.Add(recent);
            right.Children.Add(Ui.CardBox(recBox));
            root.Children.Add(PageUi.Columns(left, right));
        }

        public void Refresh()
        {
            var d = DateTime.Today;
            head.Children.Clear();
            int hour = DateTime.Now.Hour;
            string hello = hour < 5 ? "Xayrli tun" : hour < 12 ? "Xayrli tong" : hour < 18 ? "Xayrli kun" : "Xayrli kech";
            var h = PageUi.Header(hello, Store.WeekdaysUz[(int)d.DayOfWeek] + ", " + d.Day + "-" + Store.MonthsUz[d.Month - 1].ToLowerInvariant() + " " + d.Year);
            head.Children.Add(h);
            var chip = PageUi.StatusChip(store, d);
            chip.Margin = new Thickness(0, -8, 0, 16);
            head.Children.Add(chip);

            stats.Children.Clear();
            stats.Children.Add(Ui.Stat("Bugun sarflandi", Store.Som(store.Month.Month == d.Month && store.Month.Year == d.Year ? store.SpentOn(d) : 0)));
            stats.Children.Add(Ui.Stat("Shu oy", Store.Som(store.SpentMonth())));
            stats.Children.Add(Ui.Stat("Budilnik (telefonda)", store.S("Keyingi budilnik")));
            var hours = store.Work.Sum(w => w.Hours);
            stats.Children.Add(Ui.Stat("Qo'shimcha ish", hours.ToString("0.#", Store.Inv) + " soat"));

            today.Children.Clear();
            var habits = store.Habits.Where(x => store.HabitActive(x, d)).ToList();
            if (habits.Count > 0)
            {
                int done = habits.Count(x => store.IsChecked(x, d));
                var sec = Ui.Section("Har kuni · " + done + " / " + habits.Count);
                if (done == habits.Count) sec.Foreground = Ui.Green;
                today.Children.Add(sec);
                foreach (var x in habits) today.Children.Add(Views.HabitRow(store, x, d, false));
            }
            var due = store.Tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Date <= d)
                .OrderBy(t => t.Date).ThenBy(t => t.Time ?? "99").ThenByDescending(t => t.Priority).ToList();
            var doneToday = store.Tasks.Where(t => t.Done && t.Date?.Date == d).ToList();
            today.Children.Add(Ui.Section("Vazifalar · " + doneToday.Count + " / " + (due.Count + doneToday.Count)));
            if (due.Count + doneToday.Count == 0) today.Children.Add(Ui.T("Bugunga vazifa yo'q", 13, Ui.Muted));
            foreach (var t in due.Concat(doneToday)) today.Children.Add(Views.TaskRow(store, t, () => win.EditTask(t), t.Date?.Date != d));
            var up = store.Tasks.Where(t => !t.Done && t.Date != null && t.Date.Value.Date > d && t.Date.Value.Date <= d.AddDays(3)).OrderBy(t => t.Date).Take(5).ToList();
            if (up.Count > 0)
            {
                today.Children.Add(Ui.Section("Yaqin kunlarda"));
                foreach (var t in up) today.Children.Add(Views.TaskRow(store, t, () => win.EditTask(t)));
            }

            expForm.Refresh();
            recent.Children.Clear();
            var list = store.Expenses.OrderByDescending(e => e.When).Take(7).ToList();
            if (list.Count == 0) recent.Children.Add(Ui.T("Hali harajat yo'q", 13, Ui.Muted));
            foreach (var e in list) recent.Children.Add(Views.ExpenseRow(store, e, true, null));
            var all = Ui.Btn("Hammasi →", () => go("money"), size: 12, pad: new Thickness(10, 5, 10, 5));
            all.HorizontalAlignment = HorizontalAlignment.Left;
            all.Margin = new Thickness(0, 8, 0, 0);
            recent.Children.Add(all);
        }
    }

    // ===================== Vazifalar =====================

    internal class TasksPage : IPage
    {
        private readonly Store store;
        private readonly MainWindow win;
        private readonly StackPanel root = new StackPanel();
        private readonly StackPanel habitsBox = new StackPanel();
        private readonly StackPanel list = new StackPanel();
        private readonly TaskForm form;
        private readonly TextBox habitBox;
        private readonly TextBox habitTime;
        private bool habitWork;
        private readonly WrapPanel habitChips = new WrapPanel { Margin = new Thickness(0, 6, 0, 0) };
        private bool showDone;
        public UIElement Root => root;

        public TasksPage(Store store, MainWindow win)
        {
            this.store = store;
            this.win = win;
            root.Children.Add(PageUi.Header("Vazifalar", "Telefondagi bilan bir xil — Notion orqali"));
            form = new TaskForm(store, false, () => win);
            root.Children.Add(Ui.CardBox(form.Root));

            var left = new StackPanel();
            left.Children.Add(list);

            var right = new StackPanel();
            var hb = new StackPanel();
            hb.Children.Add(Ui.T("↻ Har kungi vazifalar", 16, semi: true));
            hb.Children.Add(Ui.Wrap("Har kuni ro'yxatda turadi, har kuni alohida belgilanadi.", 12, Ui.Muted));
            hb.Children.Add(habitsBox);
            habitBox = Ui.Input("Masalan: onamga tel");
            habitBox.Margin = new Thickness(0, 10, 0, 0);
            habitBox.KeyDown += (s, e) => { if (e.Key == Key.Enter) AddHabit(); };
            hb.Children.Add(habitBox);
            habitTime = Ui.Input("Eslatma 19:00 (ixtiyoriy)", 12, 190);
            hb.Children.Add(habitChips);
            right.Children.Add(Ui.CardBox(hb));
            root.Children.Add(PageUi.Columns(left, right, 1.3, 1));
            RenderHabitChips();
        }

        private void RenderHabitChips()
        {
            habitChips.Children.Clear();
            habitChips.Children.Add(Ui.Chip("Har kuni", !habitWork, () => { habitWork = false; RenderHabitChips(); }));
            habitChips.Children.Add(Ui.Chip("Faqat ish kunlari", habitWork, () => { habitWork = true; RenderHabitChips(); }));
            habitTime.Margin = new Thickness(0, 0, 6, 6);
            if (habitTime.Parent is Panel old) old.Children.Remove(habitTime);
            habitChips.Children.Add(habitTime);
            habitChips.Children.Add(Ui.Btn("Qo'shish", AddHabit, primary: true, size: 12, pad: new Thickness(12, 5, 12, 5)));
        }

        private void AddHabit()
        {
            string t = habitBox.Text.Trim();
            if (t.Length == 0) return;
            string time = Ui.ParseHm(habitTime.Text);
            habitBox.Text = "";
            habitTime.Text = "";
            _ = store.AddHabit(t, habitWork ? "WORKDAYS" : "DAILY", time);
        }

        public void Refresh()
        {
            var d = DateTime.Today;
            habitsBox.Children.Clear();
            if (store.Habits.Count == 0) habitsBox.Children.Add(Ui.T("Hali yo'q", 13, Ui.Muted));
            foreach (var h in store.Habits)
            {
                var hh = h;
                if (store.HabitActive(h, d)) habitsBox.Children.Add(Views.HabitRow(store, h, d, true, () =>
                {
                    if (MessageBox.Show("\"" + hh.Title + "\" o'chirilsinmi? (tarix saqlanadi)", "Kotib", MessageBoxButton.YesNo) == MessageBoxResult.Yes) _ = store.DeleteHabit(hh);
                }));
                else habitsBox.Children.Add(Ui.Row(Ui.CheckMark(false, true, Ui.Muted, null, false), h.Title, "bugun dam kuni", extra: Ui.XBtn(() => _ = store.DeleteHabit(hh))));
            }

            list.Children.Clear();
            var open = store.Tasks.Where(t => !t.Done).ToList();
            string ds(DateTime x) => x.ToString("yyyy-MM-dd", Store.Inv);
            var groups = new List<(string, List<TaskItem>, bool)>
            {
                ("Muddati o'tgan", open.Where(t => t.Date != null && t.Date.Value.Date < d).ToList(), true),
                ("Bugun", open.Where(t => t.Date?.Date == d).ToList(), false),
                ("Ertaga", open.Where(t => t.Date?.Date == d.AddDays(1)).ToList(), true),
                ("Shu hafta", open.Where(t => t.Date != null && t.Date.Value.Date > d.AddDays(1) && t.Date.Value.Date <= d.AddDays(7)).ToList(), true),
                ("Keyinroq", open.Where(t => t.Date != null && t.Date.Value.Date > d.AddDays(7)).ToList(), true),
                ("Sanasiz", open.Where(t => t.Date == null).ToList(), false),
            };
            bool any = false;
            foreach (var (title, items, showDate) in groups)
            {
                if (items.Count == 0) continue;
                any = true;
                var sec = Ui.Section(title + " · " + items.Count);
                if (title.StartsWith("Muddati")) sec.Foreground = Ui.Red;
                list.Children.Add(sec);
                foreach (var t in items.OrderBy(t => t.Date).ThenBy(t => t.Time ?? "99").ThenByDescending(t => t.Priority))
                    list.Children.Add(Views.TaskRow(store, t, () => win.EditTask(t), showDate));
            }
            if (!any) list.Children.Add(Ui.T("Ochiq vazifa yo'q 🎉", 14, Ui.Muted));
            var done = store.Tasks.Where(t => t.Done).OrderByDescending(t => t.Date).ToList();
            if (done.Count > 0)
            {
                var toggle = Ui.Btn(showDone ? "Bajarilganlarni yashirish" : "Bajarilganlar (" + done.Count + ")", () => { showDone = !showDone; Refresh(); }, size: 12, pad: new Thickness(10, 5, 10, 5));
                toggle.HorizontalAlignment = HorizontalAlignment.Left;
                toggle.Margin = new Thickness(0, 16, 0, 6);
                list.Children.Add(toggle);
                if (showDone) foreach (var t in done.Take(40)) list.Children.Add(Views.TaskRow(store, t, () => win.EditTask(t)));
            }
            _ = ds(d);
        }
    }

    // ===================== Kalendar =====================

    internal class CalendarPage : IPage
    {
        private readonly Store store;
        private readonly MainWindow win;
        private readonly StackPanel root = new StackPanel();
        private readonly StackPanel top = new StackPanel();
        private readonly StackPanel gridBox = new StackPanel();
        private readonly StackPanel dayBox = new StackPanel();
        private readonly TaskForm dayForm;
        private DateTime selected = DateTime.Today;
        public UIElement Root => root;

        public CalendarPage(Store store, MainWindow win)
        {
            this.store = store;
            this.win = win;
            dayForm = new TaskForm(store, true, () => win) { FixedDate = DateTime.Today };
            root.Children.Add(top);
            var left = Ui.CardBox(gridBox, new Thickness(18));
            var dayCard = new StackPanel();
            dayCard.Children.Add(dayBox);
            dayForm.Root.Margin = new Thickness(0, 12, 0, 0);
            dayCard.Children.Add(dayForm.Root);
            root.Children.Add(PageUi.Columns(left, Ui.CardBox(dayCard), 1.2, 1));
        }

        public void Refresh()
        {
            top.Children.Clear();
            top.Children.Add(PageUi.Header("Kalendar", "Dam olish va bayram kunlari telefondagi bilan bir xil", PageUi.MonthNav(store)));

            gridBox.Children.Clear();
            gridBox.Children.Add(Views.MonthGrid(store, store.Month, selected, d => { selected = d; Refresh(); }, 52));
            var legend = Ui.H(14, Ui.T("dam / bayram", 11.5, Ui.Red), Ui.T("● vazifa", 11.5, Ui.Accent), Ui.T("● qo'shimcha ish", 11.5, Ui.Green), Ui.T("▬ har kuni", 11.5, Ui.Green));
            legend.Margin = new Thickness(0, 10, 0, 0);
            gridBox.Children.Add(legend);

            dayBox.Children.Clear();
            var t = Ui.T(Store.DayTitle(selected), 17, semi: true);
            dayBox.Children.Add(t);
            var chip = PageUi.StatusChip(store, selected);
            chip.Margin = new Thickness(0, 6, 0, 4);
            dayBox.Children.Add(chip);
            dayForm.FixedDate = selected;

            var habits = store.Habits.Where(h => store.HabitActive(h, selected)).ToList();
            if (habits.Count > 0)
            {
                int done = habits.Count(h => store.IsChecked(h, selected));
                var sec = Ui.Section("Har kuni · " + done + " / " + habits.Count);
                if (done == habits.Count) sec.Foreground = Ui.Green;
                dayBox.Children.Add(sec);
                foreach (var h in habits) dayBox.Children.Add(Views.HabitRow(store, h, selected, false));
            }
            var tasks = store.Tasks.Where(x => x.Date?.Date == selected.Date).OrderBy(x => x.Done).ThenBy(x => x.Time ?? "99").ToList();
            dayBox.Children.Add(Ui.Section("Vazifalar"));
            if (tasks.Count == 0) dayBox.Children.Add(Ui.T("Vazifa yo'q", 13, Ui.Muted));
            foreach (var x in tasks) dayBox.Children.Add(Views.TaskRow(store, x, () => win.EditTask(x), false));

            var w = store.Work.FirstOrDefault(x => x.Date == selected.Date);
            if (w != null)
            {
                dayBox.Children.Add(Ui.Section("Qo'shimcha ish"));
                dayBox.Children.Add(Ui.T(WorkPage.Describe(store, w), 13, Ui.Green, semi: true));
            }
            var exps = store.Expenses.Where(e => e.When.Date == selected.Date).ToList();
            if (exps.Count > 0)
            {
                dayBox.Children.Add(Ui.Section("Harajat · " + Store.Som(exps.Where(e => !e.Income).Sum(e => e.Amount))));
                foreach (var e in exps.Take(6)) dayBox.Children.Add(Views.ExpenseRow(store, e, false, null));
            }
        }
    }

    // ===================== Harajatlar =====================

    internal class MoneyPage : IPage
    {
        private readonly Store store;
        private readonly StackPanel root = new StackPanel();
        private readonly StackPanel top = new StackPanel();
        private readonly WrapPanel stats = new WrapPanel();
        private readonly StackPanel cats = new StackPanel();
        private readonly StackPanel list = new StackPanel();
        private readonly ExpenseForm form;
        public UIElement Root => root;

        public MoneyPage(Store store)
        {
            this.store = store;
            form = new ExpenseForm(store, false);
            root.Children.Add(top);
            root.Children.Add(stats);
            var addBox = new StackPanel();
            addBox.Children.Add(Ui.T("Yangi yozuv", 16, semi: true));
            form.Root.Margin = new Thickness(0, 10, 0, 0);
            addBox.Children.Add(form.Root);
            root.Children.Add(Ui.CardBox(addBox));
            var right = new StackPanel();
            right.Children.Add(Ui.T("Kategoriyalar bo'yicha", 16, semi: true));
            right.Children.Add(cats);
            root.Children.Add(PageUi.Columns(Ui.CardBox(list), Ui.CardBox(right), 1.4, 1));
        }

        public void Refresh()
        {
            top.Children.Clear();
            top.Children.Add(PageUi.Header("Harajatlar", "SMS, bank ilovasi, telefonda va shu yerda kiritilganlar", PageUi.MonthNav(store)));
            stats.Children.Clear();
            long spent = store.SpentMonth();
            long income = store.Expenses.Where(e => e.Income).Sum(e => e.Amount);
            bool cur = store.Month.Year == DateTime.Today.Year && store.Month.Month == DateTime.Today.Month;
            if (cur) stats.Children.Add(Ui.Stat("Bugun", Store.Som(store.SpentOn(DateTime.Today))));
            stats.Children.Add(Ui.Stat(Store.MonthsUz[store.Month.Month - 1] + " — chiqim", Store.Som(spent)));
            if (income > 0) stats.Children.Add(Ui.Stat("Kirim", Store.Som(income), Ui.Green));
            form.Refresh();

            cats.Children.Clear();
            var byCat = store.Expenses.Where(e => !e.Income).GroupBy(e => e.Category ?? "Kategoriyasiz")
                .Select(g => (Name: g.Key, Sum: g.Sum(e => e.Amount))).OrderByDescending(x => x.Sum).ToList();
            long max = byCat.Count > 0 ? byCat.Max(x => x.Sum) : 1;
            if (byCat.Count == 0) cats.Children.Add(Ui.T("Bu oyda harajat yo'q", 13, Ui.Muted));
            foreach (var (name, sum) in byCat)
            {
                var g = new Grid { Margin = new Thickness(0, 8, 0, 0) };
                g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
                g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
                g.Children.Add(Ui.T(store.EmojiOf(name == "Kategoriyasiz" ? null : name) + "  " + name, 13));
                var v = Ui.T(Store.Grouped(sum), 13, semi: true);
                Grid.SetColumn(v, 1);
                g.Children.Add(v);
                cats.Children.Add(g);
                var bar = new Border { Height = 5, CornerRadius = new CornerRadius(3), Background = Ui.Line, Margin = new Thickness(0, 4, 0, 0) };
                var fill = new Border { Height = 5, CornerRadius = new CornerRadius(3), Background = Ui.Accent, HorizontalAlignment = HorizontalAlignment.Left };
                bar.Child = fill;
                double frac = Math.Max(0.02, (double)sum / max);
                bar.SizeChanged += (s, e) => fill.Width = bar.ActualWidth * frac;
                cats.Children.Add(bar);
            }

            list.Children.Clear();
            var days = store.Expenses.GroupBy(e => e.When.Date).OrderByDescending(g => g.Key).ToList();
            if (days.Count == 0) list.Children.Add(Ui.T(store.Loading ? "Yuklanmoqda…" : "Yozuv yo'q", 13, Ui.Muted));
            foreach (var g in days)
            {
                var sec = Ui.Section(Store.DayTitle(g.Key) + " · " + Store.Som(g.Where(e => !e.Income).Sum(e => e.Amount)));
                list.Children.Add(sec);
                foreach (var e in g.OrderByDescending(e => e.When))
                {
                    var ee = e;
                    list.Children.Add(Views.ExpenseRow(store, e, false, () =>
                    {
                        if (MessageBox.Show("O'chirilsinmi? " + Store.Som(ee.Amount), "Kotib", MessageBoxButton.YesNo) == MessageBoxResult.Yes) _ = store.DeleteExpense(ee);
                    }));
                }
            }
        }
    }

    // ===================== Qarzlar =====================

    internal class DebtsPage : IPage
    {
        private static readonly string[] Kinds = { "Qarz berdim", "Qarz oldim", "Qaytarib berdi", "Qaytarib berdim" };
        private readonly Store store;
        private readonly StackPanel root = new StackPanel();
        private readonly WrapPanel stats = new WrapPanel();
        private readonly StackPanel people = new StackPanel();
        private readonly WrapPanel kindChips = new WrapPanel();
        private readonly WrapPanel nameChips = new WrapPanel { Margin = new Thickness(0, 6, 0, 0) };
        private readonly TextBox name;
        private readonly TextBox amount;
        private readonly TextBox note;
        private string kind = "Qarz berdim";
        private string expanded;
        public UIElement Root => root;

        public DebtsPage(Store store)
        {
            this.store = store;
            root.Children.Add(PageUi.Header("Qarzlar", "Kimga berdim, kimdan oldim — ism bo'yicha hisob"));
            root.Children.Add(stats);
            var add = new StackPanel();
            add.Children.Add(Ui.T("Yangi yozuv", 16, semi: true));
            kindChips.Margin = new Thickness(0, 10, 0, 0);
            add.Children.Add(kindChips);
            var g = new Grid();
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(0.8, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            name = Ui.Input("Ism");
            name.TextChanged += (s, e) => RenderNames();
            amount = Ui.Input("Summa", 15);
            amount.PreviewTextInput += (s, e) => e.Handled = !e.Text.All(char.IsDigit);
            amount.KeyDown += (s, e) => { if (e.Key == Key.Enter) Save(); };
            note = Ui.Input("Izoh (ixtiyoriy)");
            amount.Margin = new Thickness(8, 0, 0, 0);
            note.Margin = new Thickness(8, 0, 0, 0);
            Grid.SetColumn(amount, 1);
            Grid.SetColumn(note, 2);
            var save = Ui.Btn("Saqlash", Save, primary: true);
            save.Margin = new Thickness(8, 0, 0, 0);
            Grid.SetColumn(save, 3);
            g.Children.Add(name);
            g.Children.Add(amount);
            g.Children.Add(note);
            g.Children.Add(save);
            add.Children.Add(g);
            add.Children.Add(nameChips);
            root.Children.Add(Ui.CardBox(add));
            root.Children.Add(Ui.CardBox(people));
            RenderKinds();
        }

        private void RenderKinds()
        {
            kindChips.Children.Clear();
            foreach (var k in Kinds)
            {
                var kk = k;
                kindChips.Children.Add(Ui.Chip(k, kind == k, () => { kind = kk; RenderKinds(); }));
            }
        }

        private void RenderNames()
        {
            nameChips.Children.Clear();
            string q = name.Text.Trim();
            foreach (var n in store.Debts.Select(d => d.Person).Distinct(StringComparer.OrdinalIgnoreCase)
                .Where(n => q.Length == 0 || (n.IndexOf(q, StringComparison.OrdinalIgnoreCase) >= 0 && !n.Equals(q, StringComparison.OrdinalIgnoreCase))).Take(8))
            {
                var nn = n;
                nameChips.Children.Add(Ui.Chip("👤 " + n, false, () => { name.Text = nn; amount.Focus(); }, 11.5));
            }
        }

        private void Save()
        {
            string person = name.Text.Trim();
            if (person.Length == 0) { name.Focus(); return; }
            if (!long.TryParse(new string(amount.Text.Where(char.IsDigit).ToArray()), out long v) || v <= 0) { amount.Focus(); return; }
            var d = new DebtItem { Person = person, Amount = v, Kind = kind, When = DateTime.Now, Note = note.Text.Trim() };
            name.Text = "";
            amount.Text = "";
            note.Text = "";
            _ = store.AddDebt(d);
        }

        public void Refresh()
        {
            var byPerson = store.Debts.GroupBy(d => d.Person.Trim(), StringComparer.OrdinalIgnoreCase)
                .Select(g => (Name: g.First().Person.Trim(), Balance: g.Sum(d => d.Signed), Items: g.OrderByDescending(d => d.When).ToList()))
                .OrderByDescending(p => Math.Abs(p.Balance)).ToList();
            stats.Children.Clear();
            stats.Children.Add(Ui.Stat("Sizga qarzdorlar", Store.Som(byPerson.Where(p => p.Balance > 0).Sum(p => p.Balance)), Ui.Green));
            stats.Children.Add(Ui.Stat("Siz qarzdorsiz", Store.Som(-byPerson.Where(p => p.Balance < 0).Sum(p => p.Balance)), Ui.Red));
            RenderNames();

            people.Children.Clear();
            if (byPerson.Count == 0) people.Children.Add(Ui.T(store.Loading ? "Yuklanmoqda…" : "Qarz yozuvlari yo'q", 13, Ui.Muted));
            foreach (var (pname, bal, items) in byPerson)
            {
                string status = bal > 0 ? "Sizga qarzdor" : bal < 0 ? "Siz qarzdorsiz" : "Hisob-kitob qilingan";
                var nn = pname;
                people.Children.Add(Ui.Row(new TextBlock { Text = bal == 0 ? "✅" : "👤", FontSize = 18, Width = 34 }, pname, status + " · " + items.Count + " ta yozuv",
                    trailing: bal == 0 ? "0" : Store.Grouped(Math.Abs(bal)), trailingColor: bal > 0 ? Ui.Green : bal < 0 ? Ui.Red : Ui.Muted,
                    onClick: () => { expanded = expanded == nn ? null : nn; Refresh(); }));
                if (expanded == pname)
                {
                    var box = new StackPanel { Margin = new Thickness(40, 0, 0, 8) };
                    foreach (var d in items)
                    {
                        var dd = d;
                        box.Children.Add(Ui.Row(null, d.Kind + " · " + Store.Som(d.Amount), Store.DayTitle(d.When) + (d.Note.Length > 0 ? " · " + d.Note : ""),
                            extra: Ui.XBtn(() => { if (MessageBox.Show("O'chirilsinmi?", "Kotib", MessageBoxButton.YesNo) == MessageBoxResult.Yes) _ = store.DeleteDebt(dd); })));
                    }
                    var more = Ui.Btn("+ Shu odam bilan yangi yozuv", () => { name.Text = nn; amount.Focus(); }, size: 12, pad: new Thickness(10, 5, 10, 5));
                    more.HorizontalAlignment = HorizontalAlignment.Left;
                    box.Children.Add(more);
                    people.Children.Add(box);
                }
            }
        }
    }

    // ===================== Qo'shimcha ish =====================

    internal class WorkPage : IPage
    {
        private readonly Store store;
        private readonly StackPanel root = new StackPanel();
        private readonly StackPanel top = new StackPanel();
        private readonly WrapPanel stats = new WrapPanel();
        private readonly StackPanel list = new StackPanel();
        private readonly TextBlock report = new TextBlock { FontFamily = new FontFamily("Consolas"), FontSize = 13, Foreground = Ui.Text, TextWrapping = TextWrapping.Wrap };
        private readonly TextBox date;
        private readonly TextBox start;
        private readonly TextBox end;
        private readonly TextBox note;
        private readonly WrapPanel fullChip = new WrapPanel();
        private readonly TextBlock preview = Ui.T("", 12, Ui.Muted);
        private bool full;
        public UIElement Root => root;

        public static string Describe(Store store, WorkItem w)
        {
            var parts = new List<string>();
            if (w.FullDay) parts.Add("Полный день (" + Store.Short(store.WorkStart) + "–" + Store.Short(store.WorkEnd) + ")");
            if (w.Start != null && w.End != null) parts.Add(Store.Short(w.Start) + " до " + Store.Short(w.End));
            parts.Add(w.Hours.ToString("0.#", Store.Inv) + " soat");
            return string.Join(" · ", parts);
        }

        public WorkPage(Store store)
        {
            this.store = store;
            root.Children.Add(top);
            root.Children.Add(stats);

            var add = new StackPanel();
            add.Children.Add(Ui.T("Qo'shimcha ish yozish", 16, semi: true));
            var row = new WrapPanel { Margin = new Thickness(0, 10, 0, 0) };
            date = Ui.Input("Sana: bugun (yoki 08.12)", 13, 170);
            start = Ui.Input("Boshlanish 1800", 13, 150);
            end = Ui.Input("Tugash 2100", 13, 140);
            note = Ui.Input("Izoh (faqat o'zingiz uchun)", 13, 230);
            foreach (var tb in new[] { start, end }) tb.PreviewTextInput += (s, e) => e.Handled = !e.Text.All(c => char.IsDigit(c) || c == ':');
            foreach (var tb in new[] { date, start, end, note })
            {
                tb.Margin = new Thickness(0, 0, 8, 8);
                tb.TextChanged += (s, e) => UpdatePreview();
                tb.KeyDown += (s, e) => { if (e.Key == Key.Enter) Save(); };
                row.Children.Add(tb);
            }
            row.Children.Add(fullChip);
            var save = Ui.Btn("Saqlash", Save, primary: true);
            save.Margin = new Thickness(0, 0, 0, 8);
            row.Children.Add(save);
            add.Children.Add(row);
            add.Children.Add(preview);
            root.Children.Add(Ui.CardBox(add));

            var rep = new StackPanel();
            var rh = new Grid();
            rh.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            rh.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            rh.Children.Add(Ui.T("Buxgalterga", 16, semi: true));
            var copy = Ui.Btn("📋 Nusxa olish", () =>
            {
                try { Clipboard.SetText(store.WorkReportText()); copied = true; Refresh(); } catch { }
            }, primary: true, size: 12, pad: new Thickness(12, 6, 12, 6));
            Grid.SetColumn(copy, 1);
            rh.Children.Add(copy);
            rep.Children.Add(rh);
            rep.Children.Add(Ui.Wrap("Faqat sizning odatiy shaklingiz — summalarsiz.", 12, Ui.Muted));
            var repBox = new Border { Background = Ui.Panel, CornerRadius = new CornerRadius(10), Padding = new Thickness(14), Margin = new Thickness(0, 10, 0, 0), Child = report };
            rep.Children.Add(repBox);
            root.Children.Add(PageUi.Columns(Ui.CardBox(list), Ui.CardBox(rep), 1, 1));
            RenderFull();
        }

        private bool copied;

        private void RenderFull()
        {
            fullChip.Children.Clear();
            fullChip.Children.Add(Ui.Chip(full ? "✓ Полный день" : "Полный день", full, () => { full = !full; RenderFull(); UpdatePreview(); }, 13));
        }

        private (double Hours, string S, string E, bool Ok) Calc()
        {
            string s = Ui.ParseHm(start.Text);
            string e = Ui.ParseHm(end.Text);
            bool typed = start.Text.Trim().Length > 0 || end.Text.Trim().Length > 0;
            bool hourlyOk = s != null && e != null;
            double h = (full ? Store.HoursBetween(store.WorkStart, store.WorkEnd) : 0) + (hourlyOk ? Store.HoursBetween(s, e) : 0);
            return (h, hourlyOk ? s : null, hourlyOk ? e : null, h > 0 && (!typed || hourlyOk));
        }

        private void UpdatePreview()
        {
            var (h, s, e, ok) = Calc();
            var d = Ui.ParseDate(date.Text) ?? DateTime.Today;
            string txt = Store.DayTitle(d) + " · ";
            if (!ok) txt += start.Text.Length + end.Text.Length > 0 ? "vaqtni tekshiring (masalan 1800 va 2100)" : "boshlanish/tugashni tering yoki \"Полный день\"";
            else
            {
                txt += h.ToString("0.#", Store.Inv) + " soat";
                if (s != null && string.CompareOrdinal(e, s) < 0) txt += " · tugashi ertasi kuni";
                long amount = store.Rate > 0 ? (long)(h * store.Rate * store.Multiplier) : 0;
                if (amount > 0) txt += " · sizga " + Store.Som(amount) + " (" + store.Multiplier.ToString("0.#", Store.Inv) + "×)";
            }
            preview.Text = txt;
        }

        private void Save()
        {
            var (h, s, e, ok) = Calc();
            if (!ok) { start.Focus(); return; }
            var d = Ui.ParseDate(date.Text) ?? DateTime.Today;
            var w = new WorkItem
            {
                Date = d.Date,
                FullDay = full,
                Start = s,
                End = e,
                Hours = h,
                Amount = store.Rate > 0 ? (long)(h * store.Rate * store.Multiplier) : 0,
                Note = note.Text.Trim(),
            };
            start.Text = ""; end.Text = ""; note.Text = ""; date.Text = "";
            full = false;
            RenderFull();
            if (d.Year != store.Month.Year || d.Month != store.Month.Month) _ = store.SetMonth(d);
            _ = store.SaveWork(w);
        }

        public void Refresh()
        {
            top.Children.Clear();
            top.Children.Add(PageUi.Header("Qo'shimcha ish", "Summalar faqat siz uchun — buxgalterga yuborilmaydi", PageUi.MonthNav(store)));
            stats.Children.Clear();
            int days = store.Work.Count;
            double hours = store.Work.Sum(w => w.Hours);
            long amount = store.Work.Sum(w => w.Amount > 0 ? w.Amount : (store.Rate > 0 ? (long)(w.Hours * store.Rate * store.Multiplier) : 0));
            stats.Children.Add(Ui.Stat("Kunlar", days.ToString(Store.Inv)));
            stats.Children.Add(Ui.Stat("Soat", hours.ToString("0.#", Store.Inv)));
            if (amount > 0) stats.Children.Add(Ui.Stat("Sizga (" + store.Multiplier.ToString("0.#", Store.Inv) + "×)", Store.Som(amount), Ui.Green));
            UpdatePreview();

            list.Children.Clear();
            list.Children.Add(Ui.T(Store.MonthsUz[store.Month.Month - 1] + " — yozuvlar", 16, semi: true));
            if (store.Work.Count == 0) list.Children.Add(Ui.T(store.Loading ? "Yuklanmoqda…" : "Bu oyda qo'shimcha ish yo'q", 13, Ui.Muted));
            foreach (var w in store.Work)
            {
                var ww = w;
                list.Children.Add(Ui.Row(new TextBlock { Text = "⏱", FontSize = 16, Width = 30 }, w.Date.ToString("dd.MM.yyyy", Store.Inv) + " · " + Store.DayTitle(w.Date),
                    Describe(store, w) + (w.Note.Length > 0 ? " · " + w.Note : ""), Ui.Green,
                    extra: Ui.XBtn(() => { if (MessageBox.Show("O'chirilsinmi?", "Kotib", MessageBoxButton.YesNo) == MessageBoxResult.Yes) _ = store.DeleteWork(ww); })));
            }
            string text = store.WorkReportText();
            report.Text = text.Length == 0 ? "Bu oyda yozuv yo'q" : text;
            if (copied)
            {
                report.Text += "\n\n✓ Nusxalandi — Telegram yoki pochtaga qo'ying";
                copied = false;
            }
        }
    }

    // ===================== Ish yo'li (taksi) =====================

    internal class TripsPage : IPage
    {
        private static readonly Dictionary<string, System.Windows.Media.Imaging.BitmapImage> Thumbs = new Dictionary<string, System.Windows.Media.Imaging.BitmapImage>();
        private readonly Store store;
        private readonly StackPanel root = new StackPanel();
        private readonly StackPanel top = new StackPanel();
        private readonly WrapPanel stats = new WrapPanel();
        private readonly WrapPanel actions = new WrapPanel { Margin = new Thickness(0, 0, 0, 12) };
        private readonly StackPanel list = new StackPanel();
        private bool onlyPending;
        private string saving;
        public UIElement Root => root;

        public TripsPage(Store store)
        {
            this.store = store;
            root.Children.Add(top);
            root.Children.Add(stats);
            root.Children.Add(actions);
            root.Children.Add(list);
        }

        private static System.Windows.Media.Imaging.BitmapImage Thumb(string key, string url)
        {
            if (Thumbs.TryGetValue(key, out var b)) return b;
            try
            {
                b = new System.Windows.Media.Imaging.BitmapImage();
                b.BeginInit();
                b.UriSource = new Uri(url);
                b.DecodePixelWidth = 200;
                b.CacheOption = System.Windows.Media.Imaging.BitmapCacheOption.OnLoad;
                b.EndInit();
                Thumbs[key] = b;
                return b;
            }
            catch
            {
                return null;
            }
        }

        public void Refresh()
        {
            top.Children.Clear();
            top.Children.Add(PageUi.Header("Ish yo'li (taksi)", "Telefonda qo'shilgan yo'llar va skrinshotlar — kompensatsiya uchun", PageUi.MonthNav(store)));

            var trips = store.Trips;
            long total = trips.Sum(t => t.Amount);
            var pending = trips.Where(t => !t.Compensated).ToList();
            stats.Children.Clear();
            stats.Children.Add(Ui.Stat("Jami · " + trips.Count + " ta", Store.Som(total)));
            stats.Children.Add(Ui.Stat("Kompensatsiya kutilmoqda · " + pending.Count, Store.Som(pending.Sum(t => t.Amount)), Ui.Orange));
            stats.Children.Add(Ui.Stat("Olingan", Store.Som(trips.Where(t => t.Compensated).Sum(t => t.Amount)), Ui.Green));

            actions.Children.Clear();
            actions.Children.Add(Ui.Chip("Hammasi", !onlyPending, () => { onlyPending = false; Refresh(); }));
            actions.Children.Add(Ui.Chip("Kutilayotganlar", onlyPending, () => { onlyPending = true; Refresh(); }));
            var save = Ui.Btn(saving ?? "📁 Skrinshotlarni papkaga saqlash", async () =>
            {
                saving = "Yuklanmoqda…";
                Refresh();
                var dir = await store.SaveTripImages(onlyPending ? pending : trips);
                saving = null;
                Refresh();
                if (dir != null) Views.OpenUrl(dir);
            }, size: 12, pad: new Thickness(12, 5, 12, 5));
            save.Margin = new Thickness(8, 0, 0, 6);
            actions.Children.Add(save);

            list.Children.Clear();
            var shown = onlyPending ? pending : trips;
            if (shown.Count == 0) list.Children.Add(Ui.T(store.Loading ? "Yuklanmoqda…" : "Bu oyda yozuv yo'q. Yo'llar telefonda (Pul → Ish yo'li) qo'shiladi.", 13, Ui.Muted));
            foreach (var t in shown)
            {
                var tt = t;
                var g = new Grid();
                g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
                g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
                var info = new StackPanel();
                info.Children.Add(Ui.T("🚕  " + Store.DayTitle(t.When) + " · " + t.When.ToString("HH:mm", Store.Inv), 14, semi: true));
                var meta = string.Join(" · ", new[] { t.Route, t.Note }.Where(x => !string.IsNullOrWhiteSpace(x)));
                if (meta.Length > 0) info.Children.Add(Ui.T(meta, 12, Ui.Muted));
                g.Children.Add(info);
                var right = new StackPanel { HorizontalAlignment = HorizontalAlignment.Right };
                var amt = Ui.T(Store.Som(t.Amount), 15, semi: true);
                amt.HorizontalAlignment = HorizontalAlignment.Right;
                right.Children.Add(amt);
                var status = Ui.Btn(t.Compensated ? "✓ Olindi" : "Kutilmoqda", () => _ = store.ToggleCompensated(tt),
                    size: 11.5, pad: new Thickness(10, 3, 10, 3), bg: t.Compensated ? Ui.GreenSoft : Ui.Hex("#3A2E12"), fg: t.Compensated ? Ui.Green : Ui.Orange);
                status.Margin = new Thickness(0, 4, 0, 0);
                status.HorizontalAlignment = HorizontalAlignment.Right;
                status.ToolTip = "Bosing — kompensatsiya belgisi (telefonga ham o'tadi)";
                right.Children.Add(status);
                Grid.SetColumn(right, 1);
                g.Children.Add(right);

                var body = new StackPanel();
                body.Children.Add(g);
                if (t.Images.Count > 0)
                {
                    var pics = new WrapPanel { Margin = new Thickness(0, 10, 0, 0) };
                    int i = 0;
                    foreach (var (name, url) in t.Images)
                    {
                        var src = Thumb(t.Id + "|" + (i++) + "|" + name, url);
                        var img = new Image { Source = src, Width = 96, Height = 170, Stretch = Stretch.UniformToFill };
                        var frame = new Border
                        {
                            Width = 96,
                            Height = 170,
                            CornerRadius = new CornerRadius(8),
                            Margin = new Thickness(0, 0, 8, 0),
                            Background = Ui.Panel,
                            ClipToBounds = true,
                            Cursor = Cursors.Hand,
                            ToolTip = "Kattaroq ochish",
                            Child = img,
                        };
                        var u = url;
                        frame.MouseLeftButtonUp += (s, e) => Views.OpenUrl(u);
                        pics.Children.Add(frame);
                    }
                    body.Children.Add(pics);
                }
                else
                {
                    body.Children.Add(Ui.T("Skrinshot yo'q", 11.5, Ui.Muted));
                }
                list.Children.Add(Ui.CardBox(body, new Thickness(16, 12, 16, 12)));
            }
        }
    }
}
