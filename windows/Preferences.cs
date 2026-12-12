using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;

namespace SyncPlayer.Windows
{
    sealed class Preferences
    {
        readonly string storagePath;
        public string MediaFolder { get; set; }
        public List<string> ScriptFolders { get; set; }
        public List<string> History { get; set; }
        public int Strength { get; set; }
        public int Offset { get; set; }
        public int PollInterval { get; set; }
        public int Volume { get; set; }
        public bool AutoAdvance { get; set; }
        public bool LibraryVisible { get; set; }
        public bool ConnectionVisible { get; set; }
        public bool Floating { get; set; }
        public bool ClickThrough { get; set; }
        public int SubtitleSize { get; set; }
        public int SubtitleBackground { get; set; }
        public int? OverlayX { get; set; }
        public int? OverlayY { get; set; }

        public Preferences() : this(DefaultPath) { }

        internal Preferences(string path)
        {
            storagePath = path;
            ScriptFolders = new List<string>();
            History = new List<string>();
            Strength = 100;
            PollInterval = 25;
            Volume = 80;
            AutoAdvance = true;
            LibraryVisible = true;
            ConnectionVisible = true;
            SubtitleSize = 24;
            SubtitleBackground = 35;
        }

        static string DefaultPath
        {
            get
            {
                return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "SyncPlayer", "windows-settings.json");
            }
        }

        public static Preferences Load()
        {
            try
            {
                var preferences = Json.Serializer().Deserialize<Preferences>(File.ReadAllText(DefaultPath));
                if (preferences == null) return new Preferences();
                preferences.History = (preferences.History ?? new List<string>()).Where(s => !String.IsNullOrWhiteSpace(s)).Take(3).ToList();
                preferences.ScriptFolders = (preferences.ScriptFolders ?? new List<string>()).Where(s => !String.IsNullOrWhiteSpace(s)).ToList();
                preferences.Strength = (int)TrackFiles.Clamp(preferences.Strength, 0, 200);
                preferences.Offset = (int)TrackFiles.Clamp(preferences.Offset, -5000, 5000);
                preferences.PollInterval = (int)TrackFiles.Clamp(preferences.PollInterval, 15, 100);
                preferences.Volume = (int)TrackFiles.Clamp(preferences.Volume, 0, 100);
                preferences.SubtitleSize = (int)TrackFiles.Clamp(preferences.SubtitleSize, 14, 48);
                preferences.SubtitleBackground = (int)TrackFiles.Clamp(preferences.SubtitleBackground, 0, 100);
                return preferences;
            }
            catch (IOException) { return new Preferences(); }
            catch (UnauthorizedAccessException) { return new Preferences(); }
            catch (ArgumentException) { return new Preferences(); }
            catch (InvalidOperationException) { return new Preferences(); }
        }

        public void Save()
        {
            string directory = Path.GetDirectoryName(storagePath);
            Directory.CreateDirectory(directory);
            var temporary = Path.Combine(directory, Guid.NewGuid() + ".tmp");
            try
            {
                File.WriteAllText(temporary, Json.Serializer().Serialize(this), new UTF8Encoding(false));
                if (File.Exists(storagePath)) File.Replace(temporary, storagePath, null);
                else File.Move(temporary, storagePath);
            }
            finally { if (File.Exists(temporary)) File.Delete(temporary); }
        }

        public void RememberUrl(string url)
        {
            History = new[] { url }.Concat(History.Where(h => h != url)).Take(3).ToList();
        }
    }
}
