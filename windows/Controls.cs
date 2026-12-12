using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Windows.Forms;
using DrawingPoint = System.Drawing.Point;

namespace SyncPlayer.Windows
{
    static class Style
    {
        public static readonly Color Background = Color.FromArgb(24, 24, 27);
        public static readonly Color Surface = Color.FromArgb(34, 34, 38);
        public static readonly Color Raised = Color.FromArgb(48, 48, 54);
        public static readonly Color Line = Color.FromArgb(73, 73, 81);
        public static readonly Color Text = Color.FromArgb(242, 242, 245);
        public static readonly Color Muted = Color.FromArgb(179, 179, 188);
        public static readonly Color Accent = Color.FromArgb(110, 218, 188);
        public static readonly Color Warning = Color.FromArgb(255, 163, 154);
        public static readonly Font Font = new Font("Microsoft YaHei UI", 9);

        public static Label Label(string text, float size = 9, bool strong = false)
        {
            return new Label
            {
                Text = text, Dock = DockStyle.Fill, AutoEllipsis = true, ForeColor = strong ? Text : Muted,
                TextAlign = ContentAlignment.MiddleLeft, Font = size == 9 && !strong ? Font :
                    new Font(Font.FontFamily, size, strong ? FontStyle.Bold : FontStyle.Regular),
                Margin = Padding.Empty
            };
        }

        public static Button Button(string title, Action action, bool accent = false)
        {
            var button = new PlayerButton
            {
                Text = title, Font = Font, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, MinimumSize = new Size(0, 29),
                Padding = new Padding(8, 0, 8, 0), Margin = new Padding(0, 0, 6, 0), FlatStyle = FlatStyle.Flat,
                BackColor = accent ? Accent : Raised, ForeColor = accent ? Background : Text, UseVisualStyleBackColor = false
            };
            button.FlatAppearance.BorderSize = 0;
            button.Click += (s, e) => action();
            return button;
        }

        public static FlowLayoutPanel Row(params Control[] controls)
        {
            var panel = new FlowLayoutPanel { Dock = DockStyle.Fill, WrapContents = false, Margin = Padding.Empty };
            panel.Controls.AddRange(controls);
            return panel;
        }

        public static PlayerTable Table(int columns, params float[] heights)
        {
            var table = new PlayerTable
            {
                Dock = DockStyle.Fill, ColumnCount = columns, RowCount = heights.Length, Margin = Padding.Empty
            };
            foreach (float size in heights)
                table.RowStyles.Add(size < 0 ? new RowStyle(SizeType.AutoSize) :
                    new RowStyle(size == 0 ? SizeType.Percent : SizeType.Absolute, size == 0 ? 100 : size));
            return table;
        }

        internal static GraphicsPath Rounded(Rectangle rectangle, int radius)
        {
            int diameter = Math.Min(radius * 2, Math.Min(rectangle.Width, rectangle.Height));
            var path = new GraphicsPath();
            path.AddArc(rectangle.Left, rectangle.Top, diameter, diameter, 180, 90);
            path.AddArc(rectangle.Right - diameter, rectangle.Top, diameter, diameter, 270, 90);
            path.AddArc(rectangle.Right - diameter, rectangle.Bottom - diameter, diameter, diameter, 0, 90);
            path.AddArc(rectangle.Left, rectangle.Bottom - diameter, diameter, diameter, 90, 90);
            path.CloseFigure();
            return path;
        }

        public static string Time(long value)
        {
            var span = TimeSpan.FromMilliseconds(Math.Min(TimeSpan.MaxValue.Ticks / TimeSpan.TicksPerMillisecond - 1, Math.Max(0, value)));
            return span.TotalHours >= 1 ? ((int)span.TotalHours) + span.ToString(@"\:mm\:ss") : span.ToString(@"mm\:ss");
        }
    }

    sealed class PlayerTable : TableLayoutPanel
    {
        public bool Card { get; set; }

        public PlayerTable()
        {
            DoubleBuffered = true;
            SetStyle(ControlStyles.ResizeRedraw, true);
        }

        protected override void OnPaintBackground(PaintEventArgs e)
        {
            if (!Card || Width < 3 || Height < 3 || SystemInformation.HighContrast)
            {
                base.OnPaintBackground(e);
                return;
            }
            e.Graphics.Clear(Parent == null ? Style.Background : Parent.BackColor);
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using (var path = Style.Rounded(new Rectangle(0, 0, Width - 1, Height - 1), 12))
            using (var fill = new SolidBrush(BackColor))
            using (var edge = new Pen(Style.Raised))
            {
                e.Graphics.FillPath(fill, path);
                e.Graphics.DrawPath(edge, path);
            }
        }
    }

    sealed class PlayerButton : Button
    {
        bool hover, pressed;

        public PlayerButton()
        {
            DoubleBuffered = true;
            SetStyle(ControlStyles.ResizeRedraw, true);
            MouseEnter += (s, e) => { hover = true; Invalidate(); };
            MouseLeave += (s, e) => { hover = false; Invalidate(); };
            MouseDown += (s, e) => { pressed = e.Button == MouseButtons.Left; Invalidate(); };
            MouseUp += (s, e) => { pressed = false; Invalidate(); };
            MouseCaptureChanged += (s, e) => { if (!Capture) { pressed = false; Invalidate(); } };
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            if (SystemInformation.HighContrast || Width < 3 || Height < 3)
            {
                base.OnPaint(e);
                return;
            }
            var backdrop = Parent == null ? Style.Background : Parent.BackColor;
            var fill = Enabled && hover ? ControlPaint.Light(BackColor, .12f) : BackColor;
            if (Enabled && pressed) fill = ControlPaint.Dark(BackColor, .12f);
            if (!Enabled) fill = Style.Surface;
            e.Graphics.Clear(backdrop);
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using (var path = Style.Rounded(new Rectangle(0, 0, Width - 1, Height - 1), 8))
            using (var brush = new SolidBrush(fill))
            {
                e.Graphics.FillPath(brush, path);
                if (Focused && ShowFocusCues)
                    using (var focus = new Pen(Style.Accent)) e.Graphics.DrawPath(focus, path);
            }
            TextRenderer.DrawText(e.Graphics, Text, Font, ClientRectangle, Enabled ? ForeColor : Style.Muted,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.SingleLine);
        }
    }

    sealed class Timeline : Control
    {
        static readonly Color[] Colors =
        {
            Color.FromArgb(82, 140, 152), Color.FromArgb(78, 124, 200), Color.FromArgb(213, 182, 76),
            Color.FromArgb(229, 144, 59), Color.FromArgb(231, 105, 63), Color.FromArgb(231, 80, 89)
        };
        const int LabelWidth = 108;
        const int RightPadding = 14;
        const int ZoomLength = 30000;
        readonly Timer hoverTimer = new Timer { Interval = 45 };
        Track[] tracks = new Track[0];
        Bitmap chart;
        long position, span = 1;
        bool canSeek;
        DrawingPoint hoverPoint;
        TimelinePreview preview;
        public event Action<long> ClickAt;

        public Timeline()
        {
            BackColor = Style.Surface;
            ForeColor = Style.Muted;
            Font = Style.Font;
            Dock = DockStyle.Fill;
            Margin = Padding.Empty;
            AccessibleName = "完整脚本时间轴，点击定位，悬浮放大";
            hoverTimer.Tick += (sender, args) => ShowPreview();
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw | ControlStyles.UserPaint, true);
        }

        public void ShowTracks(Track[] newTracks, long playhead, long length)
        {
            long newSpan = Math.Max(1, Math.Max(length, newTracks.Select(t => t.End).DefaultIfEmpty().Max()));
            if (tracks == newTracks && position == playhead && span == newSpan && canSeek == (length > 0)) return;
            if (tracks != newTracks || span != newSpan)
            {
                ClearChart();
                DismissPreview();
            }
            tracks = newTracks;
            position = playhead;
            span = newSpan;
            canSeek = length > 0;
            Cursor = canSeek ? Cursors.Hand : Cursors.Default;
            Invalidate();
        }

        int PlotWidth { get { return Width - LabelWidth - RightPadding; } }

        protected override void OnPaint(PaintEventArgs e)
        {
            base.OnPaint(e);
            if (PlotWidth < 10 || Height < 40) return;
            if (tracks.Length == 0 && !canSeek)
            {
                TextRenderer.DrawText(e.Graphics, "载入脚本后显示时间轴", Font, ClientRectangle, Style.Muted,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
                return;
            }
            if (chart == null)
            {
                chart = new Bitmap(Width, Height);
                using (var graphics = Graphics.FromImage(chart)) DrawChart(graphics, Size, tracks, 0, span);
            }
            e.Graphics.DrawImageUnscaled(chart, 0, 0);
            DrawMarker(e.Graphics, Size, 0, span, position, Style.Warning, "当前 ");
        }

        static void DrawMarker(Graphics graphics, Size size, long start, long end, long time, Color color, string label)
        {
            int width = size.Width - LabelWidth - RightPadding;
            int x = LabelWidth + (int)Math.Round(TrackFiles.Clamp((time - start) / (double)(end - start), 0, 1) * width);
            using (var cursor = new Pen(color, 2)) graphics.DrawLine(cursor, x, 4, x, size.Height - 25);
            TextRenderer.DrawText(graphics, label + Style.Time(time), Style.Font,
                new Rectangle(LabelWidth + 80, size.Height - 22, Math.Max(1, width - 160), 22), color,
                TextFormatFlags.VerticalCenter | TextFormatFlags.HorizontalCenter);
        }

        static void DrawChart(Graphics graphics, Size size, Track[] tracks, long start, long end)
        {
            graphics.Clear(Style.Surface);
            int width = size.Width - LabelWidth - RightPadding;
            if (width < 10 || size.Height < 40) return;
            int rowCount = Math.Max(1, tracks.Length);
            int rowHeight = (size.Height - 26) / rowCount;
            using (var line = new Pen(Style.Line))
            using (var laneBrush = new SolidBrush(Style.Raised))
            {
                for (int lane = 0; lane < rowCount; lane++)
                {
                    int y = 4 + lane * rowHeight;
                    int height = Math.Max(4, rowHeight - 5);
                    var track = tracks.Length > 0 ? tracks[lane] : null;
                    graphics.FillRectangle(laneBrush, LabelWidth, y, width + 1, height + 1);
                    TextRenderer.DrawText(graphics, track == null ? "暂无脚本" : Track.Name(track.Lane), Style.Font, new Rectangle(8, y, LabelWidth - 12, height), Style.Text,
                        TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis);
                    graphics.DrawRectangle(line, LabelWidth, y, width, height);
                    var plot = new Rectangle(LabelWidth + 1, y + 1, width - 1, height - 1);
                    if (track != null && track.Lane == Lane.Funscript) DrawPositions(graphics, track, plot, start, end);
                    else if (track != null) DrawRotations(graphics, track, plot, start, end);
                }
            }
            TextRenderer.DrawText(graphics, Style.Time(start), Style.Font, new Rectangle(LabelWidth, size.Height - 22, 80, 22), Style.Muted, TextFormatFlags.VerticalCenter);
            TextRenderer.DrawText(graphics, Style.Time(end), Style.Font, new Rectangle(size.Width - 94, size.Height - 22, 80, 22), Style.Muted,
                TextFormatFlags.VerticalCenter | TextFormatFlags.Right);
        }

        static void DrawPositions(Graphics g, Track track, Rectangle plot, long start, long end)
        {
            using (var brush = new SolidBrush(Style.Accent))
            {
                for (int x = 0; x < plot.Width; x++)
                {
                    long first = Math.Max(TimeAt(start, end, x, plot.Width), track.Points[0].At);
                    long last = Math.Min(TimeAt(start, end, x + 1, plot.Width), track.End);
                    if (last < first) continue;
                    int index = track.IndexAt(first);
                    double from = track.PositionAt(first, index);
                    int lastIndex = track.IndexAt(last);
                    double to = track.PositionAt(last, lastIndex);
                    double min = Math.Min(from, to), max = Math.Max(from, to);
                    for (int i = index + 1; i <= lastIndex; i++)
                    {
                        min = Math.Min(min, track.Points[i].Value);
                        max = Math.Max(max, track.Points[i].Value);
                    }
                    int top = plot.Top + (int)Math.Round((1 - max) * (plot.Height - 1));
                    int bottom = plot.Top + (int)Math.Round((1 - min) * (plot.Height - 1));
                    g.FillRectangle(brush, plot.Left + x, top, 1, bottom - top + 1);
                }
            }
        }

        static void DrawRotations(Graphics g, Track track, Rectangle plot, long start, long end)
        {
            var brushes = Colors.Select(c => new SolidBrush(c)).ToArray();
            try
            {
                int half = plot.Height / 2;
                for (int x = 0; x < plot.Width; x++)
                {
                    long first = TimeAt(start, end, x, plot.Width);
                    if (first - track.End > Track.RotationTailMs) break;
                    long last = Math.Max(first, TimeAt(start, end, x + 1, plot.Width) - 1);
                    int lastIndex = track.IndexAt(last);
                    double clockwise = 0, counterclockwise = 0;
                    for (int i = Math.Max(0, track.IndexAt(first)); i <= lastIndex; i++)
                    {
                        var point = track.Points[i];
                        if (point.Clockwise) clockwise = Math.Max(clockwise, point.Value);
                        else counterclockwise = Math.Max(counterclockwise, point.Value);
                    }
                    if (clockwise > 0) g.FillRectangle(brushes[Math.Min(5, (int)(clockwise * 6))], plot.Left + x, plot.Top, 1, half);
                    if (counterclockwise > 0) g.FillRectangle(brushes[Math.Min(5, (int)(counterclockwise * 6))],
                        plot.Left + x, plot.Top + half, 1, plot.Height - half);
                }
            }
            finally { foreach (var brush in brushes) brush.Dispose(); }
        }

        static long TimeAt(long start, long end, int x, int width)
        {
            if (x == width) return end;
            return start + (long)((end - start) * (x / (double)width));
        }

        internal static long PreviewStart(long span, long time)
        {
            long length = Math.Min(span, ZoomLength);
            return Math.Max(0, Math.Min(time - length / 2, span - length));
        }

        bool InPlot(int x) { return PlotWidth >= 10 && x >= LabelWidth && x <= LabelWidth + PlotWidth; }

        protected override void OnMouseClick(MouseEventArgs e)
        {
            base.OnMouseClick(e);
            if (e.Button != MouseButtons.Left || !canSeek || ClickAt == null || !InPlot(e.X)) return;
            DismissPreview();
            ClickAt(TimeAt(0, span, e.X - LabelWidth, PlotWidth));
        }

        protected override void OnMouseMove(MouseEventArgs e)
        {
            base.OnMouseMove(e);
            if (e.Button != MouseButtons.None || tracks.Length == 0 || !InPlot(e.X))
            {
                DismissPreview();
                return;
            }
            hoverPoint = e.Location;
            if (!hoverTimer.Enabled) hoverTimer.Start();
        }

        protected override void OnMouseLeave(EventArgs e)
        {
            DismissPreview();
            base.OnMouseLeave(e);
        }

        protected override void OnVisibleChanged(EventArgs e)
        {
            if (!Visible) DismissPreview();
            base.OnVisibleChanged(e);
        }

        void ShowPreview()
        {
            hoverTimer.Stop();
            var owner = FindForm();
            if (!Visible || owner == null || owner.WindowState == FormWindowState.Minimized ||
                tracks.Length == 0 || !InPlot(hoverPoint.X)) return;
            long time = TimeAt(0, span, hoverPoint.X - LabelWidth, PlotWidth);
            long length = Math.Min(span, ZoomLength);
            long start = PreviewStart(span, time);
            var pointer = PointToScreen(hoverPoint);
            var area = Screen.FromPoint(pointer).WorkingArea;
            var size = new Size(Math.Min(area.Width, 600), Math.Min(area.Height, 62 + tracks.Length * 34));
            int left = Math.Max(area.Left, Math.Min(pointer.X - size.Width / 2, area.Right - size.Width));
            int top = PointToScreen(DrawingPoint.Empty).Y - size.Height - 8;
            if (top < area.Top)
                top = Math.Min(area.Bottom - size.Height, PointToScreen(new DrawingPoint(0, Height)).Y + 8);
            if (preview == null) preview = new TimelinePreview();
            preview.Bounds = new Rectangle(left, Math.Max(area.Top, top), size.Width, size.Height);
            preview.UpdateRange(tracks, start, start + length, time);
            if (!preview.Visible) preview.Show(owner);
        }

        public void DismissPreview()
        {
            hoverTimer.Stop();
            if (preview != null && preview.Visible) preview.Hide();
        }

        protected override void OnSizeChanged(EventArgs e)
        {
            ClearChart();
            DismissPreview();
            base.OnSizeChanged(e);
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing)
            {
                DismissPreview();
                hoverTimer.Dispose();
                if (preview != null) preview.Dispose();
                ClearChart();
            }
            base.Dispose(disposing);
        }

        void ClearChart()
        {
            if (chart == null) return;
            chart.Dispose();
            chart = null;
        }

        sealed class TimelinePreview : Form
        {
            Track[] tracks;
            long start, end, time;

            public TimelinePreview()
            {
                StartPosition = FormStartPosition.Manual;
                FormBorderStyle = FormBorderStyle.None;
                ShowInTaskbar = false;
                DoubleBuffered = true;
            }

            protected override bool ShowWithoutActivation { get { return true; } }

            protected override CreateParams CreateParams
            {
                get
                {
                    var parameters = base.CreateParams;
                    parameters.ExStyle |= 0x08000000 | 0x80; // No activation and no taskbar button.
                    return parameters;
                }
            }

            public void UpdateRange(Track[] values, long first, long last, long cursor)
            {
                tracks = values;
                start = first;
                end = last;
                time = cursor;
                Invalidate();
            }

            protected override void OnPaint(PaintEventArgs e)
            {
                base.OnPaint(e);
                if (tracks == null || ClientSize.Width <= LabelWidth + RightPadding || ClientSize.Height < 40) return;
                DrawChart(e.Graphics, ClientSize, tracks, start, end);
                DrawMarker(e.Graphics, ClientSize, start, end, time, Style.Accent, "光标 ");
                using (var outline = new Pen(Style.Line))
                    e.Graphics.DrawRectangle(outline, 0, 0, ClientSize.Width - 1, ClientSize.Height - 1);
            }
        }
    }

    sealed class SettingsWindow : Form
    {
        readonly Preferences settings;
        readonly ListBox folders = new ListBox();
        readonly NumericUpDown strength, offset, poll, fontSize, background;
        readonly CheckBox advance, floating, clickThrough;

        public SettingsWindow(Preferences settings)
        {
            this.settings = settings;
            Text = "SyncPlayer 设置";
            Font = Style.Font;
            BackColor = Style.Surface;
            ForeColor = Style.Text;
            StartPosition = FormStartPosition.CenterParent;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            ClientSize = new Size(550, 455);
            var grid = Style.Table(2, 27, 0, 37, 34, 34, 34, 34, 34, 34, 39);
            grid.Padding = new Padding(16);
            grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 57));
            grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 43));
            grid.Controls.Add(Style.Label("脚本文件夹", 10, true), 0, 0);
            folders.Dock = DockStyle.Fill;
            folders.BackColor = Style.Background;
            folders.ForeColor = Style.Text;
            folders.HorizontalScrollbar = true;
            folders.Items.AddRange(settings.ScriptFolders.Cast<object>().ToArray());
            grid.Controls.Add(folders, 0, 1);
            grid.SetColumnSpan(folders, 2);
            var folderButtons = Style.Row(Style.Button("添加文件夹", AddFolder), Style.Button("移除所选", () =>
            {
                if (folders.SelectedIndex >= 0) folders.Items.RemoveAt(folders.SelectedIndex);
            }));
            grid.Controls.Add(folderButtons, 0, 2);
            grid.SetColumnSpan(folderButtons, 2);

            strength = Numeric(grid, 3, "CSV 旋转强度（%）", 0, 200, 10, settings.Strength);
            offset = Numeric(grid, 4, "同步偏移（毫秒，正值提前）", -5000, 5000, 25, settings.Offset);
            poll = Numeric(grid, 5, "同步采样间隔（毫秒）", 15, 100, 5, settings.PollInterval);
            fontSize = Numeric(grid, 6, "悬浮字幕字号", 14, 48, 1, settings.SubtitleSize);
            background = Numeric(grid, 7, "悬浮字幕背景不透明度（%）", 0, 100, 5, settings.SubtitleBackground);
            advance = Check("自动播放下一项", settings.AutoAdvance);
            floating = Check("显示悬浮字幕", settings.Floating);
            clickThrough = Check("字幕鼠标穿透", settings.ClickThrough);
            var checkRow = Style.Row(advance, floating, clickThrough);
            grid.Controls.Add(checkRow, 0, 8);
            grid.SetColumnSpan(checkRow, 2);
            var save = Style.Button("保存设置", () => { Save(); DialogResult = DialogResult.OK; }, true);
            var cancel = Style.Button("取消", () => DialogResult = DialogResult.Cancel);
            grid.Controls.Add(Style.Row(save, cancel), 1, 9);
            AcceptButton = save;
            CancelButton = cancel;
            Controls.Add(grid);
        }

        void AddFolder()
        {
            using (var dialog = new FolderBrowserDialog { Description = "选择自动匹配脚本的文件夹", ShowNewFolderButton = false })
            {
                if (dialog.ShowDialog(this) == DialogResult.OK && !folders.Items.Cast<string>().Contains(dialog.SelectedPath, StringComparer.OrdinalIgnoreCase))
                    folders.Items.Add(dialog.SelectedPath);
            }
        }

        void Save()
        {
            settings.ScriptFolders = folders.Items.Cast<string>().ToList();
            settings.Strength = (int)strength.Value;
            settings.Offset = (int)offset.Value;
            settings.PollInterval = (int)poll.Value;
            settings.SubtitleSize = (int)fontSize.Value;
            settings.SubtitleBackground = (int)background.Value;
            settings.AutoAdvance = advance.Checked;
            settings.Floating = floating.Checked;
            settings.ClickThrough = clickThrough.Checked;
        }

        static CheckBox Check(string text, bool value)
        {
            return new CheckBox { Text = text, Checked = value, AutoSize = true, ForeColor = Style.Text, Margin = new Padding(0, 4, 14, 0) };
        }

        static NumericUpDown Numeric(TableLayoutPanel grid, int row, string text, int low, int high, int step, int value)
        {
            var field = new NumericUpDown
            {
                BackColor = Style.Raised, ForeColor = Style.Text, Minimum = low, Maximum = high,
                Increment = step, Value = value, Width = 95
            };
            grid.Controls.Add(Style.Label(text), 0, row);
            grid.Controls.Add(field, 1, row);
            return field;
        }
    }
}
