using System;
using System.ComponentModel;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32;

namespace SyncPlayer.Windows
{
    enum PlaybackState { Empty, Opening, Buffering, Playing, Paused, Stopped, Ended, Error }

    sealed class MediaPlayer : IDisposable
    {
        const string Vlc = "libvlc.dll";
        readonly IntPtr library;
        readonly IntPtr instance;
        readonly IntPtr player;
        bool needsStop;
        public PlaybackState State { get { return (PlaybackState)libvlc_media_player_get_state(player); } }
        public long Position { get { return Math.Max(0, libvlc_media_player_get_time(player)); } }
        public long Duration { get { return Math.Max(0, libvlc_media_player_get_length(player)); } }
        public bool CanSeek { get { return libvlc_media_player_is_seekable(player) != 0; } }
        public bool IsPlaying { get { return libvlc_media_player_is_playing(player) != 0; } }
        public bool HasVideoOutput { get { return libvlc_media_player_has_vout(player) != 0; } }

        public MediaPlayer(IntPtr video)
        {
            var root = LocateVlc();
            if (root == null) throw new FileNotFoundException("未找到 VLC 3 64 位。请安装 VLC 3 64 位，或把其便携目录放到程序旁并命名为 vlc。");
            library = LoadLibraryEx(Path.Combine(root, Vlc), IntPtr.Zero, 0x100 | 0x1000);
            if (library == IntPtr.Zero)
                throw new Win32Exception(Marshal.GetLastWin32Error(), "无法加载 VLC 3 64 位。");

            try
            {
                Environment.SetEnvironmentVariable("VLC_PLUGIN_PATH", Path.Combine(root, "plugins"));
                var args = new[] { "--ignore-config", "--no-video-title-show", "--no-sub-autodetect-file", "--no-osd", "--subsdec-encoding=UTF-8" };
                var native = new IntPtr[args.Length];
                try
                {
                    for (int i = 0; i < args.Length; i++) native[i] = AllocateUtf8(args[i]);
                    instance = libvlc_new(native.Length, native);
                }
                finally
                {
                    foreach (var pointer in native) if (pointer != IntPtr.Zero) Marshal.FreeHGlobal(pointer);
                }
                if (instance == IntPtr.Zero) throw new InvalidOperationException("VLC 初始化失败。");
                player = libvlc_media_player_new(instance);
                if (player == IntPtr.Zero) throw new InvalidOperationException("无法创建 VLC 播放器。");
                libvlc_media_player_set_hwnd(player, video);
            }
            catch
            {
                Dispose();
                throw;
            }
        }

        static string LocateVlc()
        {
            string installed = Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\VideoLAN\VLC", "InstallDir", null) as string;
            return new[]
            {
                Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "vlc"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "VideoLAN", "VLC"),
                installed
            }.Where(p => !String.IsNullOrEmpty(p))
                .FirstOrDefault(p => Directory.Exists(Path.Combine(p, "plugins")) && File.Exists(Path.Combine(p, Vlc)));
        }

        public void Load(string path, string subtitle)
        {
            IntPtr media = libvlc_media_new_path(instance, Utf8(path));
            if (media == IntPtr.Zero) throw new IOException("无法打开媒体文件。");
            try
            {
                if (subtitle != null && !TrackFiles.IsAudioOnly(path) &&
                    libvlc_media_slaves_add(media, 0, 4, Utf8(new Uri(subtitle).AbsoluteUri)) != 0)
                    throw new IOException("无法载入字幕。");
                libvlc_media_player_set_media(player, media);
                needsStop = false;
            }
            finally { libvlc_media_release(media); }
        }

        public void Play()
        {
            if (libvlc_media_player_play(player) != 0) throw new IOException("VLC 无法播放该媒体。");
            needsStop = true;
        }

        public void Pause() { libvlc_media_player_set_pause(player, 1); }
        public void Clear()
        {
            if (!needsStop) return;
            // Releasing the input via set_media keeps LibVLC's reusable output resources.
            libvlc_media_player_set_media(player, IntPtr.Zero);
            needsStop = false;
        }

        public void Stop()
        {
            if (!needsStop) return;
            libvlc_media_player_stop(player);
            needsStop = false;
        }
        public void Seek(long time) { libvlc_media_player_set_time(player, time); }
        public void SetVolume(int volume) { libvlc_audio_set_volume(player, volume); }

        public void Dispose()
        {
            if (player != IntPtr.Zero) libvlc_media_player_release(player);
            if (instance != IntPtr.Zero) libvlc_release(instance);
            if (library != IntPtr.Zero) FreeLibrary(library);
        }

        static byte[] Utf8(string value) { return Encoding.UTF8.GetBytes(value + "\0"); }
        static IntPtr AllocateUtf8(string value)
        {
            var bytes = Utf8(value);
            var pointer = Marshal.AllocHGlobal(bytes.Length);
            Marshal.Copy(bytes, 0, pointer, bytes.Length);
            return pointer;
        }

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        static extern IntPtr LoadLibraryEx(string fileName, IntPtr reserved, uint flags);
        [DllImport("kernel32.dll")] static extern bool FreeLibrary(IntPtr handle);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern IntPtr libvlc_new(int argc, IntPtr[] argv);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_release(IntPtr lib);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern IntPtr libvlc_media_new_path(IntPtr lib, byte[] path);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_release(IntPtr media);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern int libvlc_media_slaves_add(IntPtr media, int type, uint priority, byte[] uri);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern IntPtr libvlc_media_player_new(IntPtr lib);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_player_release(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_player_set_hwnd(IntPtr player, IntPtr hwnd);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern int libvlc_media_player_get_state(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern int libvlc_media_player_is_playing(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern uint libvlc_media_player_has_vout(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern int libvlc_media_player_is_seekable(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern long libvlc_media_player_get_time(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern long libvlc_media_player_get_length(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_player_set_time(IntPtr player, long time);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_player_set_media(IntPtr player, IntPtr media);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern int libvlc_media_player_play(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_player_set_pause(IntPtr player, int pause);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern void libvlc_media_player_stop(IntPtr player);
        [DllImport(Vlc, CallingConvention = CallingConvention.Cdecl)] static extern int libvlc_audio_set_volume(IntPtr player, int volume);
    }

    static class WindowsPlayback
    {
        static bool keepAwake;

        public static void KeepScreenOn(bool playing)
        {
            if (keepAwake == playing) return;
            keepAwake = playing;
            SetThreadExecutionState(playing ? 0x80000003u : 0x80000000u);
        }

        public static string AudioEndpoint()
        {
            object enumerator = null;
            Endpoint device = null;
            try
            {
                enumerator = new DeviceEnumerator();
                ((Endpoints)enumerator).Default(0, 1, out device);
                string id;
                device.GetId(out id);
                return id;
            }
            catch (COMException error)
            {
                return error.ErrorCode == unchecked((int)0x80070490) ? String.Empty : null;
            }
            finally
            {
                if (device != null) Marshal.ReleaseComObject(device);
                if (enumerator != null) Marshal.ReleaseComObject(enumerator);
            }
        }

        [DllImport("kernel32.dll")] static extern uint SetThreadExecutionState(uint flags);

        [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class DeviceEnumerator { }
        [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface Endpoints
        {
            void EnumEndpoints(int flow, int mask, out IntPtr devices);
            void Default(int flow, int role, out Endpoint device);
        }
        [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface Endpoint
        {
            void Activate(ref Guid iid, int context, IntPtr activation, out IntPtr result);
            void OpenPropertyStore(int mode, out IntPtr properties);
            void GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
        }
    }
}
