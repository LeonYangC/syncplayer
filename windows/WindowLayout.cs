using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Windows.Forms;

namespace SyncPlayer.Windows
{
    partial class MainWindow
    {
        const int LibraryWidth = 232;
        const int ConnectionWidth = 296;
        const int LibraryColumn = 0;
        const int ConnectionColumn = 4;
        readonly TableLayoutPanel columns = Style.Table(5, 0);
        readonly ListBox files = new ListBox();
        readonly ListBox deviceList = new ListBox();
        readonly ComboBox url = new ComboBox();
        readonly Panel video = new Panel { Dock = DockStyle.Fill, BackColor = Color.FromArgb(10, 13, 18), Margin = Padding.Empty };
        readonly TableLayoutPanel audioSurface = Style.Table(1, 32, 0);
        readonly Label audioCaption = Style.Label("", 17, true);
        readonly Timeline timeline = new Timeline();
        readonly Dictionary<Lane, ComboBox> selectors = new Dictionary<Lane, ComboBox>();
        readonly Label folderPath = Style.Label("请选择媒体文件夹");
        readonly Label mediaTitle = Style.Label("未选择媒体", 15, true);
        readonly Label mediaHint = Style.Label("打开媒体，或将文件拖到窗口", 11);
        readonly Label clockText = Style.Label("00:00 / 00:00");
        readonly Label status = Style.Label("就绪");
        readonly Label intifaceStatus = Style.Label("未连接");
        readonly Label csvName = Style.Label("未载入");
        readonly Label funscriptName = Style.Label("未载入");
        readonly Label subtitleName = Style.Label("未载入");
        readonly PlaybackTrackBar seek = new PlaybackTrackBar();
        readonly PlaybackTrackBar volume = new PlaybackTrackBar();
        readonly Button connectButton, scanButton, armButton, playButton, parentButton, autoRouteButton;
        readonly Button backButton, forwardButton;
        readonly Button funscriptPause, csvPause;
        readonly Button libraryToggle, connectionToggle;
        readonly ToolTip tips = new ToolTip();

        public MainWindow(Preferences preferences)
        {
            settings = preferences;
            sync = new SyncOutput(error => { SetStatus(error, true); UpdateOutputControls(); });
            AutoScaleMode = AutoScaleMode.Font;
            Font = Style.Font;
            TitleLayout();

            connectButton = Style.Button("连接", ToggleConnection, true);
            scanButton = Style.Button("扫描设备", ToggleScan);
            armButton = Style.Button("启用输出", ToggleOutput, true);
            playButton = Style.Button("播放", TogglePlay, true);
            backButton = Style.Button("后退 10 秒", () => SeekBy(-10000));
            forwardButton = Style.Button("快进 10 秒", () => SeekBy(10000));
            funscriptPause = Style.Button("暂停", () => ToggleScriptPause(Lane.Funscript));
            csvPause = Style.Button("暂停", () => ToggleScriptPause(Lane.CsvLeft));
            parentButton = Style.Button("上一级", BrowseParent);
            autoRouteButton = Style.Button("自动分配", AutoRoute);
            libraryToggle = Style.Button("‹", () => ToggleSidebar(LibraryColumn));
            connectionToggle = Style.Button("›", () => ToggleSidebar(ConnectionColumn));
            BuildLayout();
            UpdateScriptPauseButtons();
            RestoreUrl();
            UpdateOutputControls();

            poll = new Timer { Interval = settings.PollInterval };
            poll.Tick += (s, e) => Poll();
            Shown += (s, e) => StartWindow();
            Deactivate += (s, e) => timeline.DismissPreview();
            FormClosing += ClosingWindow;
            FormClosed += (s, e) => ReleaseResources();
        }

        void TitleLayout()
        {
            Text = "SyncPlayer";
            ClientSize = new Size(1280, 790);
            MinimumSize = new Size(1070, 700);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Style.Background;
            ForeColor = Style.Text;
            KeyPreview = true;
            AllowDrop = true;
            DragEnter += (s, e) => e.Effect = e.Data.GetDataPresent(DataFormats.FileDrop) ? DragDropEffects.Copy : DragDropEffects.None;
            DragDrop += (s, e) => DropFiles((string[])e.Data.GetData(DataFormats.FileDrop));
        }

        void BuildLayout()
        {
            var root = Style.Table(1, 64, 0, 35);
            root.Padding = new Padding(16, 8, 16, 3);

            var top = Style.Table(2, 0);
            top.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            top.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
            top.Controls.Add(Style.Label("SyncPlayer", 23, true), 0, 0);
            var actions = Style.Row(Style.Button("设置", ShowSettings));
            actions.AutoSize = true;
            actions.AutoSizeMode = AutoSizeMode.GrowAndShrink;
            actions.Padding = new Padding(0, 15, 0, 0);
            actions.FlowDirection = FlowDirection.RightToLeft;
            top.Controls.Add(actions, 1, 0);
            root.Controls.Add(top, 0, 0);

            columns.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, LibraryWidth));
            columns.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 26));
            columns.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            columns.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 26));
            columns.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, ConnectionWidth));
            columns.Controls.Add(BuildLibrary(), LibraryColumn, 0);
            columns.Controls.Add(BuildSidebarHandle(libraryToggle), 1, 0);
            columns.Controls.Add(BuildPlayer(), 2, 0);
            columns.Controls.Add(BuildSidebarHandle(connectionToggle), 3, 0);
            columns.Controls.Add(BuildIntiface(), ConnectionColumn, 0);
            UpdateSidebars();
            root.Controls.Add(columns, 0, 1);
            root.Controls.Add(status, 0, 2);
            Controls.Add(root);
        }

        TableLayoutPanel BuildLibrary()
        {
            var panel = Surface(Style.Table(1, 32, 44, 36, 31, 0));
            panel.Controls.Add(Style.Label("媒体库", 14, true), 0, 0);
            panel.Controls.Add(folderPath, 0, 1);
            panel.Controls.Add(Style.Row(Style.Button("选文件夹", ChooseFolder), Style.Button("打开文件", ChooseMedia)), 0, 2);
            panel.Controls.Add(Style.Row(parentButton, Style.Button("刷新", () => { if (browseFolder != null) Browse(browseFolder, true); })), 0, 3);
            SetupList(files);
            files.AccessibleName = "媒体库文件";
            files.DrawMode = DrawMode.OwnerDrawFixed;
            files.ItemHeight = 45;
            files.DrawItem += DrawFile;
            files.DoubleClick += (s, e) => OpenLibrarySelection();
            files.KeyDown += (s, e) => { if (e.KeyCode == Keys.Enter) { OpenLibrarySelection(); e.Handled = true; } };
            panel.Controls.Add(files, 0, 4);
            return panel;
        }

        TableLayoutPanel BuildPlayer()
        {
            var panel = Style.Table(1, 42, 0, 27, 29, -1, -1, -1, 120);
            panel.Margin = new Padding(5, 0, 5, 0);
            panel.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            panel.Controls.Add(mediaTitle, 0, 0);
            mediaHint.TextAlign = ContentAlignment.MiddleCenter;
            mediaHint.BackColor = video.BackColor;
            video.Controls.Add(mediaHint);
            audioSurface.BackColor = Style.Surface;
            audioSurface.Padding = new Padding(22, 10, 22, 28);
            audioSurface.Visible = false;
            var audioLabel = Style.Label("音频", 10, true);
            audioLabel.ForeColor = Style.Accent;
            audioSurface.Controls.Add(audioLabel, 0, 0);
            audioCaption.AccessibleName = "音频字幕";
            audioCaption.TextAlign = ContentAlignment.MiddleCenter;
            audioCaption.AutoEllipsis = false;
            audioCaption.UseMnemonic = false;
            audioSurface.Controls.Add(audioCaption, 0, 1);
            video.Controls.Add(audioSurface);
            panel.Controls.Add(video, 0, 1);
            SetupSlider(seek, 10000);
            SetSeekAvailable(false);
            seek.AccessibleName = "播放进度";
            seek.MouseDown += (s, e) =>
            {
                if (e.Button != MouseButtons.Left) return;
                scrubbing = true;
                sync.Suspend();
            };
            seek.MouseUp += (s, e) =>
            {
                if (e.Button != MouseButtons.Left) return;
                scrubbing = false;
                ApplySeekSlider();
            };
            seek.MouseCaptureChanged += (s, e) => { if (!seek.Capture) scrubbing = false; };
            seek.Scroll += (s, e) =>
            {
                if (scrubbing) clockText.Text = Style.Time(SeekSliderTime()) + " / " + Style.Time(MediaDuration);
                else ApplySeekSlider();
            };
            panel.Controls.Add(seek, 0, 3);

            var buttons = Style.Table(2, 0);
            buttons.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            buttons.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 114));
            var transport = Style.Row(backButton, playButton, forwardButton, Style.Button("停止", StopPlayback));
            transport.AutoSize = true;
            transport.AutoSizeMode = AutoSizeMode.GrowAndShrink;
            transport.Padding = new Padding(0, 2, 0, 8);
            buttons.Controls.Add(clockText, 0, 0);
            SetupSlider(volume, 100);
            volume.AccessibleName = "音量";
            volume.Value = settings.Volume;
            volume.Scroll += (s, e) => SetVolume(volume.Value);
            buttons.Controls.Add(volume, 1, 0);
            tips.SetToolTip(volume, "音量");
            panel.Controls.Add(buttons, 0, 2);
            panel.Controls.Add(transport, 0, 4);

            var assets = Style.Table(5, -1, -1, -1);
            assets.AutoSize = true;
            assets.AutoSizeMode = AutoSizeMode.GrowAndShrink;
            assets.Card = true;
            assets.BackColor = Style.Surface;
            assets.Padding = new Padding(12, 4, 6, 4);
            assets.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 86));
            assets.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            assets.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
            assets.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
            assets.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
            AssetRow(assets, 0, "Funscript", funscriptName, () => PickCompanion(Companion.Funscript), () => ClearCompanion(Companion.Funscript), funscriptPause);
            AssetRow(assets, 1, "CSV", csvName, () => PickCompanion(Companion.Csv), () => ClearCompanion(Companion.Csv), csvPause);
            AssetRow(assets, 2, "字幕", subtitleName, () => PickCompanion(Companion.Subtitle), () => ClearCompanion(Companion.Subtitle));
            panel.Controls.Add(assets, 0, 5);

            var timelineBar = Style.Table(2, -1);
            timelineBar.AutoSize = true;
            timelineBar.AutoSizeMode = AutoSizeMode.GrowAndShrink;
            timelineBar.Padding = new Padding(0, 6, 0, 5);
            timelineBar.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            timelineBar.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
            timelineBar.Controls.Add(Style.Label("脚本时间轴", 9, true), 0, 0);
            timelineBar.Controls.Add(Style.Button("重新匹配", Rematch), 1, 0);
            panel.Controls.Add(timelineBar, 0, 6);
            timeline.ClickAt += time => SeekTo(time - settings.Offset);
            panel.Controls.Add(timeline, 0, 7);
            return panel;
        }

        static void AssetRow(TableLayoutPanel table, int row, string caption, Label name, Action pick, Action clear, Button pause = null)
        {
            table.Controls.Add(Style.Label(caption, 9, true), 0, row);
            table.Controls.Add(name, 1, row);
            var choose = Style.Button("选择", pick);
            choose.AccessibleName = "选择" + caption;
            choose.Margin = new Padding(0, 3, 6, 3);
            var remove = Style.Button("清除", clear);
            remove.AccessibleName = "清除" + caption;
            remove.Margin = choose.Margin;
            table.Controls.Add(choose, 2, row);
            table.Controls.Add(remove, 3, row);
            if (pause != null)
            {
                pause.Margin = choose.Margin;
                table.Controls.Add(pause, 4, row);
            }
        }

        TableLayoutPanel BuildIntiface()
        {
            var panel = Surface(Style.Table(1, 32, 26, 35, 36, 32, 32, 0, 37, 22, 34, 22, 34, 22, 34, 41));
            panel.Controls.Add(Style.Label("Intiface Central", 14, true), 0, 0);
            panel.Controls.Add(Style.Label("WebSocket 地址"), 0, 1);
            SetupCombo(url, false);
            url.AccessibleName = "Intiface WebSocket 地址";
            panel.Controls.Add(url, 0, 2);
            panel.Controls.Add(Style.Row(connectButton, Style.Button("连接诊断", Diagnose)), 0, 3);
            panel.Controls.Add(intifaceStatus, 0, 4);
            panel.Controls.Add(Style.Row(scanButton), 0, 5);
            SetupList(deviceList);
            deviceList.AccessibleName = "已发现的设备";
            panel.Controls.Add(deviceList, 0, 6);

            var routingHeader = Style.Table(2, 0);
            routingHeader.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            routingHeader.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 88));
            routingHeader.Controls.Add(Style.Label("通道路由", 11, true), 0, 0);
            routingHeader.Controls.Add(autoRouteButton, 1, 0);
            panel.Controls.Add(routingHeader, 0, 7);
            int row = 8;
            foreach (Lane lane in Enum.GetValues(typeof(Lane)))
            {
                var currentLane = lane;
                var selector = new ComboBox();
                SetupCombo(selector, true);
                selector.AccessibleName = Track.Name(lane) + "输出通道";
                if (lane == Lane.CsvRight) tips.SetToolTip(selector, "单轨 CSV 可同时输出到已分配的右侧通道。");
                selector.SelectedIndexChanged += (s, e) => RouteChanged(currentLane);
                selectors.Add(lane, selector);
                panel.Controls.Add(Style.Label(Track.Name(lane)), 0, row++);
                panel.Controls.Add(selector, 0, row++);
            }
            panel.Controls.Add(Style.Row(armButton), 0, row);
            return panel;
        }

        static TableLayoutPanel Surface(PlayerTable panel)
        {
            panel.BackColor = Style.Surface;
            panel.Padding = new Padding(12, 10, 12, 10);
            panel.Card = true;
            return panel;
        }

        static void SetupList(ListBox list)
        {
            list.Dock = DockStyle.Fill;
            list.BackColor = Style.Background;
            list.ForeColor = Style.Text;
            list.BorderStyle = BorderStyle.None;
            list.HorizontalScrollbar = true;
            list.IntegralHeight = false;
            list.Margin = Padding.Empty;
        }

        static void SetupCombo(ComboBox combo, bool readOnly)
        {
            combo.Dock = DockStyle.Fill;
            combo.Font = Style.Font;
            combo.BackColor = Style.Raised;
            combo.ForeColor = Style.Text;
            combo.DropDownStyle = readOnly ? ComboBoxStyle.DropDownList : ComboBoxStyle.DropDown;
            combo.FlatStyle = FlatStyle.Flat;
            combo.Margin = new Padding(0, 3, 0, 0);
            if (readOnly)
            {
                combo.DropDownWidth = 420;
                combo.DrawMode = DrawMode.OwnerDrawFixed;
                combo.DrawItem += (sender, e) =>
                {
                    if (SystemInformation.HighContrast) e.DrawBackground();
                    else
                    {
                        bool selected = (e.State & DrawItemState.Selected) != 0 &&
                            (e.State & DrawItemState.ComboBoxEdit) == 0;
                        using (var background = new SolidBrush(selected ? Style.Line : Style.Raised))
                            e.Graphics.FillRectangle(background, e.Bounds);
                    }
                    if (e.Index < 0 || e.Index >= combo.Items.Count) return;
                    var textBounds = new Rectangle(e.Bounds.X + 4, e.Bounds.Y,
                        Math.Max(0, e.Bounds.Width - 8), e.Bounds.Height);
                    TextRenderer.DrawText(e.Graphics, combo.Items[e.Index].ToString(), combo.Font, textBounds,
                        SystemInformation.HighContrast ? e.ForeColor : combo.Enabled ? Style.Text : Style.Muted,
                        TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
                    e.DrawFocusRectangle();
                };
            }
        }

        static void SetupSlider(TrackBar slider, int maximum)
        {
            slider.TickStyle = TickStyle.None;
            slider.AutoSize = false;
            slider.Dock = DockStyle.Fill;
            slider.Margin = Padding.Empty;
            slider.Maximum = maximum;
            slider.SmallChange = Math.Max(1, maximum / 100);
            slider.LargeChange = Math.Max(1, maximum / 20);
        }

        static readonly Font SidebarArrowFont = new Font("Segoe UI", 15);

        static TableLayoutPanel BuildSidebarHandle(Button toggle)
        {
            var rail = Style.Table(1, 0, 34, 0);
            rail.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            toggle.AutoSize = false;
            toggle.Font = SidebarArrowFont;
            toggle.Dock = DockStyle.Fill;
            toggle.Margin = new Padding(2, 0, 2, 0);
            rail.Controls.Add(toggle, 0, 1);
            return rail;
        }

        void ToggleSidebar(int column)
        {
            if (column == LibraryColumn) settings.LibraryVisible = !settings.LibraryVisible;
            else settings.ConnectionVisible = !settings.ConnectionVisible;
            UpdateSidebars();
            SavePreferences();
        }

        void UpdateSidebars()
        {
            columns.SuspendLayout();
            try
            {
                SetSidebar(LibraryColumn, LibraryWidth, settings.LibraryVisible, libraryToggle, "媒体库");
                SetSidebar(ConnectionColumn, ConnectionWidth, settings.ConnectionVisible, connectionToggle, "连接栏");
            }
            finally { columns.ResumeLayout(); }
        }

        void SetSidebar(int column, int width, bool visible, Button toggle, string label)
        {
            columns.GetControlFromPosition(column, 0).Visible = visible;
            columns.ColumnStyles[column].Width = visible ? width : 0;
            toggle.Text = (column == LibraryColumn) == visible ? "‹" : "›";
            toggle.AccessibleName = (visible ? "隐藏" : "显示") + label;
            tips.SetToolTip(toggle, toggle.AccessibleName);
        }

        void SetStatus(string message, bool error = false)
        {
            status.Text = message;
            status.ForeColor = error ? Style.Warning : Style.Muted;
            tips.SetToolTip(status, message);
        }

        void DrawFile(object sender, DrawItemEventArgs e)
        {
            if (e.Index < 0 || e.Index >= files.Items.Count) return;
            var entry = (LibraryEntry)files.Items[e.Index];
            bool current = String.Equals(entry.Path, mediaPath, StringComparison.OrdinalIgnoreCase);
            bool selected = (e.State & DrawItemState.Selected) != 0;
            var bounds = e.Bounds;
            using (var brush = new SolidBrush(selected || current ? Style.Raised : Style.Background))
                e.Graphics.FillRectangle(brush, bounds);
            var icon = new Rectangle(bounds.Left + 6, bounds.Top + 6, 31, bounds.Height - 12);
            var cover = entry.Folder ? FolderCover(entry.Path) : null;
            if (cover != null)
            {
                double scale = Math.Min(icon.Width / (double)cover.Width, icon.Height / (double)cover.Height);
                int width = Math.Max(1, (int)Math.Round(cover.Width * scale));
                int height = Math.Max(1, (int)Math.Round(cover.Height * scale));
                e.Graphics.DrawImage(cover, new Rectangle(icon.Left + (icon.Width - width) / 2,
                    icon.Top + (icon.Height - height) / 2, width, height));
            }
            else
            {
                using (var brush = new SolidBrush(Style.Raised)) e.Graphics.FillRectangle(brush, icon);
                TextRenderer.DrawText(e.Graphics, entry.Folder ? "▰" : "▶", Style.Font, icon, Style.Muted,
                    TextFormatFlags.VerticalCenter | TextFormatFlags.HorizontalCenter);
            }
            TextRenderer.DrawText(e.Graphics, entry.Name, Style.Font,
                new Rectangle(bounds.Left + 45, bounds.Top, Math.Max(1, bounds.Width - 51), bounds.Height),
                current ? Style.Accent : Style.Text, TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
            e.DrawFocusRectangle();
        }
    }
}
