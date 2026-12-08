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
        public string ExpensesDb { get; set; } = "4305a08ce57981b694eed156dba16c7b";
        public string DebtsDb { get; set; } = "4305a08ce57981d1ab47cd5881b6fde5";
        public string WorkDb { get; set; } = "4305a08ce5798111868bc196d7487f19";
        public string HabitsDb { get; set; } = "4305a08ce57981b2bd33d17bab954322";
        public string ChecksDb { get; set; } = "4305a08ce57981999401f3cf62218639";
        public string TripsDb { get; set; } = "4305a08ce5798108b44cf85dfff3379b";
        public bool OpenMainOnStart { get; set; } = false;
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
                if (AutoStart) key.SetValue("KotibPanel", "\"" + Environment.ProcessPath + "\" --autostart");
                else key.DeleteValue("KotibPanel", false);
            }
            catch { }
        }
    }
}
