using System;
using System.IO;
using System.Text.Json;

namespace KotibDesktop
{
    /// <summary>%APPDATA%\Kotib\settings.json</summary>
    public class AppSettings
    {
        public string Token { get; set; } = "";
        public string TasksDb { get; set; } = "4305a08ce5798112aa70fd33deb0e5f7";
        public string StatusDb { get; set; } = "4305a08ce57981be84bbd130f48507b0";
        public bool ShowWithStart { get; set; } = true;
        public bool AutoStart { get; set; } = true;

        private static string Dir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Kotib");
        private static string FilePath => Path.Combine(Dir, "settings.json");

        public static AppSettings Load()
        {
            try
            {
                if (File.Exists(FilePath))
                {
                    var s = JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(FilePath));
                    if (s != null) return s;
                }
            }
            catch { }
            return new AppSettings();
        }

        public void Save()
        {
            try
            {
                Directory.CreateDirectory(Dir);
                File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
            }
            catch { }
        }

        public void ApplyAutoStart()
        {
            try
            {
                using var key = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run", true);
                if (key == null) return;
                if (AutoStart) key.SetValue("KotibPanel", "\"" + Environment.ProcessPath + "\"");
                else key.DeleteValue("KotibPanel", false);
            }
            catch { }
        }
    }
}
