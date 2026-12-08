using System;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Threading;
using WinForms = System.Windows.Forms;

namespace KotibDesktop
{
    public partial class App : Application
    {
        private const int HotkeyId = 0x4B54; // "KT"
        private Mutex single;
        private AppSettings settings;
        private PanelWindow panel;
        private WinForms.NotifyIcon tray;
        private bool startWasOpen;

        protected override void OnStartup(StartupEventArgs e)
        {
            base.OnStartup(e);
            single = new Mutex(true, "KotibPanel_SingleInstance", out bool first);
            if (!first)
            {
                Shutdown();
                return;
            }

            settings = AppSettings.Load();
            settings.ApplyAutoStart();
            panel = new PanelWindow(settings);

            // Win+Shift+K
            var handle = new WindowInteropHelper(panel).EnsureHandle();
            HwndSource.FromHwnd(handle)?.AddHook(WndProc);
            Win32.RegisterHotKey(handle, HotkeyId, Win32.MOD_WIN | Win32.MOD_SHIFT | Win32.MOD_NOREPEAT, 0x4B);

            SetupTray();

            // Start menyusi ochilganini kuzatish
            var watcher = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(120) };
            watcher.Tick += (s, a) => WatchStart();
            watcher.Start();

            if (string.IsNullOrWhiteSpace(settings.Token)) AskToken();
            else panel.ShowActive();
        }

        private void WatchStart()
        {
            if (!settings.ShowWithStart) return;
            bool open = Win32.IsStartMenuForeground();
            if (open && !startWasOpen && !panel.IsVisible) panel.ShowPassive();
            if (!open && startWasOpen && panel.IsVisible && !panel.IsActive && !panel.Pinned)
            {
                // Start yopildi, foydalanuvchi panelni bosmagan bo'lsa — yashiramiz
                var fg = Win32.GetForegroundWindow();
                if (fg != new WindowInteropHelper(panel).Handle) panel.Hide();
            }
            startWasOpen = open;
        }

        private IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            if (msg == Win32.WM_HOTKEY && wParam.ToInt32() == HotkeyId)
            {
                if (panel.IsVisible && panel.IsActive) panel.Hide();
                else panel.ShowActive();
                handled = true;
            }
            return IntPtr.Zero;
        }

        private void SetupTray()
        {
            tray = new WinForms.NotifyIcon
            {
                Text = "Kotib paneli (Win+Shift+K)",
                Visible = true,
            };
            try { tray.Icon = System.Drawing.Icon.ExtractAssociatedIcon(Environment.ProcessPath); }
            catch { tray.Icon = System.Drawing.SystemIcons.Application; }

            var menu = new WinForms.ContextMenuStrip();
            menu.Items.Add("Panelni ochish", null, (s, a) => panel.ShowActive());
            var withStart = new WinForms.ToolStripMenuItem("Start bilan birga chiqsin") { Checked = settings.ShowWithStart, CheckOnClick = true };
            withStart.CheckedChanged += (s, a) => { settings.ShowWithStart = withStart.Checked; settings.Save(); };
            menu.Items.Add(withStart);
            var auto = new WinForms.ToolStripMenuItem("Windows bilan ishga tushsin") { Checked = settings.AutoStart, CheckOnClick = true };
            auto.CheckedChanged += (s, a) => { settings.AutoStart = auto.Checked; settings.Save(); settings.ApplyAutoStart(); };
            menu.Items.Add(auto);
            menu.Items.Add("Notion kaliti…", null, (s, a) => AskToken());
            menu.Items.Add(new WinForms.ToolStripSeparator());
            menu.Items.Add("Chiqish", null, (s, a) => Quit());
            tray.ContextMenuStrip = menu;
            tray.MouseClick += (s, a) =>
            {
                if (a.Button == WinForms.MouseButtons.Left)
                {
                    if (panel.IsVisible) panel.Hide(); else panel.ShowActive();
                }
            };
        }

        /// <summary>Notion integratsiya kalitini so'rash</summary>
        private void AskToken()
        {
            var win = new Window
            {
                Title = "Kotib — Notion kaliti",
                Width = 460,
                SizeToContent = SizeToContent.Height,
                WindowStartupLocation = WindowStartupLocation.CenterScreen,
                ResizeMode = ResizeMode.NoResize,
                Topmost = true,
            };
            var sp = new StackPanel { Margin = new Thickness(16) };
            sp.Children.Add(new TextBlock
            {
                Text = "Notion integratsiya kalitini kiriting (ntn_… yoki secret_…).\nU notion.so/profile/integrations sahifasida yaratiladi. Keyin Notion'dagi \"Kotib\" sahifasini shu integratsiyaga ulang (••• → Connections).",
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 0, 0, 10),
            });
            var box = new TextBox { Text = settings.Token, Padding = new Thickness(6), FontSize = 13 };
            sp.Children.Add(box);
            var btn = new Button { Content = "Saqlash", Padding = new Thickness(16, 6, 16, 6), Margin = new Thickness(0, 12, 0, 0), HorizontalAlignment = HorizontalAlignment.Right, IsDefault = true };
            btn.Click += async (s, a) =>
            {
                settings.Token = box.Text.Trim();
                settings.Save();
                win.Close();
                panel.ShowActive();
                await panel.Reload(true);
            };
            sp.Children.Add(btn);
            win.Content = sp;
            win.Show();
            win.Activate();
            box.Focus();
        }

        private void Quit()
        {
            try { Win32.UnregisterHotKey(new WindowInteropHelper(panel).Handle, HotkeyId); } catch { }
            if (tray != null) { tray.Visible = false; tray.Dispose(); }
            Shutdown();
        }

        protected override void OnExit(ExitEventArgs e)
        {
            if (tray != null) { tray.Visible = false; tray.Dispose(); }
            base.OnExit(e);
        }
    }
}
