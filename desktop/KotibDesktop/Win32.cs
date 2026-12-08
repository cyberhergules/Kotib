using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;

namespace KotibDesktop
{
    internal static class Log
    {
        public static string FilePath => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Kotib", "log.txt");
        private static int count;

        public static void Write(string msg)
        {
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(FilePath));
                if (count++ == 0 && File.Exists(FilePath) && new FileInfo(FilePath).Length > 200_000) File.Delete(FilePath);
                File.AppendAllText(FilePath, DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss.fff") + "  " + msg + Environment.NewLine);
            }
            catch { }
        }
    }

    internal static class Win32
    {
        [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
        [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);
        [DllImport("user32.dll")] public static extern bool RegisterHotKey(IntPtr hWnd, int id, uint fsModifiers, uint vk);
        [DllImport("user32.dll")] public static extern bool UnregisterHotKey(IntPtr hWnd, int id);
        [DllImport("user32.dll")] private static extern bool IsWindowVisible(IntPtr hWnd);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr hWnd, StringBuilder sb, int max);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetWindowText(IntPtr hWnd, StringBuilder sb, int max);
        private delegate bool EnumProc(IntPtr hWnd, IntPtr lParam);
        [DllImport("user32.dll")] private static extern bool EnumWindows(EnumProc cb, IntPtr lParam);
        [DllImport("dwmapi.dll")] private static extern int DwmGetWindowAttribute(IntPtr hwnd, int attr, out int value, int size);
        [DllImport("dwmapi.dll")] private static extern int DwmGetWindowAttribute(IntPtr hwnd, int attr, out RECT value, int size);
        [DllImport("user32.dll")] private static extern bool GetWindowRect(IntPtr hWnd, out RECT rect);

        [StructLayout(LayoutKind.Sequential)]
        public struct RECT
        {
            public int Left, Top, Right, Bottom;
            public int Width => Right - Left;
            public override string ToString() => $"{Left},{Top} - {Right},{Bottom}";
        }

        public delegate IntPtr LowLevelProc(int nCode, IntPtr wParam, IntPtr lParam);
        [DllImport("user32.dll", SetLastError = true)] public static extern IntPtr SetWindowsHookEx(int idHook, LowLevelProc fn, IntPtr hMod, uint threadId);
        [DllImport("user32.dll")] public static extern bool UnhookWindowsHookEx(IntPtr hhk);
        [DllImport("user32.dll")] public static extern IntPtr CallNextHookEx(IntPtr hhk, int nCode, IntPtr wParam, IntPtr lParam);
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] public static extern IntPtr GetModuleHandle(string name);

        public const uint MOD_SHIFT = 0x0004;
        public const uint MOD_WIN = 0x0008;
        public const uint MOD_NOREPEAT = 0x4000;
        public const int WM_HOTKEY = 0x0312;
        private const int DWMWA_CLOAKED = 14;

        private static readonly Dictionary<uint, string> NameCache = new Dictionary<uint, string>();

        private static readonly HashSet<string> StartHosts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            "StartMenuExperienceHost", "SearchHost", "SearchApp", "ShellExperienceHost"
        };

        public static string ProcName(IntPtr hwnd)
        {
            GetWindowThreadProcessId(hwnd, out uint pid);
            if (pid == 0) return "";
            if (!NameCache.TryGetValue(pid, out string name))
            {
                try { name = Process.GetProcessById((int)pid).ProcessName; } catch { name = ""; }
                if (NameCache.Count > 300) NameCache.Clear();
                NameCache[pid] = name;
            }
            return name;
        }

        public static string ClassOf(IntPtr hwnd)
        {
            var sb = new StringBuilder(256);
            GetClassName(hwnd, sb, 256);
            return sb.ToString();
        }

        public static string TitleOf(IntPtr hwnd)
        {
            var sb = new StringBuilder(256);
            GetWindowText(hwnd, sb, 256);
            return sb.ToString();
        }

        public static string Describe(IntPtr hwnd) => hwnd == IntPtr.Zero ? "(yo'q)" : $"{ProcName(hwnd)} / {ClassOf(hwnd)} / \"{TitleOf(hwnd)}\"";

        /// <summary>Start yoki qidiruv oynasi oldinda turibdimi</summary>
        public static bool IsStartMenuForeground()
        {
            IntPtr fg = GetForegroundWindow();
            return fg != IntPtr.Zero && StartHosts.Contains(ProcName(fg));
        }

        // Start oynalari (Windows.UI.Core.CoreWindow) ro'yxati — yopiq paytda "cloaked" bo'ladi
        private static List<IntPtr> startWindows = new List<IntPtr>();
        private static DateTime startScan = DateTime.MinValue;

        private static void ScanStartWindows()
        {
            var list = new List<IntPtr>();
            EnumWindows((h, l) =>
            {
                if (ClassOf(h) == "Windows.UI.Core.CoreWindow" && StartHosts.Contains(ProcName(h))) list.Add(h);
                return true;
            }, IntPtr.Zero);
            startWindows = list;
            startScan = DateTime.Now;
        }

        private static bool Cloaked(IntPtr h) => DwmGetWindowAttribute(h, DWMWA_CLOAKED, out int c, 4) == 0 && c != 0;

        /// <summary>Start menyusi yoki qidiruv ochiqmi (ikki usul bilan tekshiriladi)</summary>
        public static bool IsStartOpen()
        {
            if (IsStartMenuForeground()) return true;
            if ((DateTime.Now - startScan).TotalSeconds > 4 || startWindows.Count == 0 && (DateTime.Now - startScan).TotalSeconds > 1) ScanStartWindows();
            foreach (var h in startWindows)
                if (IsWindowVisible(h) && !Cloaked(h)) return true;
            return false;
        }

        /// <summary>Ochiq Start (yoki qidiruv) oynasining chegaralari, fizik piksellarda</summary>
        public static RECT? StartRect()
        {
            if (startWindows.Count == 0 || (DateTime.Now - startScan).TotalSeconds > 4) ScanStartWindows();
            RECT? best = null;
            foreach (var h in startWindows)
            {
                if (!IsWindowVisible(h) || Cloaked(h)) continue;
                RECT r;
                if (DwmGetWindowAttribute(h, 9, out r, Marshal.SizeOf<RECT>()) != 0 && !GetWindowRect(h, out r)) continue;
                if (r.Width < 100) continue;
                if (best == null || r.Right > best.Value.Right) best = r;
            }
            return best;
        }

        public static string StartDebug()
        {
            ScanStartWindows();
            var sb = new StringBuilder();
            foreach (var h in startWindows) sb.Append($"[{ProcName(h)} vis={IsWindowVisible(h)} cloak={Cloaked(h)}] ");
            return sb.Length == 0 ? "Start oynalari topilmadi" : sb.ToString();
        }
    }

    /// <summary>Win tugmasini yolg'iz bosib qo'yishni ushlaydi (boshqa tugmalarsiz)</summary>
    internal sealed class WinKeyWatcher : IDisposable
    {
        private const int WH_KEYBOARD_LL = 13;
        private readonly Win32.LowLevelProc proc;
        private readonly IntPtr hook;
        private bool winDown, other;
        public DateTime LastTap { get; private set; } = DateTime.MinValue;

        public WinKeyWatcher()
        {
            proc = Hook;
            hook = Win32.SetWindowsHookEx(WH_KEYBOARD_LL, proc, Win32.GetModuleHandle(null), 0);
            Log.Write(hook == IntPtr.Zero ? "Klaviatura kuzatuvi o'rnatilmadi, xato " + Marshal.GetLastWin32Error() : "Klaviatura kuzatuvi o'rnatildi");
        }

        private IntPtr Hook(int nCode, IntPtr wParam, IntPtr lParam)
        {
            if (nCode >= 0)
            {
                int msg = wParam.ToInt32();
                int vk = Marshal.ReadInt32(lParam);
                bool down = msg == 0x100 || msg == 0x104;
                bool up = msg == 0x101 || msg == 0x105;
                bool isWin = vk == 0x5B || vk == 0x5C;
                if (isWin && down && !winDown) { winDown = true; other = false; }
                else if (!isWin && down && winDown) other = true;
                else if (isWin && up)
                {
                    if (winDown && !other) LastTap = DateTime.Now;
                    winDown = false;
                }
            }
            return Win32.CallNextHookEx(hook, nCode, wParam, lParam);
        }

        public void Dispose()
        {
            if (hook != IntPtr.Zero) Win32.UnhookWindowsHookEx(hook);
        }
    }
}
