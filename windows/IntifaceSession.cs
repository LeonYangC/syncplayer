using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Net.WebSockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace SyncPlayer.Windows
{
    sealed class IntifaceSession : IDisposable
    {
        static readonly UTF8Encoding Utf8 = new UTF8Encoding(false, true);
        readonly ClientWebSocket socket = new ClientWebSocket();
        readonly CancellationTokenSource lifetime = new CancellationTokenSource();
        readonly SemaphoreSlim sendGate = new SemaphoreSlim(1);
        readonly ConcurrentDictionary<int, TaskCompletionSource<Message>> pending = new ConcurrentDictionary<int, TaskCompletionSource<Message>>();
        readonly Dictionary<int, Device> devices = new Dictionary<int, Device>();
        readonly object deviceGate = new object();
        int nextId;
        int closed;
        Device[] snapshot;
        public readonly int Version;
        public string ServerName { get; private set; }
        public int MaxPingTime { get; private set; }
        public bool IsOpen { get { return closed == 0 && socket.State == WebSocketState.Open; } }
        public Device[] Devices { get { lock (deviceGate) return snapshot ?? new Device[0]; } }
        public event Action<IntifaceSession, Device[]> DevicesChanged;
        public event Action<IntifaceSession, string> Closed;
        public event Action<IntifaceSession> ScanFinished;
        public event Action<IntifaceSession, string> ServerError;
        public bool IsScanning { get; private set; }

        IntifaceSession(int version)
        {
            Version = version;
            socket.Options.Proxy = new WebProxy();
            socket.Options.KeepAliveInterval = Timeout.InfiniteTimeSpan;
        }

        public static Uri Address(string text)
        {
            Uri uri;
            if (!Uri.TryCreate(text.Trim(), UriKind.Absolute, out uri) || (uri.Scheme != "ws" && uri.Scheme != "wss") ||
                uri.UserInfo.Length > 0 || uri.Fragment.Length > 0)
                throw new FormatException("请输入有效的 ws:// 或 wss:// 地址。");
            return uri;
        }

        public static async Task<IntifaceSession> Connect(Uri uri)
        {
            var failures = new List<string>();
            foreach (int version in new[] { 4, 3, 2 })
            {
                var session = new IntifaceSession(version);
                try
                {
                    using (var timeout = new CancellationTokenSource(4000))
                    {
                        await session.socket.ConnectAsync(uri, timeout.Token).ConfigureAwait(false);
                    }
                }
                catch (Exception error)
                {
                    session.Dispose();
                    // A failed transport cannot be fixed by switching the message version.
                    if (failures.Count == 0) throw;
                    failures.Add("V" + version + "：" + error.Message);
                    continue;
                }
                session.RunReceiver();
                try
                {
                    var request = version == 4
                        ? new Message("RequestServerInfo", "ClientName", "SyncPlayer Windows", "ProtocolVersionMajor", 4, "ProtocolVersionMinor", 0)
                        : new Message("RequestServerInfo", "ClientName", "SyncPlayer Windows", "MessageVersion", version);
                    var hello = await session.Request(request, "ServerInfo").ConfigureAwait(false);
                    var versionField = version == 4 ? "ProtocolVersionMajor" : "MessageVersion";
                    if (Json.Int(Json.Get(hello.Body, versionField), -1) != version)
                        throw new IOException("服务器返回了其他协议版本。");
                    session.ServerName = Json.Get(hello.Body, "ServerName") as string;
                    session.MaxPingTime = Math.Max(0, Json.Int(Json.Get(hello.Body, "MaxPingTime")));
                    session.RunHeartbeat();
                    await session.Request(new Message("RequestDeviceList"), "DeviceList").ConfigureAwait(false);
                    return session;
                }
                catch (Exception error)
                {
                    failures.Add("V" + version + "：" + error.Message);
                }
                await session.Disconnect().ConfigureAwait(false);
            }
            throw new IOException("Intiface 握手失败。" + Environment.NewLine + String.Join(Environment.NewLine, failures));
        }

        public static async Task<string> TestAddress(Uri uri)
        {
            using (var tcp = new TcpClient())
            {
                var connection = tcp.ConnectAsync(uri.DnsSafeHost, uri.Port);
                if (await Task.WhenAny(connection, Task.Delay(3000)).ConfigureAwait(false) != connection)
                    throw new TimeoutException("TCP 连接超时。");
                await connection.ConfigureAwait(false);
                return "TCP 连接成功，端口 " + uri.Port + " 可达。";
            }
        }

        public async Task Scan(bool start)
        {
            var previous = IsScanning;
            IsScanning = start;
            try { await Request(new Message(start ? "StartScanning" : "StopScanning"), "Ok").ConfigureAwait(false); }
            catch { IsScanning = previous; throw; }
        }

        public async Task<Message> Request(Message message, string expected)
        {
            var responses = await Exchange(new[] { message }, 1500).ConfigureAwait(false);
            if (responses[0].Name != expected) throw new IOException("收到意外响应：" + responses[0].Name);
            return responses[0];
        }

        public async Task Send(IEnumerable<Message> messages)
        {
            var responses = await Exchange(messages.ToArray(), 1000).ConfigureAwait(false);
            if (responses.Any(m => m.Name != "Ok")) throw new IOException("设备指令未得到确认。");
        }

        async Task<Message[]> Exchange(Message[] messages, int milliseconds)
        {
            if (messages.Length == 0) return new Message[0];
            var ids = new int[messages.Length];
            var responses = new Task<Message>[messages.Length];
            for (int i = 0; i < messages.Length; i++)
            {
                ids[i] = Interlocked.Increment(ref nextId);
                var tcs = new TaskCompletionSource<Message>(TaskCreationOptions.RunContinuationsAsynchronously);
                pending.TryAdd(ids[i], tcs);
                responses[i] = tcs.Task;
            }

            using (var deadline = CancellationTokenSource.CreateLinkedTokenSource(lifetime.Token))
            {
                deadline.CancelAfter(milliseconds);
                try
                {
                    var frame = messages.Select((m, i) => m.Frame(ids[i])).ToArray();
                    byte[] bytes = Utf8.GetBytes(Json.Serializer().Serialize(frame));
                    await sendGate.WaitAsync(deadline.Token).ConfigureAwait(false);
                    try
                    {
                        if (!IsOpen) throw new IOException("Intiface 连接已关闭。");
                        await socket.SendAsync(new ArraySegment<byte>(bytes), WebSocketMessageType.Text, true, deadline.Token).ConfigureAwait(false);
                    }
                    finally { sendGate.Release(); }

                    using (deadline.Token.Register(() =>
                    {
                        foreach (int id in ids)
                        {
                            TaskCompletionSource<Message> response;
                            if (pending.TryRemove(id, out response)) response.TrySetCanceled();
                        }
                    }))
                    {
                        var result = await Task.WhenAll(responses).ConfigureAwait(false);
                        var error = result.FirstOrDefault(m => m.Name == "Error");
                        if (error != null) throw new IOException(Convert.ToString(Json.Get(error.Body, "ErrorMessage")));
                        return result;
                    }
                }
                catch (OperationCanceledException)
                {
                    throw new IOException(lifetime.IsCancellationRequested ? "Intiface 连接已关闭。" : "Intiface 响应超时。");
                }
                finally
                {
                    foreach (int id in ids)
                    {
                        TaskCompletionSource<Message> discarded;
                        if (pending.TryRemove(id, out discarded)) discarded.TrySetCanceled();
                    }
                }
            }
        }

        async void RunReceiver()
        {
            var bytes = new byte[16 * 1024];
            string failure = "Intiface 已关闭连接。";
            try
            {
                while (IsOpen)
                {
                    using (var frame = new MemoryStream())
                    {
                        WebSocketReceiveResult result;
                        do
                        {
                            result = await socket.ReceiveAsync(new ArraySegment<byte>(bytes), lifetime.Token).ConfigureAwait(false);
                            if (result.MessageType == WebSocketMessageType.Close)
                            {
                                if (socket.State == WebSocketState.CloseReceived)
                                {
                                    using (var closeTimeout = new CancellationTokenSource(300))
                                    {
                                        await sendGate.WaitAsync(closeTimeout.Token).ConfigureAwait(false);
                                        try { await socket.CloseOutputAsync(WebSocketCloseStatus.NormalClosure, String.Empty, closeTimeout.Token).ConfigureAwait(false); }
                                        finally { sendGate.Release(); }
                                    }
                                }
                                return;
                            }
                            if (result.MessageType != WebSocketMessageType.Text || frame.Length + result.Count > 4 * 1024 * 1024)
                                throw new IOException("收到无效的 Intiface 消息。");
                            frame.Write(bytes, 0, result.Count);
                        } while (!result.EndOfMessage);

                        var document = Json.Serializer().DeserializeObject(Utf8.GetString(frame.ToArray()));
                        foreach (var raw in Json.Array(document))
                            foreach (var part in Json.Map(raw)) OnMessage(Message.Read(part.Key, Json.Map(part.Value)));
                    }
                }
            }
            catch (Exception error) { failure = error.Message; }
            finally { End(failure); }
        }

        void OnMessage(Message message)
        {
            var body = message.Body;
            Device[] updated = null;
            lock (deviceGate)
            {
                switch (message.Name)
                {
                    case "DeviceList":
                        devices.Clear();
                        var listed = Json.Get(body, "Devices");
                        if (Version == 4)
                            foreach (var entry in Json.Map(listed)) AddDevice(entry.Value, Json.Int(entry.Key, -1));
                        else foreach (var entry in Json.Array(listed)) AddDevice(entry, -1);
                        updated = UpdateSnapshot();
                        break;
                    case "DeviceAdded":
                        AddDevice(body, -1);
                        updated = UpdateSnapshot();
                        break;
                    case "DeviceRemoved":
                        devices.Remove(Json.Int(Json.Get(body, "DeviceIndex"), -1));
                        updated = UpdateSnapshot();
                        break;
                }
            }
            if (updated != null && DevicesChanged != null) DevicesChanged(this, updated);
            if (message.Name == "ScanningFinished")
            {
                IsScanning = false;
                if (ScanFinished != null) ScanFinished(this);
            }
            TaskCompletionSource<Message> response;
            int id = Json.Int(Json.Get(body, "Id"));
            if (pending.TryRemove(id, out response)) response.TrySetResult(message);
            else if (id == 0 && message.Name == "Error" && ServerError != null)
                ServerError(this, Convert.ToString(Json.Get(body, "ErrorMessage")));
        }

        void AddDevice(object raw, int index)
        {
            var device = Buttplug.ParseDevice(Json.Map(raw), Version, index);
            if (device.Index >= 0) devices[device.Index] = device;
        }

        Device[] UpdateSnapshot() { return snapshot = devices.Values.OrderBy(d => d.Index).ToArray(); }

        async void RunHeartbeat()
        {
            if (MaxPingTime <= 0) return;
            int interval = Math.Max(1, MaxPingTime / 3);
            int failures = 0;
            try
            {
                while (IsOpen)
                {
                    await Task.Delay(interval, lifetime.Token).ConfigureAwait(false);
                    try
                    {
                        var result = await Exchange(new[] { new Message("Ping") }, interval).ConfigureAwait(false);
                        if (result[0].Name != "Ok") throw new IOException("Intiface 未确认心跳。");
                        failures = 0;
                    }
                    catch (IOException)
                    {
                        if (++failures == 2)
                        {
                            End("Intiface 心跳超时。");
                            return;
                        }
                    }
                }
            }
            catch (OperationCanceledException) { }
            catch (Exception error) { End(error.Message); }
        }

        public async Task Disconnect()
        {
            if (IsOpen)
            {
                using (var timeout = new CancellationTokenSource(500))
                {
                    try
                    {
                        await sendGate.WaitAsync(timeout.Token).ConfigureAwait(false);
                        try { await socket.CloseOutputAsync(WebSocketCloseStatus.NormalClosure, String.Empty, timeout.Token).ConfigureAwait(false); }
                        finally { sendGate.Release(); }
                    }
                    catch (Exception) { }
                }
            }
            End(null);
        }

        void End(string reason)
        {
            if (Interlocked.Exchange(ref closed, 1) != 0) return;
            lifetime.Cancel();
            socket.Dispose();
            if (Closed != null) Closed(this, reason);
        }

        public void Dispose() { End(null); }
    }
}
