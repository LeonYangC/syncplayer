using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Threading.Tasks;

namespace SyncPlayer.Windows
{
    partial class MainWindow
    {
        const int FolderCacheLimit = 12;
        const int CoverCacheLimit = 128;
        readonly Dictionary<string, LibraryFolder> library = new Dictionary<string, LibraryFolder>(StringComparer.OrdinalIgnoreCase);
        readonly Dictionary<string, Image> covers = new Dictionary<string, Image>(StringComparer.OrdinalIgnoreCase);
        readonly Queue<string> coverOrder = new Queue<string>();
        readonly Queue<string> coverQueue = new Queue<string>();
        LibraryFolder displayedFolder;
        int libraryRevision, coverRevision;
        string loadingCover;

        async void Browse(string folder, bool refresh = false)
        {
            if (displayedFolder != null) RememberLibraryPosition(displayedFolder);
            int revision = ++libraryRevision;
            browseFolder = folder;
            folderPath.Text = folder;
            tips.SetToolTip(folderPath, folder);
            parentButton.Enabled = !String.Equals(folder, mediaRoot, StringComparison.OrdinalIgnoreCase);
            coverQueue.Clear();
            if (refresh) ClearLibraryCovers();

            LibraryFolder snapshot;
            library.TryGetValue(folder, out snapshot);
            if (snapshot != null) snapshot.LastUsed = revision;
            DisplayLibrary(snapshot);
            if (refresh) files.Invalidate();

            LibraryEntry[] entries;
            try { entries = await Task.Run(() => ReadFolder(folder)).ConfigureAwait(false); }
            catch (Exception error)
            {
                PostLibraryUpdate(() =>
                {
                    if (revision == libraryRevision && !closing) SetStatus(error.Message, true);
                });
                return;
            }
            PostLibraryUpdate(() => UpdateLibrary(folder, snapshot, entries, revision));
        }

        void UpdateLibrary(string folder, LibraryFolder snapshot, LibraryEntry[] entries, int revision)
        {
            if (revision != libraryRevision || closing) return;
            if (snapshot != null && SameEntries(snapshot.Entries, entries)) return;
            if (snapshot != null) RememberLibraryPosition(snapshot);

            var updated = new LibraryFolder(entries, revision)
            {
                TopIndex = snapshot == null ? 0 : snapshot.TopIndex,
                SelectedPath = snapshot == null ? null : snapshot.SelectedPath
            };
            library[folder] = updated;
            if (library.Count > FolderCacheLimit)
                library.Remove(library.OrderBy(entry => entry.Value.LastUsed).First().Key);
            DisplayLibrary(updated);
        }

        static LibraryEntry[] ReadFolder(string folder)
        {
            return new DirectoryInfo(folder).EnumerateFileSystemInfos()
                .Where(entry => entry is DirectoryInfo || TrackFiles.IsMedia(entry.Name))
                .Select(entry => new LibraryEntry(entry))
                .OrderByDescending(entry => entry.Folder)
                .ThenBy(entry => entry.Name, StringComparer.CurrentCultureIgnoreCase).ToArray();
        }

        static bool SameEntries(LibraryEntry[] previous, LibraryEntry[] current)
        {
            return previous.Length == current.Length &&
                previous.Zip(current, (a, b) => a.Path == b.Path && a.Folder == b.Folder).All(equal => equal);
        }

        void RememberLibraryPosition(LibraryFolder folder)
        {
            folder.TopIndex = Math.Max(0, files.TopIndex);
            var selected = files.SelectedItem as LibraryEntry;
            folder.SelectedPath = selected == null ? null : selected.Path;
        }

        void DisplayLibrary(LibraryFolder folder)
        {
            if (displayedFolder == folder) return;
            displayedFolder = folder;
            files.BeginUpdate();
            try
            {
                files.Items.Clear();
                if (folder == null || folder.Entries.Length == 0) return;
                files.Items.AddRange(folder.Entries);
                if (folder.SelectedPath != null)
                    files.SelectedIndex = Array.FindIndex(folder.Entries, entry => entry.Path == folder.SelectedPath);
                files.TopIndex = Math.Min(folder.TopIndex, folder.Entries.Length - 1);
            }
            finally { files.EndUpdate(); }
        }

        Image FolderCover(string path)
        {
            Image image;
            if (covers.TryGetValue(path, out image)) return image;
            if (closing || String.Equals(path, loadingCover, StringComparison.OrdinalIgnoreCase) ||
                coverQueue.Contains(path, StringComparer.OrdinalIgnoreCase)) return null;
            if (coverQueue.Count == 32) coverQueue.Dequeue();
            coverQueue.Enqueue(path);
            if (loadingCover == null) LoadLibraryCovers();
            return null;
        }

        async void LoadLibraryCovers()
        {
            if (closing || coverQueue.Count == 0) return;
            string path = loadingCover = coverQueue.Dequeue();
            int revision = coverRevision;
            Image image = null;
            try { image = await Task.Run(() => ReadCover(path)).ConfigureAwait(false); }
            catch (Exception error) { Debug.WriteLine(error.Message); }
            if (!PostLibraryUpdate(() => CompleteCover(path, image, revision)) && image != null) image.Dispose();
        }

        void CompleteCover(string path, Image image, int revision)
        {
            loadingCover = null;
            if (closing || revision != coverRevision)
            {
                if (image != null) image.Dispose();
                if (!closing) RepaintCover(path);
            }
            else
            {
                if (covers.Count == CoverCacheLimit)
                {
                    string oldest = coverOrder.Dequeue();
                    var oldImage = covers[oldest];
                    if (oldImage != null) oldImage.Dispose();
                    covers.Remove(oldest);
                }
                covers.Add(path, image);
                coverOrder.Enqueue(path);
                if (image != null) RepaintCover(path);
            }
            LoadLibraryCovers();
        }

        bool PostLibraryUpdate(Action update)
        {
            if (IsDisposed || !IsHandleCreated) return false;
            try
            {
                BeginInvoke(update);
                return true;
            }
            catch (InvalidOperationException) { return false; }
        }

        void RepaintCover(string path)
        {
            int start = Math.Max(0, files.TopIndex);
            int end = Math.Min(files.Items.Count, start + files.ClientSize.Height / files.ItemHeight + 1);
            for (int i = start; i < end; i++)
            {
                var entry = (LibraryEntry)files.Items[i];
                if (String.Equals(entry.Path, path, StringComparison.OrdinalIgnoreCase))
                    files.Invalidate(files.GetItemRectangle(i));
            }
        }

        static Image ReadCover(string folder)
        {
            var path = Directory.EnumerateFiles(folder).FirstOrDefault(file => TrackFiles.HasExtension(file, ".jpg") ||
                TrackFiles.HasExtension(file, ".jpeg") || TrackFiles.HasExtension(file, ".png"));
            if (path == null) return null;
            using (var original = Image.FromFile(path))
            {
                double scale = Math.Min(64.0 / original.Width, 64.0 / original.Height);
                return new Bitmap(original, Math.Max(1, (int)Math.Round(original.Width * scale)),
                    Math.Max(1, (int)Math.Round(original.Height * scale)));
            }
        }

        void ClearLibraryCovers()
        {
            coverRevision++;
            coverQueue.Clear();
            foreach (var image in covers.Values) if (image != null) image.Dispose();
            covers.Clear();
            coverOrder.Clear();
        }

        sealed class LibraryFolder
        {
            public readonly LibraryEntry[] Entries;
            public int LastUsed, TopIndex;
            public string SelectedPath;

            public LibraryFolder(LibraryEntry[] entries, int lastUsed)
            {
                Entries = entries;
                LastUsed = lastUsed;
            }
        }

        sealed class LibraryEntry
        {
            public readonly string Path, Name;
            public readonly bool Folder;

            public LibraryEntry(FileSystemInfo entry)
            {
                Path = entry.FullName;
                Name = entry.Name;
                Folder = entry is DirectoryInfo;
            }

            public override string ToString() { return Name; }
        }
    }
}
