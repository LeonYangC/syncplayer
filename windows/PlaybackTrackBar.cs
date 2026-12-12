using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace SyncPlayer.Windows
{
    sealed class PlaybackTrackBar : TrackBar
    {
        const int LeftButtonDown = 0x0201;
        const int LeftButtonUp = 0x0202;
        const int LeftButtonDoubleClick = 0x0203;
        const int MouseMoveMessage = 0x0200;
        const int CaptureChanged = 0x0215;
        const uint GetThumbRect = 0x0400 + 25;
        const uint GetChannelRect = 0x0400 + 26;
        bool tracking;

        public PlaybackTrackBar()
        {
            BackColor = Style.Background;
            SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
                ControlStyles.OptimizedDoubleBuffer | ControlStyles.Opaque | ControlStyles.ResizeRedraw, true);
        }

        protected override void WndProc(ref System.Windows.Forms.Message message)
        {
            int x = unchecked((short)message.LParam.ToInt64());
            int y = unchecked((short)(message.LParam.ToInt64() >> 16));
            switch (message.Msg)
            {
                case LeftButtonDown:
                case LeftButtonDoubleClick:
                    if (!Enabled) break;
                    Focus();
                    tracking = true;
                    Capture = true;
                    OnMouseDown(new MouseEventArgs(MouseButtons.Left, 1, x, y, 0));
                    MoveTo(x);
                    Invalidate();
                    return;
                case MouseMoveMessage:
                    if (!tracking) break;
                    MoveTo(x);
                    return;
                case LeftButtonUp:
                    if (!tracking) break;
                    MoveTo(x);
                    tracking = false;
                    Capture = false;
                    OnMouseUp(new MouseEventArgs(MouseButtons.Left, 1, x, y, 0));
                    return;
                case CaptureChanged:
                    tracking = false;
                    Invalidate();
                    break;
            }
            base.WndProc(ref message);
        }

        protected override void OnValueChanged(EventArgs e)
        {
            base.OnValueChanged(e);
            Invalidate();
        }

        protected override void OnGotFocus(EventArgs e)
        {
            base.OnGotFocus(e);
            Invalidate();
        }

        protected override void OnLostFocus(EventArgs e)
        {
            base.OnLostFocus(e);
            Invalidate();
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            bool highContrast = SystemInformation.HighContrast;
            var accent = highContrast ? SystemColors.Highlight : Style.Accent;
            using (var background = new SolidBrush(highContrast ? SystemColors.Control : BackColor))
                e.Graphics.FillRectangle(background, e.ClipRectangle);
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            DrawChannel(e.Graphics, SliderBounds(GetChannelRect), highContrast ? SystemColors.GrayText : Style.Line, accent);
            DrawThumb(e.Graphics, SliderBounds(GetThumbRect), Enabled ? accent : highContrast ? SystemColors.GrayText : Style.Muted,
                highContrast ? SystemColors.ControlText : Style.Text);
            base.OnPaint(e);
        }

        void DrawChannel(Graphics graphics, Rectangle bounds, Color railColor, Color progressColor)
        {
            if (bounds.Width < 2 || bounds.Height < 2) return;
            float height = Math.Min(bounds.Height, 4 * graphics.DpiY / 96);
            float y = bounds.Top + bounds.Height / 2f;
            float left = bounds.Left + height / 2;
            float right = bounds.Right - height / 2;
            if (right <= left) return;
            using (var rail = new Pen(railColor, height) { StartCap = LineCap.Round, EndCap = LineCap.Round })
                graphics.DrawLine(rail, left, y, right, y);
            if (!Enabled || Value == Minimum) return;
            using (var elapsed = new Pen(progressColor, height) { StartCap = LineCap.Round, EndCap = LineCap.Round })
                graphics.DrawLine(elapsed, left, y, left + (right - left) * (Value - Minimum) / (Maximum - Minimum), y);
        }

        void DrawThumb(Graphics graphics, Rectangle bounds, Color thumbColor, Color focusColor)
        {
            if (bounds.Width < 2 || bounds.Height < 2) return;
            float diameter = Math.Min(bounds.Width, bounds.Height) - 1;
            var circle = new RectangleF(bounds.Left + (bounds.Width - diameter) / 2,
                bounds.Top + (bounds.Height - diameter) / 2, diameter, diameter);
            if (Enabled && (Focused || tracking) && diameter > 4)
            {
                using (var focus = new SolidBrush(focusColor)) graphics.FillEllipse(focus, circle);
                float border = Math.Max(1, diameter / 6);
                circle.Inflate(-border, -border);
            }
            using (var thumb = new SolidBrush(thumbColor))
                graphics.FillEllipse(thumb, circle);
        }

        void MoveTo(int x)
        {
            var channel = SliderBounds(GetChannelRect);
            int width = Math.Max(1, channel.Width - 1);
            double fraction = TrackFiles.Clamp((x - channel.Left) / (double)width, 0, 1);
            int target = Minimum + (int)Math.Round(fraction * (Maximum - Minimum));
            if (target == Value) return;
            Value = target;
            OnScroll(EventArgs.Empty);
        }

        Rectangle SliderBounds(uint message)
        {
            NativeRect bounds;
            SendMessage(Handle, message, IntPtr.Zero, out bounds);
            return Rectangle.FromLTRB(bounds.Left, bounds.Top, bounds.Right, bounds.Bottom);
        }

        [StructLayout(LayoutKind.Sequential)]
        struct NativeRect { public int Left, Top, Right, Bottom; }

        [DllImport("user32.dll", EntryPoint = "SendMessageW")]
        static extern IntPtr SendMessage(IntPtr window, uint message, IntPtr wParam, out NativeRect bounds);
    }
}
