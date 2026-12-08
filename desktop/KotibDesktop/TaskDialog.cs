using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;

namespace KotibDesktop
{
    /// <summary>Vazifani tahrirlash oynasi: nomi, sana, vaqt, muhimlik, teg; o'chirish</summary>
    public class TaskDialog : Window
    {
        private readonly Store store;
        private readonly TaskItem task;
        private readonly TextBox title;
        private readonly TextBox date;
        private readonly TextBox time;
        private readonly TextBox tag;
        private readonly WrapPanel prioChips = new WrapPanel();
        private readonly WrapPanel dateChips = new WrapPanel();
        private readonly TextBlock err = Ui.T("", 12, Ui.Red);
        private int prio;

        public TaskDialog(Store store, TaskItem t)
        {
            this.store = store;
            task = t;
            prio = t.Priority;
            Title = "Vazifa";
            Width = 460;
            SizeToContent = SizeToContent.Height;
            ResizeMode = ResizeMode.NoResize;
            WindowStartupLocation = WindowStartupLocation.CenterOwner;
            Background = Ui.Panel;
            FontFamily = Ui.Font;
            Foreground = Ui.Text;

            var sp = new StackPanel { Margin = new Thickness(20) };
            sp.Children.Add(Ui.T("Vazifa", 18, bold: true));
            title = Ui.Input("Nima qilish kerak?", 14);
            title.Text = t.Title;
            title.Margin = new Thickness(0, 12, 0, 0);
            sp.Children.Add(title);

            sp.Children.Add(Ui.Section("Muddat"));
            sp.Children.Add(dateChips);
            date = Ui.Input("Sana (09.12.2026)", 13, 170);
            date.Text = t.Date?.ToString("dd.MM.yyyy", Store.Inv) ?? "";
            time = Ui.Input("Vaqt 15:00", 13, 120);
            time.Text = t.Time ?? "";
            date.TextChanged += (s, e) => RenderDates();
            sp.Children.Add(Ui.H(8, date, time));

            sp.Children.Add(Ui.Section("Muhimlik"));
            sp.Children.Add(prioChips);
            sp.Children.Add(Ui.Section("Teg"));
            tag = Ui.Input("Ish, Shaxsiy, Oila…", 13, 200);
            tag.Text = t.Tag;
            sp.Children.Add(tag);
            err.Margin = new Thickness(0, 8, 0, 0);
            sp.Children.Add(err);

            var buttons = new Grid { Margin = new Thickness(0, 16, 0, 0) };
            buttons.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            buttons.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            buttons.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var del = Ui.Btn("O'chirish", () =>
            {
                if (MessageBox.Show(this, "Vazifa o'chirilsinmi?", "Kotib", MessageBoxButton.YesNo) == MessageBoxResult.Yes)
                {
                    _ = store.DeleteTask(task);
                    Close();
                }
            }, bg: Ui.RedSoft, fg: Ui.Red);
            buttons.Children.Add(del);
            var right = Ui.H(8,
                Ui.Btn(t.Done ? "Qayta ochish" : "✓ Bajarildi", () => { _ = store.ToggleTask(task); Close(); }),
                Ui.Btn("Saqlash", Save, primary: true));
            Grid.SetColumn(right, 2);
            buttons.Children.Add(right);
            sp.Children.Add(buttons);

            var open = Ui.Btn("Notion'da ochish ↗", () => Views.OpenUrl(task.Url), size: 11.5, pad: new Thickness(8, 4, 8, 4));
            open.HorizontalAlignment = HorizontalAlignment.Left;
            open.Margin = new Thickness(0, 10, 0, 0);
            if (!string.IsNullOrEmpty(task.Url)) sp.Children.Add(open);

            Content = sp;
            KeyDown += (s, e) => { if (e.Key == Key.Escape) Close(); if (e.Key == Key.Enter && Keyboard.Modifiers == ModifierKeys.Control) Save(); };
            RenderDates();
            RenderPrio();
            Loaded += (s, e) => { title.Focus(); title.CaretIndex = title.Text.Length; };
        }

        private void RenderDates()
        {
            dateChips.Children.Clear();
            var d = Ui.ParseDate(date.Text);
            void Set(DateTime? x) { date.Text = x?.ToString("dd.MM.yyyy", Store.Inv) ?? ""; }
            dateChips.Children.Add(Ui.Chip("Bugun", d == DateTime.Today, () => Set(DateTime.Today)));
            dateChips.Children.Add(Ui.Chip("Ertaga", d == DateTime.Today.AddDays(1), () => Set(DateTime.Today.AddDays(1))));
            dateChips.Children.Add(Ui.Chip("Sanasiz", d == null && date.Text.Trim().Length == 0, () => { Set(null); time.Text = ""; }));
        }

        private void RenderPrio()
        {
            prioChips.Children.Clear();
            string[] names = { "Oddiy", "🟠 O'rta", "🔴 Muhim" };
            for (int i = 0; i < 3; i++)
            {
                int k = i;
                prioChips.Children.Add(Ui.Chip(names[i], prio == i, () => { prio = k; RenderPrio(); }));
            }
        }

        private void Save()
        {
            string t = title.Text.Trim();
            if (t.Length == 0) { title.Focus(); return; }
            DateTime? d = null;
            if (date.Text.Trim().Length > 0)
            {
                d = Ui.ParseDate(date.Text);
                if (d == null) { err.Text = "Sana noto'g'ri (masalan 09.12.2026)"; return; }
            }
            string tm = null;
            if (time.Text.Trim().Length > 0)
            {
                tm = Ui.ParseHm(time.Text);
                if (tm == null) { err.Text = "Vaqt noto'g'ri (masalan 15:00)"; return; }
                if (d == null) d = DateTime.Today;
            }
            var p = new ParsedTask { Title = t, Date = d, Time = tm, Priority = prio, Project = tag.Text.Trim(), Repeat = task.Repeat ?? "" };
            _ = store.UpdateTask(task, p);
            Close();
        }
    }
}
