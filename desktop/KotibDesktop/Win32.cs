using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Runtime.InteropServices;

namespace KotibDesktop
{
    internal static class Win32
    {
        [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
        [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);
        [DllImport("user32.dll")] public static extern bool RegisterHotKey(IntPtr hWnd, int id, uint fsModifiers, uint vk);
        [DllImport("user32.dll")] public static extern bool UnregisterHotKey(IntPtr hWnd, int id);

        public const uint MOD_SHIFT = 0x0004;
        public const uint MOD_WIN = 0x0008;
        public const uint MOD_NOREPEAT = 0x4000;
        public const int WM_HOTKEY = 0x0312;

        private static readonly Dictionary<uint, string> NameCache = new Dictionary<uint, string>();

        private static readonly HashSet<string> StartHosts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            "StartMenuExperienceHost", "SearchHost", "SearchApp", "ShellExperienceHost"
        };

        /// <summary>Hozir Start menyusi (yoki Windows qidiruvi) ochiqmi?</summary>
        public static bool IsStartMenuForeground()
        {
            IntPtr fg = GetForegroundWindow();
            if (fg == IntPtr.Zero) return false;
            GetWindowThreadProcessId(fg, out uint pid);
            if (pid == 0) return false;
            if (!NameCache.TryGetValue(pid, out string name))
            {
                try { name = Process.GetProcessById((int)pid).ProcessName; } catch { name = ""; }
                if (NameCache.Count > 200) NameCache.Clear();
                NameCache[pid] = name;
            }
            return StartHosts.Contains(name);
        }
    }
}
