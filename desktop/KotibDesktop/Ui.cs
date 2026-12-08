using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;

namespace KotibDesktop
{
    /// <summary>Kotib ko'rinishi: qora, minimal (telefondagi bilan bir xil ranglar) va kichik "komponentlar"</summary>
    public static class Ui
    {
        public static readonly Brush Bg = Hex("#151517");
        public static readonly Brush Panel = Hex("#1C1D20");
        public static readonly Brush Card = Hex("#232428");
        public static readonly Brush CardHover = Hex("#2B2D31");
        public static readonly Brush Line = Hex("#2F3136");
        public static readonly Brush Text = Hex("#F2F3F5");
        public static readonly Brush Dim = Hex("#C8CCD2");
        public static readonly Brush Muted = Hex("#8C929B");
        public static readonly Brush Accent = Hex("#4C7DF0");
        public static readonly Brush AccentSoft = Hex("#22304F");
        public static readonly Brush Green = Hex("#12A06A");
        public static readonly Brush GreenSoft = Hex("#123A2B");
        public static readonly Brush Red = Hex("#F26B5B");
        public static readonly Brush RedSoft = Hex("#3D1F1B");
        public static readonly Brush Orange = Hex("#F5A524");

        public static readonly FontFamily Font = new FontFamily("Segoe UI Variable Text, Segoe UI");

        public static Brush Hex(string h)
        {
            var b = (Brush)new BrushConverter().ConvertFromString(h);
            b.Freeze();
            return b;
        }

        public static TextBlock T(string text, double size = 13, Brush color = null, bool bold = false, bool semi = false)
        {
            return new TextBlock
            {
                Text = text ?? "",
                FontSize = size,
                Foreground = color ?? Text,
                FontWeight = bold ? FontWeights.Bold : semi ? FontWeights.SemiBold : FontWeights.Normal,
                TextTrimming = TextTrimming.CharacterEllipsis,
                VerticalAlignment = VerticalAlignment.Center,
            };
        }

        public static TextBlock Wrap(string text, double size = 13, Brush color = null)
        {
            var t = T(text, size, color);
            t.TextWrapping = TextWrapping.Wrap;
            t.TextTrimming = TextTrimming.None;
            return t;
        }

        public static TextBlock Section(string text) => new TextBlock
        {
            Text = text.ToUpperInvariant(),
            FontSize = 11,
            FontWeight = FontWeights.Bold,
            Foreground = Muted,
            Margin = new Thickness(0, 16, 0, 6),
        };

        /// <summary>Tekis tugma (WPF standart tugmasi qora fonda chiroyli emas)</summary>
        public static Border Btn(string text, Action onClick, bool primary = false, double size = 13, Thickness? pad = null, Brush bg = null, Brush fg = null)
        {
            Brush normal = bg ?? (primary ? Accent : Card);
            Brush hover = primary ? Hex("#5C8BF5") : CardHover;
            var b = new Border
            {
                Background = normal,
                CornerRadius = new CornerRadius(10),
                Padding = pad ?? new Thickness(14, 8, 14, 8),
                Cursor = Cursors.Hand,
                BorderBrush = primary || bg != null ? null : Line,
                BorderThickness = new Thickness(primary || bg != null ? 0 : 1),
                Child = new TextBlock
                {
                    Text = text,
                    FontSize = size,
                    FontWeight = FontWeights.SemiBold,
                    Foreground = fg ?? (primary ? Brushes.White : Text),
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center,
                },
            };
            b.MouseEnter += (s, e) => { if (bg == null) b.Background = hover; };
            b.MouseLeave += (s, e) => b.Background = normal;
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick?.Invoke(); };
            return b;
        }

        /// <summary>Tanlanadigan "pill"</summary>
        public static Border Chip(string text, bool selected, Action onClick, double size = 12)
        {
            var b = new Border
            {
                Background = selected ? Accent : Brushes.Transparent,
                BorderBrush = selected ? Accent : Line,
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(14),
                Padding = new Thickness(11, 5, 11, 5),
                Margin = new Thickness(0, 0, 6, 6),
                Cursor = Cursors.Hand,
                Child = new TextBlock { Text = text, FontSize = size, Foreground = selected ? Brushes.White : Dim },
            };
            if (!selected)
            {
                b.MouseEnter += (s, e) => b.Background = CardHover;
                b.MouseLeave += (s, e) => b.Background = Brushes.Transparent;
            }
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick?.Invoke(); };
            return b;
        }

        public static Border CardBox(UIElement child, Thickness? pad = null, Thickness? margin = null) => new Border
        {
            Background = Card,
            BorderBrush = Line,
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(14),
            Padding = pad ?? new Thickness(16),
            Margin = margin ?? new Thickness(0, 0, 0, 12),
            Child = child,
        };

        public static TextBox Input(string placeholder, double size = 13, double width = double.NaN)
        {
            var tb = new TextBox
            {
                Background = Panel,
                Foreground = Text,
                CaretBrush = Text,
                BorderBrush = Line,
                BorderThickness = new Thickness(1),
                FontSize = size,
                Padding = new Thickness(8, 7, 8, 7),
                VerticalContentAlignment = VerticalAlignment.Center,
                Width = width,
                Tag = placeholder,
            };
            // Bo'sh bo'lsa kulrang ko'rsatma
            var hint = new VisualBrush
            {
                Stretch = Stretch.None,
                AlignmentX = AlignmentX.Left,
                AlignmentY = AlignmentY.Center,
                Transform = new TranslateTransform(10, 0),
                Visual = new TextBlock { Text = placeholder, FontSize = size, Foreground = Muted, FontFamily = Font },
            };
            void Upd() => tb.Background = string.IsNullOrEmpty(tb.Text) ? (Brush)hint : Panel;
            tb.TextChanged += (s, e) => Upd();
            tb.Loaded += (s, e) => Upd();
            return tb;
        }

        /// <summary>Doira (vazifa) yoki kvadrat (har kungi) belgilash</summary>
        public static FrameworkElement CheckMark(bool done, bool square, Brush ring, Action onClick, bool enabled = true, bool missed = false)
        {
            Brush fill = done ? (square ? Green : Accent) : Brushes.Transparent;
            Brush stroke = done ? fill : missed ? Red : ring ?? Muted;
            var shape = new Border
            {
                Width = 18,
                Height = 18,
                CornerRadius = new CornerRadius(square ? 5 : 9),
                BorderThickness = new Thickness(2),
                BorderBrush = stroke,
                Background = fill,
                Child = done ? new TextBlock { Text = "✓", Foreground = Brushes.White, FontSize = 11, FontWeight = FontWeights.Bold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, -1, 0, 0) }
                    : missed ? new TextBlock { Text = "✕", Foreground = Red, FontSize = 10, FontWeight = FontWeights.Bold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, -1, 0, 0) } : null,
            };
            var host = new Border
            {
                Background = Brushes.Transparent,
                Padding = new Thickness(2, 4, 10, 4),
                Cursor = enabled ? Cursors.Hand : Cursors.Arrow,
                VerticalAlignment = VerticalAlignment.Top,
                Child = shape,
                Opacity = enabled ? 1 : 0.5,
            };
            if (enabled) host.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick?.Invoke(); };
            return host;
        }

        /// <summary>Ro'yxat qatori: belgi + sarlavha + izoh; ixtiyoriy o'ng tomondagi matn va bosish</summary>
        public static Border Row(FrameworkElement lead, string title, string meta, Brush metaColor = null, string trailing = null, Action onClick = null,
            bool strike = false, Brush trailingColor = null, UIElement extra = null)
        {
            var g = new Grid();
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            if (lead != null) g.Children.Add(lead);
            var col = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 2, 0, 2) };
            var tt = T(title, 14, strike ? Muted : Text);
            tt.TextWrapping = TextWrapping.Wrap;
            tt.TextTrimming = TextTrimming.None;
            if (strike) tt.TextDecorations = TextDecorations.Strikethrough;
            col.Children.Add(tt);
            if (!string.IsNullOrEmpty(meta)) col.Children.Add(T(meta, 11.5, metaColor ?? Muted));
            Grid.SetColumn(col, 1);
            g.Children.Add(col);
            if (trailing != null || extra != null)
            {
                var right = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(8, 0, 0, 0) };
                if (trailing != null) right.Children.Add(T(trailing, 13, trailingColor ?? Text, semi: true));
                if (extra != null) right.Children.Add(extra);
                Grid.SetColumn(right, 2);
                g.Children.Add(right);
            }
            var b = new Border
            {
                Child = g,
                Padding = new Thickness(6, 5, 6, 5),
                CornerRadius = new CornerRadius(8),
                Background = Brushes.Transparent,
                Cursor = onClick != null ? Cursors.Hand : Cursors.Arrow,
            };
            if (onClick != null)
            {
                b.MouseEnter += (s, e) => b.Background = CardHover;
                b.MouseLeave += (s, e) => b.Background = Brushes.Transparent;
                b.MouseLeftButtonUp += (s, e) => onClick();
            }
            return b;
        }

        /// <summary>Kichik "✕" tugmasi (o'chirish)</summary>
        public static Border XBtn(Action onClick, string tip = "O'chirish")
        {
            var b = new Border
            {
                Padding = new Thickness(6, 2, 6, 2),
                Margin = new Thickness(6, 0, 0, 0),
                CornerRadius = new CornerRadius(6),
                Background = Brushes.Transparent,
                Cursor = Cursors.Hand,
                ToolTip = tip,
                Child = new TextBlock { Text = "✕", FontSize = 11, Foreground = Muted },
            };
            b.MouseEnter += (s, e) => b.Background = RedSoft;
            b.MouseLeave += (s, e) => b.Background = Brushes.Transparent;
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
            return b;
        }

        public static WrapPanel Wrapper(params UIElement[] items)
        {
            var w = new WrapPanel();
            foreach (var i in items) w.Children.Add(i);
            return w;
        }

        public static StackPanel H(double gap, params UIElement[] items)
        {
            var sp = new StackPanel { Orientation = Orientation.Horizontal };
            bool first = true;
            foreach (var i in items)
            {
                if (!first && i is FrameworkElement fe) fe.Margin = new Thickness(gap, fe.Margin.Top, fe.Margin.Right, fe.Margin.Bottom);
                sp.Children.Add(i);
                first = false;
            }
            return sp;
        }

        public static Border Stat(string label, string value, Brush valueColor = null)
        {
            var sp = new StackPanel();
            sp.Children.Add(T(label, 11.5, Muted));
            sp.Children.Add(T(value, 20, valueColor ?? Text, bold: true));
            return CardBox(sp, new Thickness(14, 12, 14, 12), new Thickness(0, 0, 10, 10));
        }

        /// <summary>Kotib logosi (ko'k kvadrat + daftar)</summary>
        public static FrameworkElement Logo(double size = 28)
        {
            var c = new Canvas { Width = 68, Height = 68 };
            c.Children.Add(new Rectangle { Width = 68, Height = 68, RadiusX = 16, RadiusY = 16, Fill = Hex("#2F5FD0") });
            var page = new Rectangle { Width = 44, Height = 48, RadiusX = 4, RadiusY = 4, Fill = Brushes.White };
            Canvas.SetLeft(page, 12); Canvas.SetTop(page, 10);
            c.Children.Add(page);
            foreach (var (y, w) in new[] { (22.0, 26.0), (31.0, 26.0), (40.0, 16.0) })
            {
                var l = new Rectangle { Width = w, Height = 4, Fill = Hex("#2F5FD0") };
                Canvas.SetLeft(l, 21); Canvas.SetTop(l, y);
                c.Children.Add(l);
            }
            return new Viewbox { Width = size, Height = size, Child = c };
        }

        /// <summary>"1800" → "18:00", "930" → "09:30", "9" → "09:00"; noto'g'ri bo'lsa null</summary>
        public static string ParseHm(string raw)
        {
            raw = (raw ?? "").Trim();
            if (raw.Length == 0) return null;
            int h, m;
            if (raw.Contains(':'))
            {
                var p = raw.Split(':');
                if (!int.TryParse(p[0], out h)) return null;
                m = p.Length > 1 && p[1].Length > 0 ? (int.TryParse(p[1], out var mm) ? mm : -1) : 0;
            }
            else
            {
                var d = new string(Array.FindAll(raw.ToCharArray(), char.IsDigit));
                switch (d.Length)
                {
                    case 1: case 2: h = int.Parse(d); m = 0; break;
                    case 3: h = int.Parse(d.Substring(0, 1)); m = int.Parse(d.Substring(1)); break;
                    case 4: h = int.Parse(d.Substring(0, 2)); m = int.Parse(d.Substring(2)); break;
                    default: return null;
                }
            }
            if (h < 0 || h > 24 || m < 0 || m > 59 || (h == 24 && m > 0)) return null;
            return (h % 24).ToString("00") + ":" + m.ToString("00");
        }

        /// <summary>"09.12", "9.12.2026", "2026-12-09" → sana</summary>
        public static DateTime? ParseDate(string raw)
        {
            raw = (raw ?? "").Trim();
            if (raw.Length == 0) return null;
            var today = DateTime.Today;
            if (DateTime.TryParseExact(raw, new[] { "d.M.yyyy", "dd.MM.yyyy", "d.M.yy", "yyyy-MM-dd" }, Store.Inv, System.Globalization.DateTimeStyles.None, out var d)) return d;
            if (DateTime.TryParseExact(raw, new[] { "d.M", "dd.MM" }, Store.Inv, System.Globalization.DateTimeStyles.None, out d))
                return new DateTime(today.Year, d.Month, d.Day);
            return null;
        }
    }
}
