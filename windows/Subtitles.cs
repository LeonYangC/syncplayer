using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.Linq;
using System.Net;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Windows.Forms;
using DrawingPoint = System.Drawing.Point;

namespace SyncPlayer.Windows
{
    sealed class Subtitles
    {
        readonly Cue[] cues;

        Subtitles(Cue[] cues) { this.cues = cues; }

        public static Subtitles Parse(string text, bool ass = false)
        {
            var lines = text.TrimStart('\uFEFF').Replace("\r", "").Split('\n');
            return new Subtitles((ass ? AssCues(lines) : ArrowCues(lines)).OrderBy(c => c.Start).ToArray());
        }

        static IEnumerable<Cue> ArrowCues(string[] lines)
        {
            for (int i = 0; i < lines.Length; i++)
            {
                var marker = lines[i].Trim();
                if (marker == "NOTE" || marker.StartsWith("NOTE ") || marker == "STYLE" || marker == "REGION")
                {
                    while (i + 1 < lines.Length && !String.IsNullOrWhiteSpace(lines[i + 1])) i++;
                    continue;
                }
                if (!marker.Contains("-->")) continue;
                var time = marker.Split(new[] { "-->" }, StringSplitOptions.None);
                long start, end;
                if (time.Length != 2 || !Timestamp(time[0].Trim(), out start) ||
                    !Timestamp(time[1].Trim().Split(' ', '\t')[0], out end) || end <= start) continue;
                var body = new List<string>();
                while (i + 1 < lines.Length && !String.IsNullOrWhiteSpace(lines[i + 1]))
                    body.Add(lines[++i]);
                string content = WebUtility.HtmlDecode(Regex.Replace(String.Join("\n", body), "<[^>]*>", ""));
                if (content.Length > 0) yield return new Cue { Start = start, End = end, Text = content };
            }
        }

        static IEnumerable<Cue> AssCues(string[] lines)
        {
            bool events = false;
            int startColumn = -1, endColumn = -1, textColumn = -1, columns = 0;
            foreach (var line in lines)
            {
                string entry = line.Trim();
                if (entry.StartsWith("["))
                {
                    events = entry.Equals("[Events]", StringComparison.OrdinalIgnoreCase);
                    continue;
                }
                if (!events) continue;
                if (entry.StartsWith("Format:", StringComparison.OrdinalIgnoreCase))
                {
                    var fields = entry.Substring(7).Split(',').Select(f => f.Trim().ToLowerInvariant()).ToArray();
                    columns = fields.Length;
                    startColumn = Array.IndexOf(fields, "start");
                    endColumn = Array.IndexOf(fields, "end");
                    textColumn = Array.IndexOf(fields, "text");
                    continue;
                }
                if (startColumn < 0 || endColumn < 0 || textColumn < 0 ||
                    !entry.StartsWith("Dialogue:", StringComparison.OrdinalIgnoreCase)) continue;

                var values = entry.Substring(9).Split(new[] { ',' }, columns);
                long start, end;
                if (values.Length != columns || !Timestamp(values[startColumn].Trim(), out start) ||
                    !Timestamp(values[endColumn].Trim(), out end) || end <= start) continue;
                string content = Regex.Replace(values[textColumn], @"\{[^}]*\}", "")
                    .Replace(@"\N", "\n").Replace(@"\n", "\n").Replace(@"\h", " ").Trim();
                if (content.Length > 0) yield return new Cue { Start = start, End = end, Text = content };
            }
        }

        static bool Timestamp(string text, out long value)
        {
            value = 0;
            var match = Regex.Match(text, @"^(?:(\d+):)?(\d\d):(\d\d)[.,](\d{2,3})$");
            if (!match.Success) return false;
            int h = 0;
            if (match.Groups[1].Success && !int.TryParse(match.Groups[1].Value, out h)) return false;
            value = h * 3600000L + int.Parse(match.Groups[2].Value) * 60000L +
                int.Parse(match.Groups[3].Value) * 1000L + int.Parse(match.Groups[4].Value.PadRight(3, '0'));
            return true;
        }

        public string TextAt(long position)
        {
            return String.Join("\n", cues.TakeWhile(c => c.Start <= position).Where(c => position < c.End).Select(c => c.Text));
        }

        public static string PrepareVtt(string content, string path)
        {
            if (!TrackFiles.HasExtension(path, ".vtt")) return path;
            var header = Regex.Match(content, @"^\uFEFF?[ \t]*webvtt(?=\s|$)", RegexOptions.IgnoreCase);
            if (!header.Success || header.Value == "WEBVTT") return path;
            string output = Path.Combine(Path.GetTempPath(), "SyncPlayer-" + Guid.NewGuid() + ".vtt");
            File.WriteAllText(output, "WEBVTT" + content.Substring(header.Length), new UTF8Encoding(false));
            return output;
        }

        sealed class Cue
        {
            public long Start;
            public long End;
            public string Text;
        }
    }

    sealed class SubtitleOverlay : Form
    {
        string lastText;
        int lastSize, lastBackground;
        bool clickThrough;
        public event Action<DrawingPoint> Dragged;

        public SubtitleOverlay(DrawingPoint? location)
        {
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            TopMost = true;
            StartPosition = FormStartPosition.Manual;
            var area = Screen.PrimaryScreen.WorkingArea;
            Location = location.HasValue && Screen.AllScreens.Any(s => s.WorkingArea.Contains(location.Value))
                ? location.Value : new DrawingPoint(area.Left + (area.Width - 680) / 2, area.Bottom - 170);
        }

        protected override bool ShowWithoutActivation { get { return true; } }
        protected override CreateParams CreateParams
        {
            get
            {
                var p = base.CreateParams;
                p.ExStyle |= 0x80000 | 0x08000000 | 0x80;
                return p;
            }
        }

        public void Display(string text, Preferences settings)
        {
            if (String.IsNullOrWhiteSpace(text))
            {
                if (Visible) Hide();
                return;
            }
            if (clickThrough != settings.ClickThrough)
            {
                clickThrough = settings.ClickThrough;
                int style = GetWindowLong(Handle, -20);
                SetWindowLong(Handle, -20, clickThrough ? style | 0x20 : style & ~0x20);
            }
            if (text != lastText || settings.SubtitleSize != lastSize || settings.SubtitleBackground != lastBackground)
            {
                lastText = text;
                lastSize = settings.SubtitleSize;
                lastBackground = settings.SubtitleBackground;
                DrawLayer(text);
            }
            if (!Visible) Show();
        }

        void DrawLayer(string text)
        {
            int width = Math.Min(820, Screen.FromPoint(Location).WorkingArea.Width);
            int height;
            using (var format = new StringFormat { Alignment = StringAlignment.Center })
            using (var font = new Font("Microsoft YaHei UI", lastSize, FontStyle.Regular, GraphicsUnit.Pixel))
            using (var sizing = CreateGraphics())
            {
                height = (int)Math.Ceiling(sizing.MeasureString(text, font, width - 28, format).Height) + 24;
                height = Math.Min(height, Screen.FromPoint(Location).WorkingArea.Height);
                using (var bitmap = new Bitmap(width, height, PixelFormat.Format32bppPArgb))
                using (var g = Graphics.FromImage(bitmap))
                using (var background = new SolidBrush(Color.FromArgb(lastBackground * 255 / 100, 0, 0, 0)))
                using (var outline = new Pen(Color.Black, 3) { LineJoin = LineJoin.Round })
                using (var path = new GraphicsPath())
                {
                    g.SmoothingMode = SmoothingMode.AntiAlias;
                    g.FillRectangle(background, 0, 0, width, height);
                    path.AddString(text, font.FontFamily, (int)font.Style, font.Size, new RectangleF(14, 10, width - 28, height - 14), format);
                    g.DrawPath(outline, path);
                    g.FillPath(Brushes.White, path);
                    UpdateBitmap(bitmap);
                }
            }
        }

        void UpdateBitmap(Bitmap bitmap)
        {
            var screen = GetDC(IntPtr.Zero);
            var memory = CreateCompatibleDC(screen);
            var image = bitmap.GetHbitmap(Color.FromArgb(0));
            var original = SelectObject(memory, image);
            try
            {
                var location = Location;
                var size = bitmap.Size;
                var origin = DrawingPoint.Empty;
                var blend = new Blend { Alpha = 255, Format = 1 };
                UpdateLayeredWindow(Handle, screen, ref location, ref size, memory, ref origin, 0, ref blend, 2);
            }
            finally
            {
                SelectObject(memory, original);
                DeleteObject(image);
                DeleteDC(memory);
                ReleaseDC(IntPtr.Zero, screen);
            }
        }

        protected override void WndProc(ref System.Windows.Forms.Message m)
        {
            base.WndProc(ref m);
            if (m.Msg == 0x84) m.Result = (IntPtr)(clickThrough ? -1 : 2);
            if (m.Msg == 0x232 && Dragged != null) Dragged(Location);
        }

        [StructLayout(LayoutKind.Sequential)]
        struct Blend { public byte Operation, Flags, Alpha, Format; }

        [DllImport("user32.dll")] static extern IntPtr GetDC(IntPtr handle);
        [DllImport("user32.dll")] static extern int ReleaseDC(IntPtr handle, IntPtr dc);
        [DllImport("gdi32.dll")] static extern IntPtr CreateCompatibleDC(IntPtr dc);
        [DllImport("gdi32.dll")] static extern bool DeleteDC(IntPtr dc);
        [DllImport("gdi32.dll")] static extern IntPtr SelectObject(IntPtr dc, IntPtr obj);
        [DllImport("gdi32.dll")] static extern bool DeleteObject(IntPtr obj);
        [DllImport("user32.dll")] static extern bool UpdateLayeredWindow(IntPtr hwnd, IntPtr dc, ref DrawingPoint position, ref Size size, IntPtr source, ref DrawingPoint origin, uint key, ref Blend blend, uint flags);
        [DllImport("user32.dll")] static extern int GetWindowLong(IntPtr hwnd, int index);
        [DllImport("user32.dll")] static extern int SetWindowLong(IntPtr hwnd, int index, int value);
    }
}
