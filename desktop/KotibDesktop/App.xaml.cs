using System;
using System.Linq;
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
        private EventWaitHandle wake;
        private AppSettings settings;
        private Store store;
        private PanelWindow panel;
        private MainWindow main;
        private WinForms.NotifyIcon tray;
        private bool startWasOpen;
        private WinKeyWatcher keys;
        private DateTime handledTap = DateTime.MinValue;
        private DateTime suppressUntil = DateTime.MinValue;
        private bool shownByStart;
        private DateTime shownAt;
        private IntPtr settledFg = IntPtr.Zero;

        protected override void OnStartup(StartupEventArgs e)
        {
            base.OnStartup(e);
            single = new Mutex(true, "KotibPanel_SingleInstance", out bool first);
            wake = new EventWaitHandle(false, EventResetMode.AutoReset, "KotibPanel_Wake");
            if (!first)
            {
                // Dastur allaqachon ishlayapti — o'sha nusxaning oynasini ochamiz
                var ack = new EventWaitHandle(false, EventResetMode.AutoReset, "KotibPanel_Ack");
                wake.Set();
                if (ack.WaitOne(2500))
                {
                    Shutdown();
                    return;
                }
                // Javob bermadi — bu eski versiya: uni yopib, o'rniga ishga tushamiz
                ReplaceOldInstance();
            }

            DispatcherUnhandledException += (s, a) => { Log.Write("XATO: " + a.Exception); a.Handled = true; };
            AppDomain.CurrentDomain.UnhandledException += (s, a) => Log.Write("XATO: " + a.ExceptionObject);
            Log.Write("Kotib ishga tushdi. " + Environment.OSVersion);

            settings = AppSettings.Load();
            settings.ApplyAutoStart();
            store = new Store(settings);
            main = new MainWindow(store);
            panel = new PanelWindow(store, OpenMain);
            var waker = new Thread(() =>
            {
                var ack = new EventWaitHandle(false, EventResetMode.AutoReset, "KotibPanel_Ack");
                while (wake.WaitOne())
                {
                    ack.Set();
                    Dispatcher.BeginInvoke(new Action(() => OpenMain(null)));
                }
            }) { IsBackground = true };
            waker.Start();

            // Win+Shift+K
            var handle = new WindowInteropHelper(panel).EnsureHandle();
            HwndSource.FromHwnd(handle)?.AddHook(WndProc);
            bool hk = Win32.RegisterHotKey(handle, HotkeyId, Win32.MOD_WIN | Win32.MOD_SHIFT | Win32.MOD_NOREPEAT, 0x4B);
            Log.Write("Win+Shift+K: " + (hk ? "ulandi" : "band (boshqa dastur ishlatyapti)"));
            keys = new WinKeyWatcher();
            Log.Write("Start oynalari: " + Win32.StartDebug());

            SetupTray();

            // Start menyusi ochilganini kuzatish
            var watcher = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(120) };
            watcher.Tick += (s, a) => WatchStart();
            watcher.Start();

            bool auto = e.Args.Any(a => a == "--autostart");
            if (string.IsNullOrWhiteSpace(settings.Token)) AskToken();
            else if (!auto) OpenMain(null);
            _ = store.Load(true);
        }

        private void WatchStart()
        {
            if (!settings.ShowWithStart) return;
            var now = DateTime.Now;
            bool open = Win32.IsStartOpen();
            var panelHwnd = new WindowInteropHelper(panel).Handle;

            // 1) Win tugmasi yolg'iz bosildi
            if (keys != null && keys.LastTap > handledTap)
            {
                handledTap = keys.LastTap;
                if ((now - keys.LastTap).TotalMilliseconds < 1500)
                {
                    Log.Write($"Win bosildi. Oldingi oyna: {Win32.Describe(Win32.GetForegroundWindow())}; start={open}; panel={(panel.IsVisible ? "ko'rinadi" : "yashirin")}");
                    if (panel.IsVisible && shownByStart && !panel.Pinned) { HidePanel(); startWasOpen = open; return; }
                    if (!panel.IsVisible) { ShowFromStart(); startWasOpen = open; return; }
                }
            }

            // 2) Start sichqoncha bilan ochildi
            if (open && !startWasOpen && !panel.IsVisible && now > suppressUntil)
            {
                Log.Write("Start ochilgani aniqlandi: " + Win32.Describe(Win32.GetForegroundWindow()));
                ShowFromStart();
            }

            // Start oynasi kengaysa/siljisa — panel uning yonida qolsin
            if (open && panel.IsVisible && shownByStart) panel.PlaceAtRightEdge();

            // 3) Yopish
            if (panel.IsVisible && shownByStart && !panel.Pinned && !panel.IsActive)
            {
                var fg = Win32.GetForegroundWindow();
                if (settledFg == IntPtr.Zero && (now - shownAt).TotalMilliseconds > 450) settledFg = fg;
                bool startClosed = startWasOpen && !open;
                bool focusMoved = settledFg != IntPtr.Zero && fg != settledFg && fg != panelHwnd && !open;
                if ((startClosed || focusMoved) && fg != panelHwnd) HidePanel();
            }
            startWasOpen = open;
        }

        private void ShowFromStart()
        {
            shownByStart = true;
            shownAt = DateTime.Now;
            settledFg = IntPtr.Zero;
            panel.ShowPassive();
        }

        private void HidePanel()
        {
            panel.Hide();
            shownByStart = false;
            suppressUntil = DateTime.Now.AddMilliseconds(700);
        }

        private IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            if (msg == Win32.WM_HOTKEY && wParam.ToInt32() == HotkeyId)
            {
                if (panel.IsVisible && panel.IsActive) panel.Hide();
                else { shownByStart = false; panel.ShowActive(); }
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
            menu.Items.Add("Kotibni ochish", null, (s, a) => OpenMain(null));
            menu.Items.Add("Panel (Win+Shift+K)", null, (s, a) => panel.ShowActive());
            var withStart = new WinForms.ToolStripMenuItem("Start bilan birga chiqsin") { Checked = settings.ShowWithStart, CheckOnClick = true };
            withStart.CheckedChanged += (s, a) => { settings.ShowWithStart = withStart.Checked; settings.Save(); };
            menu.Items.Add(withStart);
            var auto = new WinForms.ToolStripMenuItem("Windows bilan ishga tushsin") { Checked = settings.AutoStart, CheckOnClick = true };
            auto.CheckedChanged += (s, a) => { settings.AutoStart = auto.Checked; settings.Save(); settings.ApplyAutoStart(); };
            menu.Items.Add(auto);
            menu.Items.Add("Notion kaliti…", null, (s, a) => AskToken());
            menu.Items.Add("Jurnalni ochish", null, (s, a) => { try { System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(Log.FilePath) { UseShellExecute = true }); } catch { } });
            menu.Items.Add(new WinForms.ToolStripSeparator());
            menu.Items.Add("Chiqish", null, (s, a) => Quit());
            tray.ContextMenuStrip = menu;
            tray.MouseClick += (s, a) =>
            {
                if (a.Button == WinForms.MouseButtons.Left)
                {
                    if (panel.IsVisible) panel.Hide(); else { shownByStart = false; panel.ShowActive(); }
                }
            };
            tray.MouseDoubleClick += (s, a) =>
            {
                if (a.Button == WinForms.MouseButtons.Left) { panel.Hide(); OpenMain(null); }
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
                OpenMain(null);
                await store.Load(true);
            };
            sp.Children.Add(btn);
            win.Content = sp;
            win.Show();
            win.Activate();
            box.Focus();
        }

        /// <summary>Eski versiyadagi KotibPanel jarayonini yopadi (yangilashda)</summary>
        private void ReplaceOldInstance()
        {
            int me = Environment.ProcessId;
            foreach (var p in System.Diagnostics.Process.GetProcesses())
            {
                try
                {
                    if (p.Id != me && p.ProcessName.StartsWith("KotibPanel", StringComparison.OrdinalIgnoreCase))
                    {
                        p.Kill();
                        p.WaitForExit(3000);
                    }
                }
                catch { }
            }
            try { single.WaitOne(3000); }
            catch (AbandonedMutexException) { }
        }

        private void OpenMain(string page)
        {
            main.ShowAndFocus(page);
        }

        private void Quit()
        {
            keys?.Dispose();
            try { Win32.UnregisterHotKey(new WindowInteropHelper(panel).Handle, HotkeyId); } catch { }
            if (tray != null) { tray.Visible = false; tray.Dispose(); }
            if (main != null) { main.Quitting = true; main.Close(); }
            Shutdown();
        }

        protected override void OnExit(ExitEventArgs e)
        {
            if (tray != null) { tray.Visible = false; tray.Dispose(); }
            base.OnExit(e);
        }
    }
}
