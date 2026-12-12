using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace SyncPlayer.Windows
{
    partial class MainWindow
    {
        readonly Dictionary<Lane, Output> routes = new Dictionary<Lane, Output>();
        Device[] discovered = new Device[0];
        bool connecting, disconnecting, changingRoute, scanning;
        string lastConnectionError;

        void RestoreUrl()
        {
            string current = url.Text.Length == 0 ? settings.History.FirstOrDefault() ?? "ws://127.0.0.1:12345" : url.Text;
            url.Items.Clear();
            url.Items.AddRange(settings.History.Cast<object>().ToArray());
            url.Text = current;
        }

        async void ToggleConnection()
        {
            if (connecting || disconnecting || closing) return;
            if (sync.Session != null)
            {
                await CloseConnection();
                return;
            }

            connecting = true;
            lastConnectionError = null;
            UpdateOutputControls();
            try
            {
                var address = IntifaceSession.Address(url.Text);
                var session = await IntifaceSession.Connect(address);
                if (closing) { await session.Disconnect(); return; }
                if (!session.IsOpen) throw new InvalidOperationException("服务器在完成握手后断开了连接。");
                sync.Session = session;
                session.DevicesChanged += (s, entries) => OnUi(s, () => RefreshDevices(entries));
                session.ScanFinished += s => OnUi(s, UpdateOutputControls);
                session.ServerError += (s, reason) => OnUi(s, () => { lastConnectionError = reason; SetStatus(reason, true); });
                session.Closed += (s, reason) => OnUi(s, () => ConnectionClosed(reason));
                if (!session.IsOpen)
                {
                    ConnectionClosed("Intiface 已断开。");
                    return;
                }
                RefreshDevices(session.Devices);
                settings.RememberUrl(address.AbsoluteUri);
                RestoreUrl();
                SavePreferences();
                SetStatus("连接已建立。扫描设备后可分配通道。");
            }
            catch (Exception error)
            {
                lastConnectionError = error.Message;
                if (!closing) SetStatus(error.Message, true);
            }
            finally
            {
                connecting = false;
                if (!closing) UpdateOutputControls();
            }
        }

        async Task CloseConnection()
        {
            var session = sync.Session;
            if (session == null) return;
            disconnecting = true;
            sync.Armed = false;
            UpdateOutputControls();
            await sync.Suspend();
            await session.Disconnect();
            if (session == sync.Session) ConnectionClosed(null);
            disconnecting = false;
            UpdateOutputControls();
        }

        void ConnectionClosed(string reason)
        {
            sync.Armed = false;
            sync.Suspend();
            sync.Session = null;
            routes.Clear();
            RefreshDevices(new Device[0]);
            if (reason != null && !disconnecting && !closing)
            {
                lastConnectionError = reason;
                SetStatus(reason, true);
            }
            UpdateOutputControls();
        }

        void OnUi(IntifaceSession source, Action action)
        {
            if (IsDisposed || !IsHandleCreated) return;
            try
            {
                BeginInvoke((Action)(() => { if (!closing && sync.Session == source) action(); }));
            }
            catch (InvalidOperationException) { }
        }

        async void ToggleScan()
        {
            var session = sync.Session;
            if (session == null || scanning) return;
            scanning = true;
            UpdateOutputControls();
            try { await session.Scan(!session.IsScanning); }
            catch (Exception error)
            {
                lastConnectionError = error.Message;
                if (!closing) SetStatus(error.Message, true);
            }
            finally { scanning = false; if (!closing) UpdateOutputControls(); }
        }

        async void Diagnose()
        {
            string result;
            string addressText = url.Text;
            try { result = await IntifaceSession.TestAddress(IntifaceSession.Address(addressText)); }
            catch (Exception error) { result = error.Message; }
            if (closing) return;
            var session = sync.Session;
            if (session != null && session.IsOpen)
                result += Environment.NewLine + "Buttplug V" + session.Version + " · " + session.ServerName +
                    Environment.NewLine + discovered.Length + " 台设备 · " + discovered.Sum(d => d.Outputs.Length) + " 个可选输出";
            if (lastConnectionError != null) result += Environment.NewLine + lastConnectionError;
            MessageBox.Show(this, addressText + Environment.NewLine + Environment.NewLine + result, "Intiface 连接诊断",
                MessageBoxButtons.OK, MessageBoxIcon.Information);
        }

        void RefreshDevices(Device[] devices)
        {
            discovered = devices;
            var selected = deviceList.SelectedItem as DeviceItem;
            deviceList.Items.Clear();
            deviceList.Items.AddRange(devices.Select(d => new DeviceItem(d)).Cast<object>().ToArray());
            if (selected != null)
            {
                int index = Array.FindIndex(devices, d => d.Index == selected.Index);
                if (index >= 0) deviceList.SelectedIndex = index;
            }

            var previous = routes.ToArray();
            var available = devices.SelectMany(d => d.Outputs).ToArray();
            foreach (var route in previous)
            {
                var replacement = available.FirstOrDefault(o => o.Identity == route.Value.Identity && o.Name == route.Value.Name &&
                    o.Min == route.Value.Min && o.Max == route.Value.Max &&
                    o.MinDuration == route.Value.MinDuration && o.MaxDuration == route.Value.MaxDuration);
                if (replacement == null) routes.Remove(route.Key);
                else routes[route.Key] = replacement;
            }
            if (routes.Count != previous.Length)
            {
                bool wasArmed = sync.Armed;
                sync.Armed = false;
                sync.Suspend();
                if (wasArmed) SetStatus("设备通道已变化，输出已关闭。", true);
            }
            RefreshSelectors(available);
            UpdateOutputControls();
        }

        void RefreshSelectors(Output[] available)
        {
            changingRoute = true;
            try
            {
                foreach (var item in selectors)
                {
                    var combo = item.Value;
                    combo.BeginUpdate();
                    combo.Items.Clear();
                    combo.Items.Add("不输出");
                    var choices = available.Where(o => o.Supports(item.Key)).ToArray();
                    combo.Items.AddRange(choices.Cast<object>().ToArray());
                    Output current;
                    combo.SelectedIndex = routes.TryGetValue(item.Key, out current) ?
                        Array.FindIndex(choices, o => o.Identity == current.Identity) + 1 : 0;
                    combo.EndUpdate();
                }
            }
            finally { changingRoute = false; }
        }

        void RouteChanged(Lane lane)
        {
            if (changingRoute) return;
            var output = selectors[lane].SelectedItem as Output;
            if (output != null && routes.Any(r => r.Key != lane && SameChannel(r.Value, output)))
            {
                RefreshSelectors(discovered.SelectMany(d => d.Outputs).ToArray());
                SetStatus("该设备通道已分配给另一条轨。", true);
                return;
            }

            if (output == null) routes.Remove(lane);
            else routes[lane] = output;
            sync.Armed = false;
            sync.Suspend();
            UpdateOutputControls();
        }

        bool SameChannel(Output first, Output second)
        {
            return sync.Session != null && sync.Session.Version == 4 ? first.Address == second.Address : first.Identity == second.Identity;
        }

        void AutoRoute()
        {
            var selected = deviceList.SelectedItem as DeviceItem;
            var items = discovered.OrderBy(d => selected == null || d.Index != selected.Index).SelectMany(d => d.Outputs).ToArray();
            sync.Armed = false;
            sync.Suspend();
            routes.Clear();
            foreach (Lane lane in Enum.GetValues(typeof(Lane)))
            {
                var output = items.FirstOrDefault(o => o.Supports(lane) && !routes.Values.Any(r => SameChannel(r, o)));
                if (output != null) routes.Add(lane, output);
            }
            RefreshSelectors(items.OrderBy(o => o.Device).ThenBy(o => o.Feature).ToArray());
            UpdateOutputControls();
        }

        void ToggleOutput()
        {
            if (!sync.Armed && (sync.Session == null || !sync.Session.IsOpen || routes.Count == 0)) return;
            sync.Armed = !sync.Armed;
            sync.Suspend();
            SetStatus(sync.Armed ? "设备输出已启用。" : "设备输出已关闭。");
            UpdateOutputControls();
        }

        void UpdateOutputControls()
        {
            var session = sync.Session;
            bool connected = session != null && session.IsOpen && !disconnecting;
            connectButton.Text = connected ? "断开" : "连接";
            connectButton.Enabled = !connecting && !disconnecting && !closing;
            url.Enabled = !connecting && !connected && !disconnecting;
            intifaceStatus.Text = connecting ? "正在连接…" : disconnecting ? "正在断开…" :
                connected ? "已连接  ·  Buttplug V" + session.Version : lastConnectionError == null ? "未连接" : "连接中断或失败";
            intifaceStatus.ForeColor = connected ? Style.Accent : lastConnectionError != null ? Style.Warning : Style.Muted;
            tips.SetToolTip(intifaceStatus, lastConnectionError);
            scanButton.Enabled = connected && !scanning;
            scanButton.Text = connected && session.IsScanning ? "停止扫描" : "扫描设备";
            autoRouteButton.Enabled = connected && discovered.Any(d => d.Outputs.Length > 0);
            armButton.Enabled = connected && routes.Count > 0;
            armButton.Text = sync.Armed ? "关闭输出" : "启用输出";
            armButton.BackColor = sync.Armed ? Style.Warning : Style.Accent;
            foreach (var selector in selectors.Values) selector.Enabled = connected && selector.Items.Count > 1;
        }

        sealed class DeviceItem
        {
            readonly Device device;
            public int Index { get { return device.Index; } }
            public DeviceItem(Device device) { this.device = device; }
            public override string ToString()
            {
                return device.Name + "  ·  #" + device.Index +
                    (device.Outputs.Length == 0 ? "  ·  无兼容输出" : "");
            }
        }
    }
}
