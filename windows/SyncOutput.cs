using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;

namespace SyncPlayer.Windows
{
    // All methods run on the window's synchronization context.
    sealed class SyncOutput
    {
        readonly Scheduler scheduler = new Scheduler();
        readonly Dictionary<string, Output> used = new Dictionary<string, Output>();
        readonly Action<string> failed;
        readonly ScriptState funscript = new ScriptState();
        readonly ScriptState csv = new ScriptState();
        Task stopping = Task.FromResult(0);
        bool sending;
        int generation;
        public IntifaceSession Session { get; set; }
        public bool Armed { get; set; }

        public SyncOutput(Action<string> failed) { this.failed = failed; }

        ScriptState State(Lane lane) { return lane == Lane.Funscript ? funscript : csv; }

        public bool IsPaused(Lane lane) { return State(lane).Paused; }

        public void TogglePause(Lane lane, IEnumerable<Output> routes)
        {
            var script = State(lane);
            script.Paused = !script.Paused;
            script.Revision++;
            bool position = lane == Lane.Funscript;
            scheduler.ResetScript(position);

            var session = Session;
            if (!script.Paused || session == null || !session.IsOpen) return;
            var channels = used.Values.Where(o => o.IsPosition == position && Available(session, o)).ToArray();
            if (channels.Length == 0) return;
            var shared = new HashSet<int>(routes.Where(o => o.IsPosition != position).Select(o => o.Device));
            script.Stopping = Stop(session, channels, Task.WhenAll(stopping, script.Stopping), shared);
        }

        public async void Tick(Track[] tracks, IDictionary<Lane, Output> routes, long time, double strength)
        {
            var session = Session;
            if (sending || !stopping.IsCompleted || !Armed || session == null || !session.IsOpen) return;
            var changes = new List<KeyValuePair<Output, Message>>();
            foreach (var track in tracks)
            {
                var script = State(track.Lane);
                if (script.Paused || !script.Stopping.IsCompleted) continue;
                Output channel;
                if (!routes.TryGetValue(track.Lane, out channel) || !Available(session, channel)) continue;
                var command = scheduler.Update(track, channel, time, strength);
                if (command != null) changes.Add(new KeyValuePair<Output, Message>(channel, command));
            }
            if (changes.Count == 0) return;

            sending = true;
            int current = generation;
            int rotationRevision = csv.Revision;
            bool failedOutput = false;
            try
            {
                var separate = changes.Where(c => session.Version < 4 && IsUfo(c.Key))
                    .GroupBy(c => c.Key.Device).Where(g => g.Count() > 1).SelectMany(g => g).ToArray();
                await Send(session, changes.Except(separate), current);
                foreach (var change in separate)
                {
                    if (current != generation || rotationRevision != csv.Revision) break;
                    await Send(session, new[] { change }, current);
                    await Task.Delay(30);
                }
            }
            catch (Exception error)
            {
                if (current == generation)
                {
                    Armed = false;
                    failed("设备输出已关闭。 " + error.Message);
                    failedOutput = true;
                }
            }
            finally { sending = false; }
            if (failedOutput) await Suspend();
        }

        static bool IsUfo(Output output)
        {
            return !output.IsPosition && output.Name.Replace(".", "").IndexOf("UFO", StringComparison.OrdinalIgnoreCase) >= 0;
        }

        static bool Available(IntifaceSession session, Output output)
        {
            return session.Devices.Any(d => d.Index == output.Device && d.Outputs.Any(o => o.Identity == output.Identity && o.Name == output.Name));
        }

        async Task Send(IntifaceSession session, IEnumerable<KeyValuePair<Output, Message>> batch, int current)
        {
            if (current != generation) return;
            var currentChanges = batch.Where(c => Available(session, c.Key)).ToArray();
            foreach (var change in currentChanges) used[change.Key.Identity] = change.Key;
            await session.Send(Buttplug.Batch(currentChanges.Select(c => c.Value)));
        }

        public Task Suspend()
        {
            generation++;
            scheduler.Reset();
            var session = Session;
            var channels = session == null ? new Output[0] : used.Values.Where(o => Available(session, o)).ToArray();
            used.Clear();
            var pending = Task.WhenAll(stopping, funscript.Stopping, csv.Stopping);
            stopping = channels.Length != 0 && session.IsOpen ? Stop(session, channels, pending) : pending;
            return stopping;
        }

        async Task Stop(IntifaceSession session, Output[] channels, Task previous, ISet<int> shared = null)
        {
            bool stopFailed = false;
            try
            {
                await previous;
                if (session.IsOpen)
                {
                    var active = channels.Where(o => Available(session, o)).ToArray();
                    await session.Send(shared == null ? Buttplug.Stop(session.Version, active) :
                        Buttplug.StopScript(session.Version, active, shared));
                }
            }
            catch (Exception error)
            {
                stopFailed = true;
                Armed = false;
                failed("停止指令未确认。 " + error.Message);
            }
            if (stopFailed) await session.Disconnect();
        }

        sealed class ScriptState
        {
            public bool Paused;
            public int Revision;
            public Task Stopping = Task.FromResult(0);
        }
    }
}
