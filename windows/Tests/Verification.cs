using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace SyncPlayer.Windows
{
    static class Verification
    {
        [STAThread]
        public static int Main()
        {
            try
            {
                Application.SetUnhandledExceptionMode(UnhandledExceptionMode.ThrowException);
                VerifyTracks();
                VerifyScheduler();
                foreach (int version in new[] { 4, 3, 2 }) VerifyWebSocket(version).GetAwaiter().GetResult();
                VerifyMedia();
                Console.WriteLine("Passed: script formats, matching, scheduling, WebSocket routing (V4/V3/V2) and subtitles.");
                return 0;
            }
            catch (Exception error) { Console.Error.WriteLine(error); return 1; }
        }

        static void VerifyTracks()
        {
            var fun = TrackFiles.Parse(@"{""inverted"":true,""range"":80,""actions"":[{""at"":500,""pos"":0},{""at"":0,""pos"":100},{""at"":500,""pos"":100}]}", true)[0];
            Check(fun.Points.Length == 2 && fun.End == 500 && fun.IndexAt(-1) == -1, "Funscript timestamps, ordering and duplicates");
            Near(fun.Points[0].Value, .1, "Funscript inversion and range");
            Near(fun.Points[1].Value, .9, "Funscript inversion and range (last)");
            Near(fun.PositionAt(250, 0), .5, "Funscript interpolation");

            var dual = TrackFiles.Parse("time,leftDirection,leftStrength,rightDirection,rightStrength\n3196,1,40,0,0\n3201,0,40,1,1", false);
            Check(dual.Length == 2 && dual[1].Points[0].At == 319600 && dual[1].Points[1].Clockwise &&
                !dual[0].Points[1].Clockwise, "dual rotation tracking");
            Near(dual[1].Points[1].Value, .01, "independent right rotation strength");
            var quiet = TrackFiles.Parse("20,1,0,0,0\n21,0,1,0,0", false);
            Check(quiet.Length == 2 && quiet[0].End == 2100, "quiet dual CSV remains dual");
            try
            {
                TrackFiles.Parse("20,1,0,2,10\n21,0,1,0,0", false);
                throw new InvalidOperationException("Invalid rotation direction must be reported.");
            }
            catch (FormatException error) { Check(error.Message.Contains("第 1 行"), "malformed row keeps its line number"); }
            var single = TrackFiles.Parse("3539,0,20\n3657,1,40", false);
            Check(single.Length == 1 && single[0].Points[0].At == 353900 && !single[0].Points[0].Clockwise, "legacy U.F.O. CSV");
            var normalized = TrackFiles.Parse("seconds;value\n0.5;0.4\n2;0.8", false)[0];
            Near(normalized.Points[0].Value, .4, "normalized strength");
            Check(normalized.Points[0].At == 500, "decimal seconds");
            Check(TrackFiles.Parse("timestamp_ms\tposition\n5000\t78", false)[0].End == 5000, "milliseconds and tab delimiter");
            Check(MediaMatching.Script("节目.mp4", new[] { "节目 (UFOTW).csv", "节目UFO.csv", "节目.csv" }, ".csv") == "节目.csv", "CSV exact priority");
            Check(MediaMatching.Script("节目.mp4", new[] { "节目【UFOTW】_緩和.csv", "无关.csv" }, ".csv") == "节目【UFOTW】_緩和.csv", "CSV fuzzy match");
            Check(MediaMatching.Script("节目.mp4", new[] { "节目.MP4.FUNSCRIPT", "节目.CSV" }, ".funscript") == "节目.MP4.FUNSCRIPT", "Funscript match");
            Check(MediaMatching.Subtitle("节目.mp3", new[] { "其他.srt", "节目.mp3.vtt" }) == "节目.mp3.vtt", "compound subtitle name");
            var subs = Subtitles.Parse("WebVTT\n\nNOTE local\n00:00.000 --> 00:01.000\nignore\n\n00:00.200 --> 00:00.900\n<b>第一句</b>\n\n00:00.500 --> 00:01.000\n&amp;");
            Check(subs.TextAt(600) == "第一句\n&" && subs.TextAt(1100) == "", "VTT cues and overlap");
            var ass = Subtitles.Parse("[Events]\nFormat: Layer, Start, End, Style, Text\n" +
                @"Dialogue: 0,0:00:00.20,0:00:01.00,Default,{\i1}第一句, 第二句\N下一行", true);
            Check(ass.TextAt(600) == "第一句, 第二句\n下一行" && ass.TextAt(1000) == "", "ASS/SSA plain text and cue timing");
        }

        static void VerifyScheduler()
        {
            var lanes = TrackFiles.Parse("0,0,25,1,80\n5,1,50,0,10\n10,1,0,0,0", false);
            var scheduler = new Scheduler();
            var left = new Output { Type = "Rotate", Device = 7, Feature = 2, Min = -100, Max = 100 };
            var right = new Output { Type = "RotateCmd", Device = 9, Feature = 1 };
            var v4 = scheduler.Update(lanes[0], left, 0, 2);
            var v3 = scheduler.Update(lanes[1], right, 0, 2);
            Check(v4.Name == "OutputCmd" && v4.Body["FeatureIndex"].Equals(2) &&
                Encoded(v4).Contains("\"Value\":-50"), "V4 signed rotation and scaling");
            Check(Encoded(v3).Contains("\"Speed\":1") && Encoded(v3).Contains("\"Clockwise\":true"), "legacy clamped speed and direction");
            Check(scheduler.Update(lanes[1], right, 20, 2) == null, "rotation deduplication");
            Check(Encoded(scheduler.Update(lanes[1], right, 510, 1)).Contains("\"Clockwise\":false"), "second channel direction changes");
            Check(Encoded(scheduler.Update(lanes[1], right, 2100, 1)).Contains("\"Speed\":0"), "rotation stops when lane ends");

            var track = TrackFiles.Parse(@"{""actions"":[{""at"":0,""pos"":20},{""at"":1000,""pos"":80}]}", true)[0];
            var position = new Output { Type = "HwPositionWithDuration", Device = 8, Feature = 4, Min = -50, Max = 50, MinDuration = 5, MaxDuration = 400 };
            var first = scheduler.Update(track, position, 0, 1);
            var next = scheduler.Update(track, position, 50, 1);
            Check(Encoded(first).Contains("\"Value\":-30") && Encoded(next).Contains("\"Duration\":400"), "position range and duration");
            Check(scheduler.Update(track, position, 100, 1) == null, "timed movement stays in flight");
            scheduler.Reset();
            Check(scheduler.Update(track, position, 600, 1).Body["FeatureIndex"].Equals(4), "seek restarts position output");
            Check(Buttplug.Stop(4, new[] { left, position }).Count() == 2, "per-feature V4 stop");
            Check(Buttplug.Stop(3, new[] { right, right }).Count() == 1, "legacy per-device stop deduplication");
            var shared = new HashSet<int> { right.Device, position.Device };
            Check(!Buttplug.StopScript(3, new[] { position }, shared).Any(), "a shared legacy device can finish an outstanding position segment independently");
            Check(Encoded(Buttplug.StopScript(3, new[] { right }, shared).Single()).Contains("\"Speed\":0"),
                "legacy rotation on a shared device stops by motor, without a device-wide stop");
        }

        static string Encoded(Message message) { return Json.Serializer().Serialize(message.Frame(1)); }

        static async Task VerifyWebSocket(int version)
        {
            using (var server = new LoopbackServer(version))
            using (var session = await IntifaceSession.Connect(server.Address).ConfigureAwait(false))
            {
                Check(session.Version == version, "protocol negotiation V" + version);
                var devices = session.Devices;
                Check(devices.Length == 2 && devices[0].Outputs.Length == 1 && devices[1].Outputs.Length == 2, "device capabilities V" + version);
                var reached = new TaskCompletionSource<bool>();
                session.ScanFinished += s => reached.TrySetResult(true);
                await session.Scan(true).ConfigureAwait(false);
                Check(await Task.WhenAny(reached.Task, Task.Delay(1500)).ConfigureAwait(false) == reached.Task, "scan completion");

                Output position = devices[0].Outputs[0], left = devices[1].Outputs[0], right = devices[1].Outputs[1];
                var simultaneous = new[]
                {
                    Buttplug.Position(position, .75, 500), Buttplug.Rotate(left, .5, false), Buttplug.Rotate(right, .25, true)
                };
                await session.Send(Buttplug.Batch(simultaneous)).ConfigureAwait(false);
                await session.Send(Buttplug.Stop(version, new[] { position, left, right })).ConfigureAwait(false);
                var routed = server.Frames.Single(frame => frame.Any(m => m.Name == (version == 4 ? "OutputCmd" : "LinearCmd")));
                Check(routed.Length == (version == 4 ? 3 : 2), "parallel scripts in one V" + version + " command batch");
                Check(routed.Any(m => Json.Int(Json.Get(m.Body, "DeviceIndex")) == 2) &&
                    routed.Any(m => Json.Int(Json.Get(m.Body, "DeviceIndex")) == 7), "separate position and rotation device channels");
                if (version == 4)
                {
                    Check(routed.Select(m => Json.Int(Json.Get(m.Body, "FeatureIndex"))).SequenceEqual(new[] { 4, 6, 8 }),
                        "V4 feature indices and both CSV channels");
                    Check(server.Frames.Any(frame => frame.Length == 3 && frame.All(m => m.Name == "StopCmd")), "three distinct V4 feature stops");
                }
                else
                {
                    var rotations = routed.Single(m => m.Name == "RotateCmd");
                    Check(Json.Array(Json.Get(rotations.Body, "Rotations")).Length == 2, "both legacy rotation channels");
                    Check(server.Frames.Any(frame => frame.Length == 2 && frame.All(m => m.Name == "StopDeviceCmd")), "legacy device stops");
                }
                await Task.Delay(290).ConfigureAwait(false);
                Check(server.Frames.Any(frame => frame.Any(m => m.Name == "Ping")), "Buttplug Ping/Ok");
                await session.Disconnect().ConfigureAwait(false);
            }
        }

        static void VerifyMedia()
        {
            if (!File.Exists(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "vlc", "libvlc.dll")) &&
                !Directory.Exists(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "VideoLAN", "VLC")))
            {
                Console.WriteLine("Skipped VLC smoke test (place 64-bit VLC in build/windows/vlc).");
                return;
            }

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            VerifyTimeline();
            var folder = AppDomain.CurrentDomain.BaseDirectory;
            string wav = Path.Combine(folder, "验证-" + Guid.NewGuid() + ".wav");
            string srt = Path.ChangeExtension(wav, ".srt");
            string csv = Path.ChangeExtension(wav, ".csv");
            string funscript = Path.ChangeExtension(wav, ".funscript");
            string replacement = Path.ChangeExtension(wav, ".next.wav");
            string replacementSubtitle = Path.ChangeExtension(replacement, ".srt");
            string preferences = Path.ChangeExtension(wav, ".settings.json");
            try
            {
                CreateWave(wav);
                File.WriteAllText(srt, "1\r\n00:00:00,100 --> 00:00:11,700\r\n纯音频字幕测试\r\n", Encoding.UTF8);
                using (var video = new Panel())
                using (var media = new MediaPlayer(video.Handle))
                {
                    media.Load(wav, srt);
                    media.Play();
                    WaitUntil(() => media.IsPlaying && media.Position > 0 && media.CanSeek, "VLC starts and decodes a WAV with subtitles");
                    Check(!media.HasVideoOutput, "WAV fixture has no video output");
                    media.Seek(2000);
                    WaitUntil(() => media.Position >= 1800, "VLC seek");
                    media.Pause();
                    WaitUntil(() => media.State == PlaybackState.Paused, "VLC pause");
                    media.Play();
                    WaitUntil(() => media.IsPlaying, "VLC resumes");
                    media.Stop();
                    Check(!media.IsPlaying, "VLC stops");
                }
                File.WriteAllText(csv, "0,1,35,0,60\n20,0,30,1,20\n119,1,0,1,0", Encoding.UTF8);
                File.WriteAllText(funscript, @"{""actions"":[{""at"":0,""pos"":30},{""at"":1900,""pos"":80},{""at"":11900,""pos"":10}]}");
                File.Copy(wav, replacement);
                File.WriteAllText(replacementSubtitle, "1\r\n00:00:00,100 --> 00:00:11,700\r\n下一条媒体的字幕\r\n", Encoding.UTF8);
                VerifyWindow(wav, replacement, preferences);
                VerifyLibrary(folder);
                Console.WriteLine("Passed: playback and captions, simultaneous outputs, media switching, shutdown, button layout and direct seeking.");
            }
            finally
            {
                File.Delete(wav);
                File.Delete(srt);
                File.Delete(csv);
                File.Delete(funscript);
                File.Delete(replacement);
                File.Delete(replacementSubtitle);
                File.Delete(preferences);
            }
        }

        static void VerifyWindow(string media, string replacement, string preferences)
        {
            using (var server = new LoopbackServer(4))
            using (var window = new MainWindow(new Preferences(preferences) { AutoAdvance = false }))
            {
                window.StartPosition = FormStartPosition.Manual;
                window.Location = new System.Drawing.Point(-32000, -32000);
                window.ShowInTaskbar = false;
                window.Show();
                try
                {
                    var controls = Descendants(window).ToArray();
                    var bottom = controls.OfType<Button>().Where(b => b.Text == "播放" || b.Text == "暂停" ||
                        b.AccessibleName == "暂停 Funscript" || b.AccessibleName == "暂停 CSV" ||
                        b.Text == "停止" || b.Text == "重新匹配" || b.Text == "后退 10 秒" || b.Text == "快进 10 秒" ||
                        b.AccessibleName != null && (b.AccessibleName.StartsWith("选择") || b.AccessibleName.StartsWith("清除"))).ToArray();
                    window.Size = window.MinimumSize;
                    using (var larger = new System.Drawing.Font(Style.Font.FontFamily, 12))
                    {
                        foreach (var control in bottom) control.Font = larger;
                        Application.DoEvents();
                        foreach (var control in bottom)
                        {
                            var preferred = control.GetPreferredSize(System.Drawing.Size.Empty);
                            var bounds = control.RectangleToScreen(control.ClientRectangle);
                            Check(bounds.Width >= preferred.Width && bounds.Height >= preferred.Height, "button sizes to its label: " + control.Text);
                            for (var parent = control.Parent; parent != null; parent = parent.Parent)
                            {
                                var viewport = parent.RectangleToScreen(parent.ClientRectangle);
                                Check(viewport.Contains(bounds), "button remains inside its layout: " + control.AccessibleName +
                                    " button " + bounds + " in " + parent.GetType().Name + " " + viewport);
                            }
                        }
                        foreach (var control in bottom) control.Font = Style.Font;
                    }
                    var url = controls.OfType<ComboBox>().Single(c => c.AccessibleName == "Intiface WebSocket 地址");
                    url.Text = server.Address.ToString();
                    Button(controls, "连接").PerformClick();
                    var assign = Button(controls, "自动分配");
                    WaitUi(() => assign.Enabled, "device channels display in the Windows player");
                    assign.PerformClick();
                    var arm = Button(controls, "启用输出");
                    Check(arm.Enabled, "route assignment enables hardware output");
                    arm.PerformClick();
                    DropMedia(window, media);
                    WaitUi(() => server.Frames.Any(f => f.Count(m => m.Name == "OutputCmd") == 3), "media clock sends Funscript and two rotation lanes together");
                    var caption = controls.OfType<Label>().Single(c => c.AccessibleName == "音频字幕");
                    WaitUi(() => caption.Visible && caption.Text == "纯音频字幕测试", "the main player displays the WAV subtitle with floating subtitles off");
                    var activePlayer = (MediaPlayer)typeof(MainWindow).GetField("player", BindingFlags.Instance | BindingFlags.NonPublic).GetValue(window);
                    VerifySidebars(controls, activePlayer);
                    VerifyScriptPause(controls, server, activePlayer);
                    var play = controls.OfType<Button>().Single(b => b.Text == "暂停" && b.AccessibleName == null);
                    play.PerformClick();
                    WaitUi(() => server.Frames.Any(f => f.Count(m => m.Name == "StopCmd") == 3) &&
                        activePlayer.State == PlaybackState.Paused && play.Text == "播放", "pause stops all active features");
                    Check(caption.Visible && caption.Text == "纯音频字幕测试", "the paused audio view retains its current subtitle");
                    int outputCount = server.Frames.Count(f => f.Any(m => m.Name == "OutputCmd"));
                    play.PerformClick();
                    try { WaitUi(() => activePlayer.IsPlaying && server.Frames.Count(f => f.Any(m => m.Name == "OutputCmd")) > outputCount, "resume restores routed output"); }
                    catch
                    {
                        Console.Error.WriteLine("Resume status: {0} at {1}, button {2} ({3}/{4}), frames {5}.", activePlayer.State,
                            activePlayer.Position, play.Text, play.Visible, play.Enabled, server.Frames.Length);
                        Console.Error.WriteLine(String.Join(" | ", controls.OfType<Label>().Select(l => l.Text)));
                        throw;
                    }
                    controls.OfType<Button>().Single(c => c.AccessibleName == "清除字幕").PerformClick();
                    WaitUi(() => caption.Visible && caption.Text.Length == 0, "clearing subtitles removes the caption from the audio view");
                    DropMedia(window, replacement);
                    DropMedia(window, media);
                    DropMedia(window, replacement);
                    try { WaitUi(() => caption.Visible && caption.Text == "下一条媒体的字幕", "rapid switches load only the latest media and subtitle"); }
                    catch
                    {
                        var native = (Task)typeof(MainWindow).GetField("nativeOperation", BindingFlags.Instance | BindingFlags.NonPublic).GetValue(window);
                        Console.Error.WriteLine("Switch status: native {0}, state {1}, position {2}.", native.Status,
                            native.IsCompleted ? activePlayer.State.ToString() : "busy", native.IsCompleted ? activePlayer.Position : -1);
                        Console.Error.WriteLine(String.Join(" | ", controls.OfType<Label>().Select(l => l.Text)));
                        throw;
                    }
                    VerifyPlaybackControls(controls, activePlayer);
                }
                finally
                {
                    window.Close();
                    Check(!window.Visible, "the window hides before shutdown cleanup completes");
                    try { WaitUi(() => window.IsDisposed, "window stops and closes its session"); }
                    catch
                    {
                        var native = (Task)typeof(MainWindow).GetField("nativeOperation", BindingFlags.Instance | BindingFlags.NonPublic).GetValue(window);
                        var sync = (SyncOutput)typeof(MainWindow).GetField("sync", BindingFlags.Instance | BindingFlags.NonPublic).GetValue(window);
                        Console.Error.WriteLine("Shutdown status: player cleanup {0}, device connected {1}.", native.Status, sync.Session != null);
                        throw;
                    }
                }
            }
        }

        static void VerifyScriptPause(Control[] controls, LoopbackServer server, MediaPlayer player)
        {
            var csv = controls.OfType<Button>().Single(b => b.AccessibleName == "暂停 CSV");
            var funscript = controls.OfType<Button>().Single(b => b.AccessibleName == "暂停 Funscript");
            int start = server.Frames.Length;
            csv.PerformClick();
            WaitUi(() => server.Frames.Skip(start).Any(frame => frame.Length == 2 &&
                frame.All(m => m.Name == "StopCmd" && Json.Int(Json.Get(m.Body, "DeviceIndex")) == 7)),
                "CSV pause stops both rotation features");
            int pausedAt = server.Frames.Length;
            WaitUi(() => server.Frames.Skip(pausedAt).SelectMany(frame => frame).Any(m =>
                m.Name == "OutputCmd" && Json.Int(Json.Get(m.Body, "DeviceIndex")) == 2),
                "Funscript continues while CSV is paused");
            Check(!server.Frames.Skip(pausedAt).SelectMany(frame => frame).Any(m =>
                m.Name == "OutputCmd" && Json.Int(Json.Get(m.Body, "DeviceIndex")) == 7), "CSV remains paused");
            Check(player.IsPlaying && csv.Text == "继续", "script pause leaves media playing");
            csv.PerformClick();
            WaitUi(() => server.Frames.Skip(pausedAt).SelectMany(frame => frame).Any(m =>
                m.Name == "OutputCmd" && Json.Int(Json.Get(m.Body, "DeviceIndex")) == 7),
                "CSV resume sends the current rotation state");

            start = server.Frames.Length;
            funscript.PerformClick();
            WaitUi(() => server.Frames.Skip(start).Any(frame => frame.Length == 1 && frame[0].Name == "StopCmd" &&
                Json.Int(Json.Get(frame[0].Body, "FeatureIndex")) == 4), "Funscript pause stops only its position feature");
            Check(player.IsPlaying && funscript.Text == "继续" && csv.Text == "暂停", "pause states stay independent");
            funscript.PerformClick();
            WaitUi(() => server.Frames.Skip(start).SelectMany(frame => frame).Any(m =>
                m.Name == "OutputCmd" && Json.Int(Json.Get(m.Body, "DeviceIndex")) == 2), "Funscript resumes at the media clock");
        }

        static void VerifyPlaybackControls(Control[] controls, MediaPlayer player)
        {
            controls.OfType<Button>().Single(b => b.Text == "暂停" && b.AccessibleName == null).PerformClick();
            WaitUi(() => player.State == PlaybackState.Paused, "pause before seeking");
            var progress = controls.OfType<PlaybackTrackBar>().Single(c => c.AccessibleName == "播放进度");
            NativeRect channel;
            TrackBounds(progress.Handle, 0x0400 + 26, IntPtr.Zero, out channel);
            int width = channel.Right - channel.Left - 1;
            int y = (channel.Top + channel.Bottom) / 2;
            progress.Focus();
            CheckThumbAppearance(progress, progress.Focused);
            int click = channel.Left + width * 3 / 4;
            MouseAt(progress, 0x0201, click, y);
            CheckThumbAppearance(progress, true);
            MouseAt(progress, 0x0202, click, y);
            WaitUi(() => Math.Abs(player.Position - 9000) < 250, "one click jumps directly to 75% of a twelve-second track");

            MouseAt(progress, 0x0201, channel.Left + width / 2, y);
            MouseAt(progress, 0x0200, channel.Left + width / 4, y);
            Check(progress.Value >= 2450 && progress.Value <= 2550, "the thumb follows a drag");
            MouseAt(progress, 0x0202, channel.Left + width / 4, y);
            WaitUi(() => Math.Abs(player.Position - 3000) < 250, "dragging seeks to its final location");

            var timeline = controls.OfType<Timeline>().Single();
            var clickInTimeline = new MouseEventArgs(MouseButtons.Left, 1, 108 + (timeline.Width - 122) / 12, 15, 0);
            typeof(Control).GetMethod("OnMouseClick", BindingFlags.Instance | BindingFlags.NonPublic)
                .Invoke(timeline, new object[] { clickInTimeline });
            WaitUi(() => Math.Abs(player.Position - 1000) < 250, "the inline timeline seeks within the complete media range");
            CheckProgressErase(progress);
            for (int i = 0; i < 2; i++)
            {
                Button(controls, "快进 10 秒").PerformClick();
                WaitUi(() => Math.Abs(player.Position - 11000) < 300, "fast-forward moves ten seconds");
                CheckThumbAppearance(progress, false);
                Button(controls, "后退 10 秒").PerformClick();
                WaitUi(() => Math.Abs(player.Position - 1000) < 350, "rewind moves ten seconds");
                CheckThumbAppearance(progress, false);
            }
            Check(player.State == PlaybackState.Paused, "seeking preserves pause");
        }

        static void VerifySidebars(Control[] controls, MediaPlayer player)
        {
            var library = controls.OfType<ListBox>().Single(c => c.AccessibleName == "媒体库文件");
            var connection = controls.OfType<ComboBox>().Single(c => c.AccessibleName == "Intiface WebSocket 地址");
            var timeline = controls.OfType<Timeline>().Single();
            int originalWidth = timeline.Width;
            var connectionToggle = controls.OfType<Button>().Single(button => button.AccessibleName == "隐藏连接栏");
            var libraryToggle = controls.OfType<Button>().Single(button => button.AccessibleName == "隐藏媒体库");
            foreach (var toggle in new[] { libraryToggle, connectionToggle })
                Check(Math.Abs(toggle.Top * 2 + toggle.Height - toggle.Parent.Height) <= 2, "sidebar button is vertically centered on its edge");
            connectionToggle.PerformClick();
            Check(!connection.Visible && library.Visible && player.IsPlaying, "connection sidebar hides independently during playback");
            libraryToggle.PerformClick();
            Check(!library.Visible && timeline.Width > originalWidth && player.IsPlaying, "hiding both sidebars expands the player");
            Check(connectionToggle.AccessibleName == "显示连接栏" && libraryToggle.AccessibleName == "显示媒体库" &&
                connectionToggle.Visible && libraryToggle.Visible, "collapsed sidebars retain visible restore controls");
            connectionToggle.PerformClick();
            Check(connection.Visible && !library.Visible && Button(controls, "关闭输出").Enabled, "showing the connection sidebar preserves its output state");
            libraryToggle.PerformClick();
            Check(library.Visible && timeline.Width == originalWidth, "showing both sidebars restores the layout");
        }

        static void VerifyTimeline()
        {
            Check(Timeline.PreviewStart(120000, 60000) == 45000, "hover range centers around the pointer time");
            Check(Timeline.PreviewStart(120000, 1000) == 0 && Timeline.PreviewStart(120000, 119000) == 90000,
                "hover range clamps to the first and last available time");
            Check(Timeline.PreviewStart(12000, 7000) == 0, "short clips fit inside the hover range");

            var tracks = new[]
            {
                new Track(Lane.Funscript, new[] { new Point(0, 0), new Point(1000, 1), new Point(1010, 0), new Point(120000, 0) }),
                new Track(Lane.CsvLeft, new[] { new Point(1000, .8, true), new Point(1010, .5, false), new Point(1020, 0) })
            };
            using (var owner = new Form { ShowInTaskbar = false, Opacity = 0 })
            using (var timeline = new Timeline { Dock = DockStyle.None, Width = 400, Height = 120 })
            using (var bitmap = new System.Drawing.Bitmap(timeline.Width, timeline.Height))
            {
                owner.Controls.Add(timeline);
                owner.Show();
                timeline.ShowTracks(tracks, 60000, 120000);
                timeline.DrawToBitmap(bitmap, timeline.ClientRectangle);
                int column = 109 + 1000 * 277 / 120000;
                Check(bitmap.GetPixel(column, 5).ToArgb() == Style.Accent.ToArgb(), "compressed position curve preserves a short peak");
                Check(bitmap.GetPixel(column, 60).ToArgb() != Style.Raised.ToArgb() &&
                    bitmap.GetPixel(column, 80).ToArgb() != Style.Raised.ToArgb(), "compressed rotation preserves both directions in one pixel");
                Check(bitmap.GetPixel(column + 2, 60).ToArgb() == Style.Raised.ToArgb() &&
                    bitmap.GetPixel(column + 2, 80).ToArgb() == Style.Raised.ToArgb(), "rotation stays blank after a zero-strength action");
                typeof(Control).GetMethod("OnMouseMove", BindingFlags.Instance | BindingFlags.NonPublic)
                    .Invoke(timeline, new object[] { new MouseEventArgs(MouseButtons.None, 0, 247, 15, 0) });
                WaitUi(() => owner.OwnedForms.Any(form => form.Visible), "hover opens a floating zoom window");
                var preview = owner.OwnedForms.Single();
                Check(Form.ActiveForm != preview, "hover preview takes no keyboard focus");
                typeof(Control).GetMethod("OnMouseLeave", BindingFlags.Instance | BindingFlags.NonPublic)
                    .Invoke(timeline, new object[] { EventArgs.Empty });
                Check(!preview.Visible, "mouse leave dismisses the zoom window");
            }
            Console.WriteLine("Passed: timeline peak rendering, both rotation directions and floating hover preview.");
        }

        static void VerifyLibrary(string buildFolder)
        {
            var previousContext = SynchronizationContext.Current;
            using (var context = new WindowsFormsSynchronizationContext())
            {
                SynchronizationContext.SetSynchronizationContext(context);
                try { VerifyLibraryWindow(buildFolder); }
                finally { SynchronizationContext.SetSynchronizationContext(previousContext); }
            }
        }

        static void VerifyLibraryWindow(string buildFolder)
        {
            string root = Path.Combine(buildFolder, "library-test-" + Guid.NewGuid());
            string child = Path.Combine(root, "子目录");
            string preferences = Path.Combine(root, "settings.json");
            string changed = Path.Combine(root, "新文件.mp3");
            string nested = Path.Combine(child, "子媒体.mp3");
            string cover = Path.Combine(child, "cover.png");
            var media = Enumerable.Range(0, 36).Select(i => Path.Combine(root, "媒体-" + i.ToString("D2") + ".mp3")).ToArray();
            Directory.CreateDirectory(child);
            try
            {
                foreach (var path in media) File.WriteAllText(path, "");
                File.WriteAllText(nested, "");
                using (var bitmap = new System.Drawing.Bitmap(100, 50))
                    bitmap.Save(cover, System.Drawing.Imaging.ImageFormat.Png);
                using (var bitmap = (System.Drawing.Image)typeof(MainWindow)
                    .GetMethod("ReadCover", BindingFlags.Static | BindingFlags.NonPublic).Invoke(null, new object[] { child }))
                    Check(bitmap.Width == 64 && bitmap.Height == 32, "wide folder covers retain aspect ratio");

                using (var window = new MainWindow(new Preferences(preferences)))
                {
                    window.StartPosition = FormStartPosition.Manual;
                    window.Location = new System.Drawing.Point(-32000, -32000);
                    window.ShowInTaskbar = false;
                    window.StartupFiles = new[] { root };
                    window.Show();
                    try
                    {
                        var controls = Descendants(window).ToArray();
                        var list = controls.OfType<ListBox>().Single(c => c.AccessibleName == "媒体库文件");
                        WaitUi(() => list.Items.Count == media.Length + 1, "root list is usable on its first visit");
                        list.SelectedIndex = 0;
                        list.TopIndex = 4;
                        typeof(Control).GetMethod("OnDoubleClick", BindingFlags.Instance | BindingFlags.NonPublic)
                            .Invoke(list, new object[] { EventArgs.Empty });
                        WaitUi(() => list.Items.Count == 1 && list.Items[0].ToString() == "子媒体.mp3", "enter a child folder");
                        File.WriteAllText(changed, "");
                        Button(controls, "上一级").PerformClick();
                        Check(list.Items.Count >= media.Length + 1 && list.SelectedIndex == 0 && list.TopIndex == 4,
                            "returning restores the cached root list, selection and scroll before waiting for I/O");
                        WaitUi(() => list.Items.Cast<object>().Any(entry => entry.ToString() == "新文件.mp3"),
                            "background refresh detects a new file in the cached root");
                    }
                    finally
                    {
                        window.Close();
                        WaitUi(() => window.IsDisposed, "library test window closes");
                    }
                }
            }
            finally
            {
                foreach (var path in media) File.Delete(path);
                File.Delete(cover);
                File.Delete(nested);
                File.Delete(changed);
                File.Delete(preferences);
                Directory.Delete(child);
                Directory.Delete(root);
            }
            Console.WriteLine("Passed: immediate library return, preserved scroll, background refresh and proportional covers.");
        }

        static void CheckThumbAppearance(PlaybackTrackBar progress, bool outlined)
        {
            if (SystemInformation.HighContrast) return;
            NativeRect thumb;
            TrackBounds(progress.Handle, 0x0400 + 25, IntPtr.Zero, out thumb);
            using (var bitmap = new System.Drawing.Bitmap(progress.Width, progress.Height))
            {
                progress.DrawToBitmap(bitmap, progress.ClientRectangle);
                Check(bitmap.GetPixel(0, 0).ToArgb() == Style.Background.ToArgb(), "progress is repainted with an opaque dark background");
                int centerX = (thumb.Left + thumb.Right) / 2;
                int centerY = (thumb.Top + thumb.Bottom) / 2;
                Check(bitmap.GetPixel(centerX, centerY).ToArgb() == Style.Accent.ToArgb(), "playback thumb uses the accent color");
                if (!outlined) return;
                for (int y = thumb.Top; y < thumb.Bottom; y++)
                    for (int x = thumb.Left; x < thumb.Right; x++)
                        if (bitmap.GetPixel(x, y).ToArgb() == Style.Text.ToArgb()) return;
                Check(false, "focused or dragged playback thumb has a light outline");
            }
        }

        static void CheckProgressErase(PlaybackTrackBar progress)
        {
            using (var bitmap = new System.Drawing.Bitmap(progress.Width, progress.Height))
            {
                using (var graphics = System.Drawing.Graphics.FromImage(bitmap))
                {
                    graphics.Clear(System.Drawing.Color.Magenta);
                    var deviceContext = graphics.GetHdc();
                    try { SendWindowMessage(progress.Handle, 0x0014, deviceContext, IntPtr.Zero); }
                    finally { graphics.ReleaseHdc(deviceContext); }
                }
                Check(bitmap.GetPixel(0, 0).ToArgb() == System.Drawing.Color.Magenta.ToArgb(), "the erase message does not paint an intermediate background");
            }
        }

        static void MouseAt(Control control, uint message, int x, int y)
        {
            IntPtr location = (IntPtr)((y << 16) | (x & 0xffff));
            SendWindowMessage(control.Handle, message, message == 0x0202 ? IntPtr.Zero : (IntPtr)1, location);
        }

        [StructLayout(LayoutKind.Sequential)]
        struct NativeRect { public int Left, Top, Right, Bottom; }
        [DllImport("user32.dll", EntryPoint = "SendMessageW")]
        static extern IntPtr TrackBounds(IntPtr window, uint message, IntPtr wParam, out NativeRect bounds);
        [DllImport("user32.dll", EntryPoint = "SendMessageW")]
        static extern IntPtr SendWindowMessage(IntPtr window, uint message, IntPtr wParam, IntPtr lParam);

        static void DropMedia(MainWindow window, string path)
        {
            var drop = new DragEventArgs(new DataObject(DataFormats.FileDrop, new[] { path }), 0, 0, 0, DragDropEffects.Copy, DragDropEffects.Copy);
            typeof(Control).GetMethod("OnDragDrop", BindingFlags.Instance | BindingFlags.NonPublic).Invoke(window, new object[] { drop });
        }

        static IEnumerable<Control> Descendants(Control parent)
        {
            return parent.Controls.Cast<Control>().SelectMany(c => new[] { c }.Concat(Descendants(c)));
        }

        static Button Button(IEnumerable<Control> controls, string text)
        {
            return controls.OfType<Button>().Single(c => c.Text == text);
        }

        static void WaitUi(Func<bool> condition, string description)
        {
            WaitUntil(() => { Application.DoEvents(); return condition(); }, description);
        }

        static void CreateWave(string path)
        {
            const int bytes = 8000 * 12 * 2;
            using (var stream = File.Create(path))
            using (var wave = new BinaryWriter(stream))
            {
                wave.Write(Encoding.ASCII.GetBytes("RIFF"));
                wave.Write(36 + bytes);
                wave.Write(Encoding.ASCII.GetBytes("WAVEfmt "));
                wave.Write(16);
                wave.Write((short)1);
                wave.Write((short)1);
                wave.Write(8000);
                wave.Write(16000);
                wave.Write((short)2);
                wave.Write((short)16);
                wave.Write(Encoding.ASCII.GetBytes("data"));
                wave.Write(bytes);
                wave.Write(new byte[bytes]);
            }
        }

        static void WaitUntil(Func<bool> condition, string description)
        {
            var timer = Stopwatch.StartNew();
            do
            {
                if (condition()) return;
                Thread.Sleep(20);
            } while (timer.ElapsedMilliseconds < 5000);
            Check(false, description);
        }

        static void Near(double actual, double expected, string description) { Check(Math.Abs(actual - expected) < .00001, description); }
        static void Check(bool condition, string description)
        {
            if (!condition) throw new InvalidOperationException("Failed: " + description);
        }

        sealed class LoopbackServer : IDisposable
        {
            readonly TcpListener listener = new TcpListener(IPAddress.Loopback, 0);
            readonly List<Message[]> frames = new List<Message[]>();
            readonly int version;
            readonly Task worker;
            public Uri Address { get; private set; }
            public Message[][] Frames { get { lock (frames) return frames.ToArray(); } }

            public LoopbackServer(int version)
            {
                this.version = version;
                listener.Start();
                Address = new Uri("ws://127.0.0.1:" + ((IPEndPoint)listener.LocalEndpoint).Port);
                worker = Task.Run((Action)Listen);
            }

            void Listen()
            {
                for (int attempt = 4; attempt >= version; attempt--)
                    using (var client = listener.AcceptTcpClient())
                    {
                        client.ReceiveTimeout = 3500;
                        client.SendTimeout = 3500;
                        using (var stream = client.GetStream()) Serve(stream);
                    }
            }

            void Serve(Stream stream)
            {
                var request = new StringBuilder();
                while (!request.ToString().EndsWith("\r\n\r\n"))
                {
                    int value = stream.ReadByte();
                    if (value < 0 || request.Length > 8192) throw new IOException("Invalid WebSocket upgrade request.");
                    request.Append((char)value);
                }
                string key = request.ToString().Split('\n').First(l => l.StartsWith("Sec-WebSocket-Key:", StringComparison.OrdinalIgnoreCase))
                    .Split(':')[1].Trim();
                string accept;
                using (var sha = SHA1.Create()) accept = Convert.ToBase64String(sha.ComputeHash(Encoding.ASCII.GetBytes(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")));
                var header = Encoding.ASCII.GetBytes("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Accept: " + accept + "\r\n\r\n");
                stream.Write(header, 0, header.Length);
                while (true)
                {
                    var data = ReadFrame(stream);
                    if (data == null) return;
                    var received = Json.Array(Json.Serializer().DeserializeObject(data))
                        .SelectMany(raw => Json.Map(raw)).Select(raw => Message.Read(raw.Key, Json.Map(raw.Value))).ToArray();
                    lock (frames) frames.Add(received);
                    var results = new List<Dictionary<string, object>>();
                    foreach (var message in received)
                    {
                        int id = Json.Int(Json.Get(message.Body, "Id"));
                        if (message.Name == "RequestServerInfo")
                        {
                            int requested = Json.Int(Json.Get(message.Body, "ProtocolVersionMajor"), Json.Int(Json.Get(message.Body, "MessageVersion")));
                            var response = requested == version ? new Message("ServerInfo", "ServerName", "SyncPlayer Test", "MaxPingTime", 600,
                                version == 4 ? "ProtocolVersionMajor" : "MessageVersion", version) : new Message("Error", "ErrorCode", 2, "ErrorMessage", "Version unsupported");
                            results.Add(response.Frame(id));
                        }
                        else if (message.Name == "RequestDeviceList") results.Add(new Message("DeviceList", "Devices", Devices()).Frame(id));
                        else
                        {
                            results.Add(new Message("Ok").Frame(id));
                            if (message.Name == "StartScanning") results.Add(new Message("ScanningFinished").Frame(0));
                        }
                    }
                    WriteFrame(stream, 0x81, Encoding.UTF8.GetBytes(Json.Serializer().Serialize(results)));
                }
            }

            object Devices()
            {
                if (version == 4)
                    return Message.Fields("2", Message.Fields("DeviceName", "Position", "DeviceFeatures", Message.Fields("4",
                            Message.Fields("Output", Message.Fields("HwPositionWithDuration", Message.Fields("Value", new[] { 0, 100 }, "Duration", new[] { 1, 1000 }))))),
                        "7", Message.Fields("DeviceName", "Rotation", "DeviceFeatures", Message.Fields("6", RotationFeature(), "8", RotationFeature())));
                object linear = version == 3 ? (object)new[] { Message.Fields("ActuatorType", "Linear") } : Message.Fields("FeatureCount", 1);
                object rotate = version == 3 ? (object)new[] { Message.Fields("ActuatorType", "Rotate"), Message.Fields("ActuatorType", "Rotate") } : Message.Fields("FeatureCount", 2);
                return new[]
                {
                    Message.Fields("DeviceName", "Position", "DeviceIndex", 2, "DeviceMessages", Message.Fields("LinearCmd", linear)),
                    Message.Fields("DeviceName", "Rotation", "DeviceIndex", 7, "DeviceMessages", Message.Fields("RotateCmd", rotate))
                };
            }

            static Dictionary<string, object> RotationFeature()
            {
                return Message.Fields("Output", Message.Fields("Rotate", Message.Fields("Value", new[] { -100, 100 })));
            }

            static string ReadFrame(Stream stream)
            {
                int type = stream.ReadByte();
                if (type < 0) return null;
                int indicator = stream.ReadByte();
                if (indicator < 0) throw new EndOfStreamException();
                int size = indicator & 127;
                if (size == 126) size = stream.ReadByte() * 256 + stream.ReadByte();
                if (size == 127 || size < 0 || (indicator & 128) == 0) throw new IOException("Invalid test frame.");
                var mask = Read(stream, 4);
                var data = Read(stream, size);
                for (int i = 0; i < data.Length; i++) data[i] ^= mask[i % 4];
                if ((type & 15) == 8) return null;
                return Encoding.UTF8.GetString(data);
            }

            static byte[] Read(Stream stream, int size)
            {
                var result = new byte[size];
                int offset = 0;
                while (offset < size)
                {
                    int count = stream.Read(result, offset, size - offset);
                    if (count == 0) throw new EndOfStreamException();
                    offset += count;
                }
                return result;
            }

            static void WriteFrame(Stream stream, byte type, byte[] data)
            {
                stream.WriteByte(type);
                if (data.Length < 126) stream.WriteByte((byte)data.Length);
                else
                {
                    stream.WriteByte(126);
                    stream.WriteByte((byte)(data.Length >> 8));
                    stream.WriteByte((byte)data.Length);
                }
                stream.Write(data, 0, data.Length);
            }

            public void Dispose()
            {
                listener.Stop();
                try { worker.GetAwaiter().GetResult(); }
                catch (SocketException) { }
                catch (IOException) { }
            }
        }
    }
}
