using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace SyncPlayer.Windows
{
    partial class MainWindow : Form
    {
        enum Companion { Funscript, Csv, Subtitle }

        readonly Preferences settings;
        readonly SyncOutput sync;
        readonly Timer poll;
        readonly Stopwatch wall = Stopwatch.StartNew();
        readonly int[] companionRevision = new int[3];
        readonly string[] companionPaths = new string[3];
        readonly HashSet<string> subtitleCopies = new HashSet<string>();
        readonly Track[][] scriptTracks = { new Track[0], new Track[0] };
        Track[] tracks = new Track[0];
        Track[] sendingTracks = new Track[0];
        MediaPlayer player;
        Subtitles subtitles;
        SubtitleOverlay overlay;
        string normalizedSubtitle;
        string mediaRoot, browseFolder, mediaPath, nativeMediaPath;
        Task nativeOperation = Task.FromResult(0);
        int nativeRevision;
        int mediaRevision;
        bool scrubbing, wantPlayback, wasAdvancing, handledEnd, mediaLoading, closing, allowClose;
        long displayTime, exactTime = -1, sampledAt, nextPaint, nextEndpoint, muteUntil;
        long? restoringAt, seekingTo;
        long seekDeadline;
        string audioEndpoint;
        public string[] StartupFiles { get; set; }

        bool NativeBusy { get { return !nativeOperation.IsCompleted; } }
        long MediaDuration { get { return player == null || NativeBusy || mediaLoading ? 0 : player.Duration; } }

        void StartWindow()
        {
            try { player = new MediaPlayer(video.Handle); }
            catch (Exception error)
            {
                mediaHint.Text = "媒体播放需要 VLC 3（64 位）";
                SetStatus(error.Message, true);
            }
            if (Directory.Exists(settings.MediaFolder))
            {
                mediaRoot = settings.MediaFolder;
                Browse(mediaRoot);
            }
            poll.Start();
            if (StartupFiles != null && StartupFiles.Length > 0) DropFiles(StartupFiles);
        }

        void ChooseFolder()
        {
            using (var chooser = new FolderBrowserDialog
            {
                Description = "选择媒体文件夹", SelectedPath = browseFolder ?? "", ShowNewFolderButton = false
            })
                if (chooser.ShowDialog(this) == DialogResult.OK) SetRoot(chooser.SelectedPath);
        }

        void SetRoot(string path)
        {
            mediaRoot = path;
            settings.MediaFolder = path;
            SavePreferences();
            Browse(path);
        }

        void ChooseMedia()
        {
            using (var chooser = new OpenFileDialog
            {
                Filter = "媒体文件|*.mp3;*.wav;*.mp4;*.mkv;*.avi;*.mov;*.flac;*.aac;*.ogg;*.webm;*.m4a;*.3gp|所有文件|*.*",
                InitialDirectory = browseFolder ?? ""
            })
                if (chooser.ShowDialog(this) == DialogResult.OK) OpenExternalMedia(chooser.FileName, null);
        }

        void OpenExternalMedia(string path, IDictionary<Companion, string> companions)
        {
            if (!String.Equals(Path.GetDirectoryName(path), browseFolder, StringComparison.OrdinalIgnoreCase))
                SetRoot(Path.GetDirectoryName(path));
            OpenMedia(path, companions);
        }

        static string[] LibraryMedia(string folder)
        {
            return Directory.GetFiles(folder).Where(TrackFiles.IsMedia).OrderBy(Path.GetFileName, StringComparer.CurrentCultureIgnoreCase).ToArray();
        }

        void BrowseParent()
        {
            if (browseFolder == null || String.Equals(browseFolder, mediaRoot, StringComparison.OrdinalIgnoreCase)) return;
            var parent = Directory.GetParent(browseFolder);
            if (parent != null) Browse(parent.FullName);
        }

        void OpenLibrarySelection()
        {
            var item = files.SelectedItem as LibraryEntry;
            if (item == null) return;
            if (item.Folder) Browse(item.Path);
            else OpenMedia(item.Path, null);
        }

        void DropFiles(string[] paths)
        {
            if (paths == null || paths.Length == 0) return;
            string folder = paths.FirstOrDefault(Directory.Exists);
            string media = paths.FirstOrDefault(p => File.Exists(p) && TrackFiles.IsMedia(p));
            var companions = new Dictionary<Companion, string>();
            foreach (Companion item in Enum.GetValues(typeof(Companion)))
            {
                var path = paths.FirstOrDefault(p => File.Exists(p) && IsCompanion(item, p));
                if (path != null) companions.Add(item, path);
            }
            if (media != null) OpenExternalMedia(media, companions);
            else
            {
                if (folder != null) SetRoot(folder);
                foreach (var file in companions) LoadManual(file.Key, file.Value);
            }
        }

        async void OpenMedia(string path, IDictionary<Companion, string> explicitFiles)
        {
            int revision = ++mediaRevision;
            ResetPlayback();
            Task stopping = QueueNative(p => p.Clear());
            mediaPath = path;
            nativeMediaPath = null;
            mediaLoading = true;
            mediaTitle.Text = Path.GetFileName(path);
            tips.SetToolTip(mediaTitle, path);
            mediaHint.Text = "正在载入媒体";
            mediaHint.Visible = true;
            audioSurface.Visible = false;
            audioCaption.Text = "";
            files.Invalidate();
            handledEnd = false;
            foreach (Companion kind in Enum.GetValues(typeof(Companion))) ClearAsset(kind);
            UpdateTracks();
            try
            {
                await Task.WhenAll(stopping, Match(revision, explicitFiles, false));
                if (revision != mediaRevision || closing) return;
                if (player == null)
                {
                    mediaHint.Text = "媒体播放需要 VLC 3（64 位）";
                    return;
                }
                await StartNative(0, true);
            }
            catch (Exception error)
            {
                if (revision == mediaRevision && !closing) SetStatus(error.Message, true);
            }
            finally { if (revision == mediaRevision) mediaLoading = false; }
        }

        async Task Match(int revision, IDictionary<Companion, string> explicitFiles, bool reloadSubtitle)
        {
            var snapshots = (int[])companionRevision.Clone();
            var path = mediaPath;
            var roots = settings.ScriptFolders.ToArray();
            var matches = await Task.Run(() =>
            {
                var mediaFiles = FilesIn(Path.GetDirectoryName(path));
                var candidates = mediaFiles.Concat(roots.SelectMany(FilesIn)).Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
                var csv = MediaMatching.Script(path, candidates, ".csv");
                var fun = MediaMatching.Script(path, candidates, ".funscript");
                var sub = MediaMatching.Subtitle(path, mediaFiles);
                var names = new[] { fun, csv, sub };
                if (explicitFiles != null)
                    foreach (var item in explicitFiles) names[(int)item.Key] = item.Value;
                return names.Select((name, index) => ReadCompanion((Companion)index, name)).ToArray();
            });

            if (revision != mediaRevision || closing) return;
            for (int i = 0; i < matches.Length; i++)
            {
                if (snapshots[i] == companionRevision[i]) ApplyCompanion((Companion)i, matches[i], reloadSubtitle);
            }
            UpdateTracks();
        }

        async void Rematch()
        {
            if (mediaPath == null) return;
            foreach (Companion item in Enum.GetValues(typeof(Companion))) companionRevision[(int)item]++;
            try { await Match(mediaRevision, null, true); }
            catch (Exception error) { if (!closing) SetStatus(error.Message, true); }
        }

        static string[] FilesIn(string folder)
        {
            try { return Directory.GetFiles(folder).OrderBy(Path.GetFileName, StringComparer.OrdinalIgnoreCase).ToArray(); }
            catch (IOException) { return new string[0]; }
            catch (UnauthorizedAccessException) { return new string[0]; }
        }

        static bool IsCompanion(Companion kind, string path)
        {
            return kind == Companion.Subtitle ? TrackFiles.IsSubtitle(path) : TrackFiles.HasExtension(path, kind == Companion.Csv ? ".csv" : ".funscript");
        }

        void PickCompanion(Companion kind)
        {
            string directory = mediaPath == null ? browseFolder : Path.GetDirectoryName(mediaPath);
            string title = kind == Companion.Csv ? "CSV" : kind == Companion.Funscript ? "Funscript" : "字幕";
            using (var picker = new OpenFileDialog
            {
                Title = "选择" + title, InitialDirectory = directory ?? "",
                Filter = kind == Companion.Csv ? "CSV|*.csv" : kind == Companion.Funscript ? "Funscript|*.funscript" : "字幕|*.srt;*.vtt;*.ass;*.ssa"
            })
                if (picker.ShowDialog(this) == DialogResult.OK) LoadManual(kind, picker.FileName);
        }

        async void LoadManual(Companion kind, string path)
        {
            int revision = ++companionRevision[(int)kind];
            var result = await Task.Run(() => ReadCompanion(kind, path));
            if (closing || revision != companionRevision[(int)kind]) return;
            ApplyCompanion(kind, result, true);
            if (kind != Companion.Subtitle) UpdateTracks();
        }

        static CompanionData ReadCompanion(Companion kind, string path)
        {
            var asset = new CompanionData { Path = path };
            if (path == null) return asset;
            try
            {
                if (kind != Companion.Subtitle) asset.Tracks = TrackFiles.Load(path);
                else
                {
                    asset.Text = TrackFiles.ReadText(path);
                    bool ass = TrackFiles.HasExtension(path, ".ass") || TrackFiles.HasExtension(path, ".ssa");
                    asset.Subtitles = Subtitles.Parse(asset.Text, ass);
                }
            }
            catch (Exception error) { asset.Error = Path.GetFileName(path) + " · " + error.Message; }
            return asset;
        }

        void ApplyCompanion(Companion kind, CompanionData asset, bool reloadSubtitle)
        {
            if (asset.Error != null)
            {
                SetStatus(asset.Error, true);
                return;
            }

            try
            {
                int index = (int)kind;
                if (kind == Companion.Subtitle)
                {
                    if (asset.Path == null && companionPaths[index] == null) return;
                    normalizedSubtitle = asset.Text == null ? asset.Path : Subtitles.PrepareVtt(asset.Text, asset.Path);
                    if (normalizedSubtitle != null && normalizedSubtitle != asset.Path) subtitleCopies.Add(normalizedSubtitle);
                    subtitles = asset.Subtitles;
                }
                else scriptTracks[index] = asset.Tracks ?? new Track[0];
                companionPaths[index] = asset.Path;
                SetAssetLabel(kind);
                if (kind == Companion.Subtitle && reloadSubtitle) ReloadSubtitle();
            }
            catch (Exception error) { SetStatus(error.Message, true); }
        }

        void ClearCompanion(Companion kind)
        {
            companionRevision[(int)kind]++;
            ApplyCompanion(kind, new CompanionData(), true);
            if (kind != Companion.Subtitle) UpdateTracks();
        }

        void ClearAsset(Companion kind)
        {
            int index = (int)kind;
            companionRevision[index]++;
            if (kind == Companion.Subtitle)
            {
                normalizedSubtitle = null;
                subtitles = null;
            }
            else scriptTracks[index] = new Track[0];
            companionPaths[index] = null;
            SetAssetLabel(kind);
        }

        static void DeleteTemporarySubtitle(string path)
        {
            try { File.Delete(path); }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }

        void SetAssetLabel(Companion kind)
        {
            var label = kind == Companion.Csv ? csvName : kind == Companion.Funscript ? funscriptName : subtitleName;
            string path = companionPaths[(int)kind];
            label.Text = path == null ? "未载入" : Path.GetFileName(path);
            tips.SetToolTip(label, path);
        }

        void UpdateTracks()
        {
            sync.Suspend();
            tracks = scriptTracks.SelectMany(x => x).ToArray();
            sendingTracks = scriptTracks[1].Length == 1 ? tracks.Concat(new[]
            {
                new Track(Lane.CsvRight, scriptTracks[1][0].Points)
            }).ToArray() : tracks;
            timeline.ShowTracks(tracks, displayTime + settings.Offset, MediaDuration);
            UpdateScriptPauseButtons();
            UpdateOutputControls();
        }

        void ToggleScriptPause(Lane lane)
        {
            sync.TogglePause(lane, routes.Values);
            UpdateScriptPauseButtons();
        }

        void UpdateScriptPauseButtons()
        {
            SetScriptPauseButton(funscriptPause, Lane.Funscript, "Funscript", scriptTracks[0].Length > 0);
            SetScriptPauseButton(csvPause, Lane.CsvLeft, "CSV", scriptTracks[1].Length > 0);
        }

        void SetScriptPauseButton(Button button, Lane lane, string title, bool loaded)
        {
            bool paused = sync.IsPaused(lane);
            button.Text = paused ? "继续" : "暂停";
            button.AccessibleName = button.Text + " " + title;
            button.Enabled = loaded;
        }

        // Keep the video window and its message loop alive while LibVLC releases or replaces
        // the input. Queued operations that have been superseded can skip the native call.
        Task QueueNative(Action<MediaPlayer> action)
        {
            if (player == null) return nativeOperation;
            playButton.Enabled = false;
            SetSeekAvailable(false);
            return nativeOperation = RunNative(nativeOperation, ++nativeRevision, player, action);
        }

        async Task RunNative(Task previous, int request, MediaPlayer current, Action<MediaPlayer> action)
        {
            try { await previous; }
            catch (Exception) { } // The caller of the earlier operation handles its error.
            if (request == nativeRevision) await Task.Run(() => action(current));
        }

        async Task StartNative(long time, bool play)
        {
            if (player == null || mediaPath == null || closing) return;
            var stoppingOutput = sync.Suspend();
            ResetClock();
            restoringAt = time > 0 ? (long?)time : null;
            seekingTo = null;
            seekDeadline = wall.ElapsedMilliseconds + 5000;
            muteUntil = 0;
            wantPlayback = play;
            handledEnd = false;
            displayTime = time;
            string path = nativeMediaPath = mediaPath;
            string subtitle = normalizedSubtitle;
            int initialVolume = time == 0 ? settings.Volume : 0;
            var change = QueueNative(p =>
            {
                p.Load(path, subtitle);
                p.SetVolume(initialVolume);
                if (play || time > 0) p.Play();
            });
            try { await change; }
            catch
            {
                if (change != nativeOperation || closing) return;
                wantPlayback = false;
                restoringAt = null;
                throw;
            }
            if (change != nativeOperation || closing) return;
            seekDeadline = wall.ElapsedMilliseconds + 5000;
            if (time == 0 && initialVolume != settings.Volume) player.SetVolume(settings.Volume);
            await stoppingOutput;
        }

        async void ReloadSubtitle()
        {
            if (mediaPath == null || nativeMediaPath != mediaPath || closing || audioSurface.Visible && !NativeBusy) return;
            try { await StartNative(displayTime, wantPlayback); }
            catch (Exception error) { if (!closing) SetStatus(error.Message, true); }
        }

        async void TogglePlay()
        {
            if (player == null || mediaPath == null || mediaLoading || NativeBusy || closing) return;
            try
            {
                if (wantPlayback)
                {
                    wantPlayback = false;
                    player.Pause();
                    playButton.Text = "播放";
                    await sync.Suspend();
                }
                else if (player.State == PlaybackState.Paused || player.State == PlaybackState.Playing || player.State == PlaybackState.Buffering)
                {
                    wantPlayback = true;
                    ResetClock();
                    player.Play();
                }
                else await StartNative(0, true);
                if (!closing) playButton.Text = wantPlayback ? "暂停" : "播放";
            }
            catch (Exception error) { if (!closing) SetStatus(error.Message, true); }
        }

        async void StopPlayback()
        {
            if (closing) return;
            if (mediaLoading)
            {
                ++mediaRevision;
                mediaLoading = false;
            }
            ResetPlayback();
            try { await QueueNative(p => p.Stop()); }
            catch (Exception error) { if (!closing) SetStatus(error.Message, true); }
        }

        void ResetPlayback()
        {
            wantPlayback = false;
            handledEnd = true;
            restoringAt = null;
            seekingTo = null;
            displayTime = 0;
            muteUntil = 0;
            ResetClock();
            sync.Suspend();
            playButton.Text = "播放";
            audioCaption.Text = "";
            if (overlay != null) overlay.Hide();
            WindowsPlayback.KeepScreenOn(false);
        }

        long SeekSliderTime() { return (long)(MediaDuration * (seek.Value / (double)seek.Maximum)); }
        void ApplySeekSlider() { SeekTo(SeekSliderTime()); }
        void SeekBy(long delta) { SeekTo((seekingTo ?? displayTime) + delta); }

        void SeekTo(long target)
        {
            long length = MediaDuration;
            if (player == null || NativeBusy || mediaLoading || closing || !player.CanSeek || length == 0) return;
            target = Math.Max(0, Math.Min(target, length));
            sync.Suspend();
            ResetClock();
            seekingTo = target;
            seekDeadline = wall.ElapsedMilliseconds + 500;
            displayTime = target;
            player.Seek(target);
            RefreshProgress(length);
        }

        void ResetClock()
        {
            exactTime = -1;
            wasAdvancing = false;
            audioEndpoint = null;
            nextEndpoint = 0;
        }

        void SetVolume(int value)
        {
            settings.Volume = value;
            if (player != null && !NativeBusy && !closing && !restoringAt.HasValue && muteUntil == 0) player.SetVolume(value);
        }

        void Poll()
        {
            if (player == null || NativeBusy || mediaLoading || closing) return;
            var state = player.State;
            long now = wall.ElapsedMilliseconds;
            long length = MediaDuration;
            long raw = player.Position;
            if (restoringAt.HasValue && (player.CanSeek || now >= seekDeadline))
            {
                var target = restoringAt.Value;
                restoringAt = null;
                SeekTo(target);
                if (!wantPlayback) player.Pause();
                muteUntil = now + 300;
            }
            if (muteUntil > 0 && now >= muteUntil)
            {
                muteUntil = 0;
                player.SetVolume(settings.Volume);
            }
            if (seekingTo.HasValue && (Math.Abs(raw - seekingTo.Value) <= 150 || now >= seekDeadline)) seekingTo = null;
            if (raw != exactTime) { exactTime = raw; sampledAt = now; }
            bool advancing = wantPlayback && state == PlaybackState.Playing && player.IsPlaying && now - sampledAt < 550 &&
                !restoringAt.HasValue && !seekingTo.HasValue && !scrubbing;
            if (advancing && CheckAudioEndpoint(now)) advancing = false;
            if (wasAdvancing && !advancing) sync.Suspend();
            wasAdvancing = advancing;
            WindowsPlayback.KeepScreenOn(advancing);

            if (!restoringAt.HasValue && !seekingTo.HasValue)
            {
                displayTime = advancing ? Math.Max(displayTime, raw + Math.Min(280, now - sampledAt)) : raw;
                if (state == PlaybackState.Ended && length > 0) displayTime = length;
                else if (length > 0) displayTime = Math.Min(displayTime, length);
            }

            if (advancing) sync.Tick(sendingTracks, routes, displayTime + settings.Offset, settings.Strength / 100.0);
            if (now >= nextPaint)
            {
                nextPaint = now + 100;
                UpdatePlaybackUi(state, length);
            }
            if (state == PlaybackState.Ended && !handledEnd)
            {
                handledEnd = true;
                wantPlayback = false;
                sync.Suspend();
                if (settings.AutoAdvance) Advance();
            }
            if (state == PlaybackState.Error && !handledEnd)
            {
                handledEnd = true;
                wantPlayback = false;
                sync.Suspend();
                SetStatus("无法播放该媒体。", true);
            }
        }

        void UpdatePlaybackUi(PlaybackState state, long length)
        {
            playButton.Text = wantPlayback ? "暂停" : "播放";
            playButton.Enabled = mediaPath != null && !mediaLoading;
            SetSeekAvailable(player.CanSeek && length > 0);
            if (!scrubbing) RefreshProgress(length);
            bool showingHint = mediaLoading || state == PlaybackState.Empty || state == PlaybackState.Error || mediaPath == null;
            mediaHint.Visible = showingHint;
            mediaHint.Text = mediaLoading ? "正在载入媒体" :
                state == PlaybackState.Error ? "播放失败" : mediaPath == null ? "打开媒体，或将文件拖到窗口" : "准备播放";
            bool presenting = !showingHint && (state == PlaybackState.Playing || state == PlaybackState.Paused);
            string caption = presenting && subtitles != null ? subtitles.TextAt(displayTime) : "";
            audioSurface.Visible = !showingHint && (presenting ? TrackFiles.IsAudioOnly(mediaPath) || !player.HasVideoOutput : audioSurface.Visible);
            audioCaption.Text = audioSurface.Visible ? caption : "";
            string subtitlePath = companionPaths[(int)Companion.Subtitle];
            if (settings.Floating && presenting && (TrackFiles.HasExtension(subtitlePath, ".srt") || TrackFiles.HasExtension(subtitlePath, ".vtt")))
            {
                if (overlay == null && caption.Length > 0)
                {
                    System.Drawing.Point? location = settings.OverlayX.HasValue && settings.OverlayY.HasValue
                        ? (System.Drawing.Point?)new System.Drawing.Point(settings.OverlayX.Value, settings.OverlayY.Value) : null;
                    overlay = new SubtitleOverlay(location);
                    overlay.Dragged += p => { settings.OverlayX = p.X; settings.OverlayY = p.Y; SavePreferences(); };
                }
                if (overlay != null) overlay.Display(caption, settings);
            }
            else if (overlay != null && overlay.Visible) overlay.Hide();
        }

        void SetSeekAvailable(bool available)
        {
            if (!available && seek.Capture) seek.Capture = false;
            seek.Enabled = available;
            backButton.Enabled = available;
            forwardButton.Enabled = available;
        }

        void RefreshProgress(long length)
        {
            seek.Value = length > 0 ? (int)TrackFiles.Clamp(displayTime / (double)length * seek.Maximum, 0, seek.Maximum) : 0;
            clockText.Text = Style.Time(displayTime) + " / " + Style.Time(length);
            timeline.ShowTracks(tracks, displayTime + settings.Offset, length);
        }

        bool CheckAudioEndpoint(long now)
        {
            if (now < nextEndpoint) return false;
            nextEndpoint = now + 500;
            string current = WindowsPlayback.AudioEndpoint();
            if (current == null) return false;
            bool changed = audioEndpoint != null && audioEndpoint != current;
            audioEndpoint = current;
            if (!changed) return false;
            wantPlayback = false;
            player.Pause();
            sync.Suspend();
            SetStatus("音频输出已变化，播放已暂停。");
            return true;
        }

        async void Advance()
        {
            var path = mediaPath;
            int revision = mediaRevision;
            try
            {
                var queue = await Task.Run(() => LibraryMedia(Path.GetDirectoryName(path)));
                if (closing || revision != mediaRevision || !handledEnd || wantPlayback) return;
                int index = Array.FindIndex(queue, f => String.Equals(f, path, StringComparison.OrdinalIgnoreCase));
                if (index >= 0 && index < queue.Length - 1) OpenMedia(queue[index + 1], null);
            }
            catch (Exception error) { if (!closing) SetStatus(error.Message, true); }
        }

        void ShowSettings()
        {
            using (var dialog = new SettingsWindow(settings))
            {
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                sync.Suspend();
                poll.Interval = settings.PollInterval;
                SavePreferences();
            }
        }

        void SavePreferences()
        {
            try { settings.Save(); }
            catch (Exception error) { SetStatus("无法保存设置。 " + error.Message, true); }
        }

        protected override bool ProcessCmdKey(ref System.Windows.Forms.Message msg, Keys key)
        {
            if (key == (Keys.Control | Keys.O)) { ChooseMedia(); return true; }
            if (key == (Keys.Control | Keys.L)) { ChooseFolder(); return true; }
            if (key == Keys.Space && !url.ContainsFocus && !files.ContainsFocus && !deviceList.ContainsFocus &&
                !selectors.Values.Any(c => c.ContainsFocus) && !seek.ContainsFocus && !volume.ContainsFocus && !(ActiveControl is Button))
            { TogglePlay(); return true; }
            return base.ProcessCmdKey(ref msg, key);
        }

        async void ClosingWindow(object sender, FormClosingEventArgs e)
        {
            if (allowClose) return;
            e.Cancel = true;
            if (closing) return;
            closing = true;
            poll.Stop();
            ++mediaRevision;
            ++libraryRevision;
            ResetPlayback();
            Hide();
            try { await Task.WhenAll(QueueNative(p => p.Dispose()), CloseConnection()); }
            catch (Exception error) { Debug.WriteLine(error); }
            player = null;
            SavePreferences();
            await Task.Yield();
            allowClose = true;
            Close();
        }

        void ReleaseResources()
        {
            if (overlay != null) overlay.Dispose();
            ClearLibraryCovers();
            foreach (var path in subtitleCopies) DeleteTemporarySubtitle(path);
            poll.Dispose();
            tips.Dispose();
        }

        sealed class CompanionData
        {
            public string Path, Text, Error;
            public Track[] Tracks;
            public Subtitles Subtitles;
        }

    }
}
