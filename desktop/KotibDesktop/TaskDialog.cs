using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;

namespace KotibDesktop
{
    /// <summary>
    /// Vazifa oynasi (telefondagidek): nomi, muddat (Bugun / Ertaga / ↻ Har kuni / Sana / Sanasiz),
    /// vaqt, takrorlash, muhimlik, teg. Yangi vazifa ham, mavjudini tahrirlash ham.
    /// </summary>
    public class TaskDialog : Window
    {
        private readonly Store store;
        private readonly TaskItem task; // null — yangi
        private readonly TextBox title;
        private readonly TextBox date;
        private readonly TextBox time;
        private readonly TextBox tag;
        private readonly WrapPanel dayChips = new WrapPanel();
        private readonly WrapPanel subChips = new WrapPanel();
        private readonly WrapPanel prioChips = new WrapPanel();
        private readonly WrapPanel tagChips = new WrapPanel();
        private readonly TextBlock repeatLabel = Ui.Section("Takrorlash");
        private readonly TextBlock err = Ui.T("", 12, Ui.Red);
        private int prio;
        private string repeat = "";
        private bool daily; // ↻ Har kuni (har kungi vazifa)
        private bool workdays;

        public static void New(Store store, Window owner, ParsedTask initial = null, DateTime? fixedDate = null)
        {
            var d = new TaskDialog(store, null, initial, fixedDate);
            if (owner != null && owner.IsVisible) d.Owner = owner; else { d.Topmost = true; d.WindowStartupLocation = WindowStartupLocation.CenterScreen; }
            d.ShowDialog();
        }

        public TaskDialog(Store store, TaskItem t, ParsedTask initial = null, DateTime? fixedDate = null)
        {
            this.store = store;
            task = t;
            Title = t == null ? "Yangi vazifa" : "Vazifa";
            Width = 480;
            SizeToContent = SizeToContent.Height;
            ResizeMode = ResizeMode.NoResize;
            WindowStartupLocation = WindowStartupLocation.CenterOwner;
            Background = Ui.Panel;
            FontFamily = Ui.Font;
            Foreground = Ui.Text;

            var p = initial ?? new ParsedTask();
            if (t != null)
            {
                p = new ParsedTask { Title = t.Title, Date = t.Date, Time = t.Time, Priority = t.Priority, Project = t.Tag, Repeat = t.Repeat };
            }
            else if (p.Date == null && string.IsNullOrEmpty(p.Repeat)) p.Date = fixedDate ?? DateTime.Today;
            prio = p.Priority;
            daily = p.Repeat == "DAILY" || p.Repeat == "WORKDAYS";
            workdays = p.Repeat == "WORKDAYS";
            repeat = daily ? "" : p.Repeat ?? "";

            var sp = new StackPanel { Margin = new Thickness(22, 18, 22, 20) };
            sp.Children.Add(Ui.T(t == null ? "Yangi vazifa" : "Vazifa", 19, bold: true));
            title = Ui.Input("Nima qilish kerak?", 15);
            title.Text = p.Title;
            title.Margin = new Thickness(0, 12, 0, 0);
            sp.Children.Add(title);

            if (t != null && t.Files.Count > 0) AddFiles(sp, t);

            sp.Children.Add(Ui.Section("Muddat"));
            sp.Children.Add(dayChips);
            date = Ui.Input("Sana: 25.12", 13, 150);
            date.Text = p.Date?.ToString("dd.MM.yyyy", Store.Inv) ?? "";
            time = Ui.Input("Eslatma vaqti 15:00", 13, 170);
            time.Text = p.Time ?? "";
            date.TextChanged += (s, e) => { if (date.IsKeyboardFocused) { daily = false; RenderDays(); } };
            var dt = Ui.H(8, date, time);
            dt.Margin = new Thickness(0, 2, 0, 0);
            sp.Children.Add(dt);
            subChips.Margin = new Thickness(0, 8, 0, 0);
            sp.Children.Add(subChips);

            sp.Children.Add(Ui.Section("Muhimlik"));
            sp.Children.Add(prioChips);
            sp.Children.Add(Ui.Section("Teg"));
            sp.Children.Add(tagChips);
            tag = Ui.Input("yoki yangi teg", 13, 200);
            tag.Text = p.Project ?? "";
            tag.TextChanged += (s, e) => RenderTags();
            sp.Children.Add(tag);
            err.Margin = new Thickness(0, 8, 0, 0);
            sp.Children.Add(err);

            var buttons = new Grid { Margin = new Thickness(0, 16, 0, 0) };
            buttons.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            buttons.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            buttons.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            if (t != null)
            {
                var del = Ui.Btn("O'chirish", () =>
                {
                    if (MessageBox.Show(this, "Vazifa o'chirilsinmi?", "Kotib", MessageBoxButton.YesNo) == MessageBoxResult.Yes)
                    {
                        _ = store.DeleteTask(task);
                        Close();
                    }
                }, bg: Ui.RedSoft, fg: Ui.Red);
                buttons.Children.Add(del);
            }
            var right = new StackPanel { Orientation = Orientation.Horizontal };
            if (t != null)
            {
                var done = Ui.Btn(t.Done ? "Qayta ochish" : "✓ Bajarildi", () => { _ = store.ToggleTask(task); Close(); });
                done.Margin = new Thickness(0, 0, 8, 0);
                right.Children.Add(done);
            }
            else
            {
                var cancel = Ui.Btn("Bekor", Close);
                cancel.Margin = new Thickness(0, 0, 8, 0);
                right.Children.Add(cancel);
            }
            right.Children.Add(Ui.Btn(t == null ? "Qo'shish" : "Saqlash", Save, primary: true));
            Grid.SetColumn(right, 2);
            buttons.Children.Add(right);
            sp.Children.Add(buttons);

            if (t != null && !string.IsNullOrEmpty(t.Url))
            {
                var open = Ui.Btn("Notion'da ochish ↗", () => Views.OpenUrl(task.Url), size: 11.5, pad: new Thickness(8, 4, 8, 4));
                open.HorizontalAlignment = HorizontalAlignment.Left;
                open.Margin = new Thickness(0, 10, 0, 0);
                sp.Children.Add(open);
            }

            Content = sp;
            KeyDown += (s, e) =>
            {
                if (e.Key == Key.Escape) Close();
                if (e.Key == Key.Enter && (Keyboard.Modifiers == ModifierKeys.Control || title.IsKeyboardFocused)) Save();
            };
            RenderDays();
            RenderPrio();
            RenderTags();
            Loaded += (s, e) => { title.Focus(); title.CaretIndex = title.Text.Length; };
        }

        /// <summary>Telefondan biriktirilgan rasm, video, ovoz — bosilsa ochiladi</summary>
        private static void AddFiles(StackPanel sp, TaskItem t)
        {
            sp.Children.Add(Ui.Section("Qo'shimcha (telefondan)"));
            var wrap = new WrapPanel();
            foreach (var (name, url) in t.Files)
            {
                string ext = System.IO.Path.GetExtension(name).ToLowerInvariant();
                bool image = ext is ".jpg" or ".jpeg" or ".png" or ".webp" or ".gif" or ".heic";
                bool video = ext is ".mp4" or ".3gp" or ".mkv" or ".webm" or ".mov" or ".m4v";
                var u = url;
                FrameworkElement child;
                if (image)
                {
                    System.Windows.Media.Imaging.BitmapImage src = null;
                    try
                    {
                        src = new System.Windows.Media.Imaging.BitmapImage();
                        src.BeginInit();
                        src.UriSource = new Uri(url);
                        src.DecodePixelWidth = 200;
                        src.CacheOption = System.Windows.Media.Imaging.BitmapCacheOption.OnLoad;
                        src.EndInit();
                    }
                    catch { src = null; }
                    child = new Image { Source = src, Width = 88, Height = 88, Stretch = Stretch.UniformToFill };
                }
                else
                {
                    child = new StackPanel
                    {
                        Width = 120,
                        VerticalAlignment = VerticalAlignment.Center,
                        Children =
                        {
                            new TextBlock { Text = "▶", FontSize = 22, Foreground = Ui.Accent, HorizontalAlignment = HorizontalAlignment.Center },
                            new TextBlock { Text = video ? "Video" : "Ovozli yozuv", FontSize = 12, Foreground = Ui.Dim, HorizontalAlignment = HorizontalAlignment.Center },
                        },
                    };
                }
                var frame = new Border
                {
                    Height = 88,
                    CornerRadius = new CornerRadius(10),
                    Margin = new Thickness(0, 0, 8, 8),
                    Background = Ui.Bg,
                    BorderBrush = Ui.Line,
                    BorderThickness = new Thickness(1),
                    ClipToBounds = true,
                    Cursor = Cursors.Hand,
                    ToolTip = name + " — ochish",
                    Child = child,
                };
                frame.MouseLeftButtonUp += (s, e) => Views.OpenUrl(u);
                wrap.Children.Add(frame);
            }
            sp.Children.Add(wrap);
        }

        private DateTime? CurrentDate() => Ui.ParseDate(date.Text);

        private void SetDate(DateTime? d)
        {
            date.Text = d?.ToString("dd.MM.yyyy", Store.Inv) ?? "";
        }

        private void RenderDays()
        {
            dayChips.Children.Clear();
            var d = CurrentDate();
            var today = DateTime.Today;
            dayChips.Children.Add(Ui.Chip("Bugun", !daily && d == today, () => { daily = false; SetDate(today); RenderDays(); }));
            dayChips.Children.Add(Ui.Chip("Ertaga", !daily && d == today.AddDays(1), () => { daily = false; SetDate(today.AddDays(1)); RenderDays(); }));
            dayChips.Children.Add(Ui.Chip("↻ Har kuni", daily, () => { daily = true; repeat = ""; SetDate(today); RenderDays(); }));
            dayChips.Children.Add(Ui.Chip("Sanasiz", !daily && d == null && date.Text.Trim().Length == 0, () => { daily = false; repeat = ""; SetDate(null); time.Text = ""; RenderDays(); }));

            subChips.Children.Clear();
            if (daily)
            {
                subChips.Children.Add(Ui.Chip("Har kuni", !workdays, () => { workdays = false; RenderDays(); }));
                subChips.Children.Add(Ui.Chip("Faqat ish kunlari", workdays, () => { workdays = true; RenderDays(); }));
                var hint = Ui.Wrap("Har kuni ro'yxatda turadi, har kuni \"qildim\" deb belgilaysiz.", 12, Ui.Muted);
                hint.Margin = new Thickness(0, 2, 0, 0);
                subChips.Children.Add(hint);
            }
            else
            {
                subChips.Children.Add(Ui.T("Takrorlash:  ", 12, Ui.Muted));
                subChips.Children.Add(Ui.Chip("Takrorlanmaydi", repeat == "", () => { repeat = ""; RenderDays(); }, 11.5));
                subChips.Children.Add(Ui.Chip("↻ Har hafta", repeat == "WEEKLY", () => { repeat = "WEEKLY"; if (CurrentDate() == null) SetDate(DateTime.Today); RenderDays(); }, 11.5));
                subChips.Children.Add(Ui.Chip("↻ Har oy", repeat == "MONTHLY", () => { repeat = "MONTHLY"; if (CurrentDate() == null) SetDate(DateTime.Today); RenderDays(); }, 11.5));
            }
        }

        /// <summary>Muhimlik: rangli nuqta bilan (WPF emoji'ni rangli chizmaydi)</summary>
        private void RenderPrio()
        {
            prioChips.Children.Clear();
            string[] names = { "Oddiy", "O'rta", "Muhim" };
            Brush[] colors = { Ui.Muted, Ui.Orange, Ui.Red };
            for (int i = 0; i < 3; i++)
            {
                int k = i;
                bool sel = prio == i;
                var content = Ui.H(6, new Ellipse { Width = 9, Height = 9, Fill = colors[i], VerticalAlignment = VerticalAlignment.Center },
                    new TextBlock { Text = names[i], FontSize = 12, Foreground = sel ? Brushes.White : Ui.Dim });
                var b = new Border
                {
                    Background = sel ? Ui.Accent : Brushes.Transparent,
                    BorderBrush = sel ? Ui.Accent : Ui.Line,
                    BorderThickness = new Thickness(1),
                    CornerRadius = new CornerRadius(14),
                    Padding = new Thickness(11, 5, 11, 5),
                    Margin = new Thickness(0, 0, 6, 6),
                    Cursor = Cursors.Hand,
                    Child = content,
                };
                b.MouseLeftButtonUp += (s, e) => { prio = k; RenderPrio(); };
                prioChips.Children.Add(b);
            }
        }

        private void RenderTags()
        {
            tagChips.Children.Clear();
            string cur = tag.Text.Trim();
            tagChips.Children.Add(Ui.Chip("Yo'q", cur.Length == 0, () => tag.Text = ""));
            foreach (var tg in new[] { "Ish", "Shaxsiy", "Oila" })
            {
                var x = tg;
                tagChips.Children.Add(Ui.Chip(tg, cur.Equals(tg, StringComparison.OrdinalIgnoreCase), () => tag.Text = x));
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
                if (d == null) { err.Text = "Sana noto'g'ri (masalan 25.12 yoki 25.12.2026)"; return; }
            }
            string tm = null;
            if (time.Text.Trim().Length > 0)
            {
                tm = Ui.ParseHm(time.Text);
                if (tm == null) { err.Text = "Vaqt noto'g'ri (masalan 15:00 yoki 1500)"; return; }
                if (d == null) d = DateTime.Today;
            }

            if (daily)
            {
                // Har kungi vazifa — alohida ro'yxat (har kuni belgilanadi)
                if (task != null) _ = store.DeleteTask(task);
                _ = store.AddHabit(t, workdays ? "WORKDAYS" : "DAILY", tm);
                Close();
                return;
            }
            var p = new ParsedTask { Title = t, Date = d, Time = tm, Priority = prio, Project = tag.Text.Trim(), Repeat = d == null ? "" : repeat };
            if (task == null) _ = store.AddTask(p);
            else _ = store.UpdateTask(task, p);
            Close();
        }
    }
}
