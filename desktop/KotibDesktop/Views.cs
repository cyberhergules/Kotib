using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;

namespace KotibDesktop
{
    /// <summary>Oyna va panelda ishlatiladigan bo'laklar: ro'yxatlar, kiritish formalari, kalendar</summary>
    public static class Views
    {
        // ===================== Ro'yxatlar =====================

        public static string TaskMeta(TaskItem t, bool showDate = true)
        {
            var parts = new List<string>();
            if (showDate && t.Date != null)
            {
                var d = t.Date.Value.Date;
                var today = DateTime.Today;
                string day = d == today ? "bugun" : d == today.AddDays(1) ? "ertaga" : d == today.AddDays(-1) ? "kecha"
                    : (d > today && d < today.AddDays(7)) ? Store.WeekdaysUz[(int)d.DayOfWeek].ToLowerInvariant() : d.Day + "-" + Store.MonthsUz[d.Month - 1].ToLowerInvariant();
                parts.Add(day);
            }
            if (!string.IsNullOrEmpty(t.Time)) parts.Add(t.Time);
            if (!string.IsNullOrEmpty(t.Tag)) parts.Add("#" + t.Tag);
            if (t.Repeat == "WEEKLY") parts.Add("↻ har hafta");
            if (t.Repeat == "MONTHLY") parts.Add("↻ har oy");
            return string.Join(" · ", parts);
        }

        public static Brush PrioBrush(int p) => p == 2 ? Ui.Red : p == 1 ? Ui.Orange : Ui.Muted;

        public static UIElement TaskRow(Store store, TaskItem t, Action onEdit, bool showDate = true)
        {
            bool late = !t.Done && t.Date != null && t.Date.Value.Date < DateTime.Today;
            var mark = Ui.CheckMark(t.Done, false, PrioBrush(t.Priority), () => _ = store.ToggleTask(t));
            return Ui.Row(mark, t.Title, TaskMeta(t, showDate), late ? Ui.Red : Ui.Muted, onClick: onEdit, strike: t.Done);
        }

        public static UIElement HabitRow(Store store, HabitItem h, DateTime day, bool withStats, Action onDelete = null)
        {
            bool done = store.IsChecked(h, day);
            bool future = day.Date > DateTime.Today;
            bool missed = !done && day.Date < DateTime.Today;
            var mark = Ui.CheckMark(done, true, Ui.Muted, () => _ = store.ToggleHabit(h, day), enabled: !future, missed: missed);
            var parts = new List<string> { "↻ " + (h.Repeat == "WORKDAYS" ? "ish kunlari" : "har kuni") };
            if (!string.IsNullOrEmpty(h.Time)) parts.Add(h.Time);
            if (withStats)
            {
                int s = store.Streak(h);
                if (s >= 2) parts.Add("🔥 " + s + " kun");
                var (md, mdue) = store.HabitMonth(h);
                parts.Add("bu oy " + md + "/" + mdue);
            }
            if (missed) parts.Add("qilinmagan");
            return Ui.Row(mark, h.Title, string.Join(" · ", parts), missed ? Ui.Red : Ui.Muted,
                onClick: future ? null : () => _ = store.ToggleHabit(h, day), strike: false,
                extra: onDelete != null ? Ui.XBtn(onDelete, "Har kungi vazifani o'chirish") : null);
        }

        public static UIElement ExpenseRow(Store store, ExpenseItem e, bool showDate, Action onDelete)
        {
            var emoji = new TextBlock { Text = e.Income ? "➕" : store.EmojiOf(e.Category), FontSize = 18, Width = 34, VerticalAlignment = VerticalAlignment.Center };
            string title = !string.IsNullOrWhiteSpace(e.Merchant) ? e.Merchant : e.Income ? "Kirim" : e.Category ?? "Kategoriyasiz";
            var meta = new List<string>();
            if (showDate) meta.Add(Store.DayTitle(e.When));
            meta.Add(e.When.ToString("HH:mm", Store.Inv));
            if (!string.IsNullOrWhiteSpace(e.Merchant) && e.Category != null) meta.Add(e.Category);
            meta.Add(store.CardLabel(e.Card));
            if (!string.IsNullOrWhiteSpace(e.Note)) meta.Add(e.Note);
            return Ui.Row(emoji, title, string.Join(" · ", meta), trailing: (e.Income ? "+" : "−") + Store.Grouped(e.Amount),
                trailingColor: e.Income ? Ui.Green : Ui.Text, extra: onDelete != null ? Ui.XBtn(onDelete) : null);
        }

        // ===================== Oy kalendari =====================

        public static UIElement MonthGrid(Store store, DateTime month, DateTime selected, Action<DateTime> onSelect, double cell = 40)
        {
            var root = new StackPanel();
            var head = new UniformGrid { Columns = 7 };
            string[] wd = { "Du", "Se", "Ch", "Pa", "Ju", "Sh", "Ya" };
            for (int i = 0; i < 7; i++)
                head.Children.Add(new TextBlock { Text = wd[i], FontSize = 11, Foreground = i >= 5 ? Ui.Red : Ui.Muted, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 0, 0, 4) });
            root.Children.Add(head);

            var grid = new UniformGrid { Columns = 7 };
            var first = new DateTime(month.Year, month.Month, 1);
            int offset = ((int)first.DayOfWeek + 6) % 7;
            int days = DateTime.DaysInMonth(month.Year, month.Month);
            int cells = ((offset + days + 6) / 7) * 7;
            var taskDays = new HashSet<DateTime>(store.Tasks.Where(t => !t.Done && t.Date != null).Select(t => t.Date.Value.Date));
            var workDays = new HashSet<DateTime>(store.Work.Select(w => w.Date.Date));
            for (int i = 0; i < cells; i++)
            {
                int d = i - offset + 1;
                var cellGrid = new Grid { Height = cell };
                if (d >= 1 && d <= days)
                {
                    var date = new DateTime(month.Year, month.Month, d);
                    bool off = store.IsOff(date);
                    bool isSel = date == selected.Date;
                    bool isToday = date == DateTime.Today;
                    var circle = new Border
                    {
                        Width = cell - 10,
                        Height = cell - 10,
                        CornerRadius = new CornerRadius((cell - 10) / 2),
                        Background = isSel ? Ui.Text : Brushes.Transparent,
                        BorderBrush = isToday && !isSel ? Ui.Accent : null,
                        BorderThickness = new Thickness(isToday && !isSel ? 1.5 : 0),
                        HorizontalAlignment = HorizontalAlignment.Center,
                        VerticalAlignment = VerticalAlignment.Top,
                        Margin = new Thickness(0, 1, 0, 0),
                        Child = new TextBlock
                        {
                            Text = d.ToString(Store.Inv),
                            FontSize = cell >= 40 ? 13 : 11.5,
                            FontWeight = isSel || off ? FontWeights.SemiBold : FontWeights.Normal,
                            Foreground = isSel ? Ui.Bg : off ? Ui.Red : Ui.Text,
                            HorizontalAlignment = HorizontalAlignment.Center,
                            VerticalAlignment = VerticalAlignment.Center,
                        },
                    };
                    cellGrid.Children.Add(circle);
                    var dots = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 0, 1) };
                    if (taskDays.Contains(date)) dots.Children.Add(new Ellipse { Width = 4, Height = 4, Fill = Ui.Accent, Margin = new Thickness(1) });
                    if (workDays.Contains(date)) dots.Children.Add(new Ellipse { Width = 4, Height = 4, Fill = Ui.Green, Margin = new Thickness(1) });
                    if (date <= DateTime.Today)
                    {
                        var active = store.Habits.Where(h => store.HabitActive(h, date)).ToList();
                        int done = active.Count(h => store.IsChecked(h, date));
                        if (active.Count > 0 && done > 0)
                            dots.Children.Add(new Rectangle { Width = 8, Height = 4, RadiusX = 2, RadiusY = 2, Fill = done == active.Count ? Ui.Green : Ui.Orange, Margin = new Thickness(1) });
                    }
                    cellGrid.Children.Add(dots);
                    cellGrid.Background = Brushes.Transparent;
                    cellGrid.Cursor = Cursors.Hand;
                    cellGrid.MouseLeftButtonUp += (s, e) => onSelect(date);
                }
                grid.Children.Add(cellGrid);
            }
            root.Children.Add(grid);
            return root;
        }

        public static void OpenUrl(string url)
        {
            try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); } catch { }
        }
    }

    // ===================== Formalar (yozayotgan matn qayta chizilganda yo'qolmasligi uchun — alohida obyekt) =====================

    /// <summary>Tez vazifa qo'shish: matn + Bugun/Ertaga/↻ Har kuni/Sanasiz + muhimlik</summary>
    public class TaskForm
    {
        private readonly Store store;
        private readonly bool compact;
        public readonly StackPanel Root = new StackPanel();
        private readonly TextBox box;
        private readonly WrapPanel chips = new WrapPanel { Margin = new Thickness(0, 8, 0, 0) };
        private int day; // 0 bugun, 1 ertaga, 2 har kuni, -1 sanasiz
        private int prio;
        public DateTime? FixedDate;

        public TaskForm(Store store, bool compact)
        {
            this.store = store;
            this.compact = compact;
            box = Ui.Input(compact ? "Vazifa… (ertaga 15:00 !)" : "Nima qilish kerak? — masalan: ertaga 10:00 hisobot ! #ish");
            box.KeyDown += (s, e) => { if (e.Key == Key.Enter) Save(); };
            var g = new Grid();
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.Children.Add(box);
            var add = Ui.Btn("+", Save, primary: true, size: 16, pad: new Thickness(14, 4, 14, 4));
            add.Margin = new Thickness(8, 0, 0, 0);
            Grid.SetColumn(add, 1);
            g.Children.Add(add);
            Root.Children.Add(g);
            Root.Children.Add(chips);
            RenderChips();
        }

        private void RenderChips()
        {
            chips.Children.Clear();
            if (FixedDate == null)
            {
                chips.Children.Add(Ui.Chip("Bugun", day == 0, () => { day = 0; RenderChips(); }));
                chips.Children.Add(Ui.Chip("Ertaga", day == 1, () => { day = 1; RenderChips(); }));
                chips.Children.Add(Ui.Chip("↻ Har kuni", day == 2, () => { day = 2; RenderChips(); }));
                chips.Children.Add(Ui.Chip("Sanasiz", day == -1, () => { day = -1; RenderChips(); }));
            }
            if (!compact || FixedDate != null)
            {
                chips.Children.Add(Ui.Chip("Oddiy", prio == 0, () => { prio = 0; RenderChips(); }));
                chips.Children.Add(Ui.Chip("🟠 O'rta", prio == 1, () => { prio = 1; RenderChips(); }));
                chips.Children.Add(Ui.Chip("🔴 Muhim", prio == 2, () => { prio = 2; RenderChips(); }));
            }
        }

        public void Focus() => box.Focus();

        private void Save()
        {
            string raw = box.Text.Trim();
            if (raw.Length == 0) return;
            var p = QuickParse.Parse(raw);
            if (string.IsNullOrWhiteSpace(p.Title)) return;
            if (FixedDate != null)
            {
                if (p.Date == null) p.Date = FixedDate;
            }
            else if (p.Date == null && string.IsNullOrEmpty(p.Repeat))
            {
                p.Date = day switch { 0 => DateTime.Today, 1 => DateTime.Today.AddDays(1), 2 => DateTime.Today, _ => (DateTime?)null };
                if (day == 2) p.Repeat = "DAILY";
            }
            if (p.Repeat == "DAILY" || p.Repeat == "WORKDAYS") p.Date ??= DateTime.Today;
            p.Priority = Math.Max(p.Priority, prio);
            box.Text = "";
            _ = store.AddTask(p);
        }
    }

    /// <summary>Harajat kiritish: kategoriya → summa → to'lov turi (standart: Naqd)</summary>
    public class ExpenseForm
    {
        private readonly Store store;
        private readonly bool compact;
        public readonly StackPanel Root = new StackPanel();
        private readonly WrapPanel cats = new WrapPanel();
        private readonly WrapPanel pays = new WrapPanel { Margin = new Thickness(0, 6, 0, 0) };
        private readonly TextBox amount;
        private readonly TextBox note;
        private readonly TextBox date;
        private string category;
        private string pay;
        private bool income;
        private static readonly string[] Preferred = { "Oziq-ovqat", "Yo'l haqqi", "Kafe/restoran", "Game club", "Oila uchun" };

        public ExpenseForm(Store store, bool compact)
        {
            this.store = store;
            this.compact = compact;
            amount = Ui.Input("Summa", compact ? 15 : 17);
            amount.FontWeight = FontWeights.SemiBold;
            amount.KeyDown += (s, e) => { if (e.Key == Key.Enter) Save(); };
            amount.PreviewTextInput += (s, e) => e.Handled = !e.Text.All(char.IsDigit);
            note = Ui.Input("Qayerga / izoh (ixtiyoriy)");
            note.KeyDown += (s, e) => { if (e.Key == Key.Enter) Save(); };
            date = Ui.Input("Sana: bugun (yoki 08.12)", 12, 170);

            Root.Children.Add(cats);
            var g = new Grid { Margin = new Thickness(0, 6, 0, 0) };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(compact ? 1 : 0.8, GridUnitType.Star) });
            if (!compact) g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.2, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.Children.Add(amount);
            if (!compact)
            {
                note.Margin = new Thickness(8, 0, 0, 0);
                Grid.SetColumn(note, 1);
                g.Children.Add(note);
            }
            var save = Ui.Btn("Saqlash", Save, primary: true);
            save.Margin = new Thickness(8, 0, 0, 0);
            Grid.SetColumn(save, compact ? 1 : 2);
            g.Children.Add(save);
            Root.Children.Add(g);
            if (!compact)
            {
                var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 6, 0, 0) };
                row.Children.Add(date);
                Root.Children.Add(row);
            }
            Root.Children.Add(pays);
            Refresh();
        }

        public void Refresh()
        {
            pay ??= store.DefaultPay;
            cats.Children.Clear();
            var all = store.Categories();
            IEnumerable<(string Emoji, string Name)> shown = all;
            if (compact)
            {
                var pref = Preferred.Select(n => all.FirstOrDefault(c => c.Name == n)).Where(c => c.Name != null).ToList();
                shown = pref.Concat(all.Where(c => !pref.Any(p => p.Name == c.Name))).Take(8);
            }
            if (!compact) cats.Children.Add(Ui.Chip(income ? "➕ Kirim ✓" : "➕ Kirim", income, () => { income = !income; Refresh(); }));
            if (!income)
                foreach (var c in shown)
                {
                    var name = c.Name;
                    cats.Children.Add(Ui.Chip(c.Emoji + " " + name, category == name, () => { category = category == name ? null : name; Refresh(); amount.Focus(); }));
                }
            pays.Children.Clear();
            pays.Children.Add(Ui.Chip("💵 Naqd", pay == "NAQD", () => { pay = "NAQD"; Refresh(); }, 11.5));
            foreach (var (last4, name) in store.Cards())
            {
                var l = last4;
                pays.Children.Add(Ui.Chip("💳 " + name, pay == l, () => { pay = l; Refresh(); }, 11.5));
            }
            if (store.Cards().Count == 0) pays.Children.Add(Ui.Chip("💳 Karta", pay != "NAQD", () => { pay = "KARTA"; Refresh(); }, 11.5));
        }

        private void Save()
        {
            var digits = new string(amount.Text.Where(char.IsDigit).ToArray());
            if (!long.TryParse(digits, out long v) || v <= 0) { amount.Focus(); return; }
            var when = DateTime.Now;
            var d = Ui.ParseDate(date.Text);
            if (d != null && d.Value.Date != DateTime.Today) when = d.Value.Date.AddHours(12);
            var e = new ExpenseItem
            {
                Amount = v,
                Income = income,
                Category = income ? null : category,
                Merchant = note.Text.Trim(),
                Card = pay == "KARTA" ? null : pay,
                When = when,
                Source = "PC",
            };
            amount.Text = "";
            note.Text = "";
            date.Text = "";
            _ = store.AddExpense(e);
        }

        public void Focus() => amount.Focus();
    }
}
