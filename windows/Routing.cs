using System;
using System.Collections.Generic;
using System.Linq;

namespace SyncPlayer.Windows
{
    sealed class Output
    {
        public int Device;
        public int Feature;
        public string Type;
        public string Name;
        public int Min;
        public int Max;
        public int MinDuration;
        public int MaxDuration;
        public int TimingGap;

        public bool IsPosition { get { return Type == "Position" || IsTimed; } }
        public bool IsTimed { get { return Type == "LinearCmd" || Type == "HwPositionWithDuration"; } }
        public string Address { get { return Device + "/" + Feature; } }
        public string Identity { get { return Address + "/" + Type; } }

        public override string ToString()
        {
            var mode = IsTimed ? "定时位置" : Type == "Position" ? "实时位置" :
                Type == "ScalarCmd" || Min == 0 && Type == "Rotate" ? "单向旋转" : "旋转";
            return Name + "  ·  " + mode + "  #" + Device + "/" + Feature;
        }

        public bool Supports(Lane lane) { return IsPosition == (lane == Lane.Funscript); }
    }

    sealed class Device
    {
        public string Name;
        public int Index;
        public Output[] Outputs;
    }

    sealed class Message
    {
        public readonly string Name;
        public readonly Dictionary<string, object> Body;

        public Message(string name, params object[] fields)
        {
            Name = name;
            Body = Fields(fields);
        }

        public static Dictionary<string, object> Fields(params object[] values)
        {
            var result = new Dictionary<string, object>();
            for (int i = 0; i < values.Length; i += 2) result.Add((string)values[i], values[i + 1]);
            return result;
        }

        public static Message Read(string name, Dictionary<string, object> body)
        {
            var msg = new Message(name);
            foreach (var field in body) msg.Body.Add(field.Key, field.Value);
            return msg;
        }

        public Dictionary<string, object> Frame(int id)
        {
            var fields = new Dictionary<string, object>(Body);
            fields.Add("Id", id);
            return Fields(Name, fields);
        }
    }

    static class Buttplug
    {
        public static Device ParseDevice(Dictionary<string, object> raw, int version, int fallbackIndex)
        {
            int index = Json.Int(Json.Get(raw, "DeviceIndex"), fallbackIndex);
            string name = Json.Get(raw, "DeviceDisplayName") as string ?? Json.Get(raw, "DeviceName") as string ?? "设备";
            int gap = Math.Max(0, Json.Int(Json.Get(raw, "DeviceMessageTimingGap")));
            var items = new List<Output>();
            if (version == 4)
            {
                foreach (var item in Json.Map(Json.Get(raw, "DeviceFeatures")))
                {
                    var feature = Json.Map(item.Value);
                    int featureIndex = Json.Int(Json.Get(feature, "FeatureIndex"), Json.Int(item.Key, -1));
                    string description = Json.Get(feature, "FeatureDescription") as string;
                    var types = Json.Map(Json.Get(feature, "Output"));
                    foreach (var type in new[] { "HwPositionWithDuration", "Position", "Rotate" })
                    {
                        if (featureIndex < 0 || !types.ContainsKey(type)) continue;
                        var settings = Json.Map(types[type]);
                        var range = Json.Array(Json.Get(settings, "Value"));
                        if (range.Length != 2) continue;
                        var output = NewOutput(type, index, featureIndex, name, description, gap);
                        output.Min = Json.Int(range[0]);
                        output.Max = Json.Int(range[1]);
                        if (output.Max <= output.Min || type == "Rotate" && (output.Min > 0 || output.Max < 0)) continue;
                        if (output.IsTimed)
                        {
                            var duration = Json.Array(Json.Get(settings, "Duration"));
                            if (duration.Length != 2) continue;
                            output.MinDuration = Math.Max(1, Json.Int(duration[0]));
                            output.MaxDuration = Json.Int(duration[1], int.MaxValue);
                            if (output.MaxDuration < output.MinDuration) continue;
                        }
                        items.Add(output);
                    }
                }
            }
            else
            {
                var commands = Json.Map(Json.Get(raw, "DeviceMessages"));
                foreach (string type in new[] { "LinearCmd", "RotateCmd", "ScalarCmd" })
                {
                    var attrs = Json.Array(Json.Get(commands, type));
                    for (int i = 0; i < attrs.Length; i++)
                    {
                        var attr = Json.Map(attrs[i]);
                        if (type == "ScalarCmd" && !Object.Equals(Json.Get(attr, "ActuatorType"), "Rotate")) continue;
                        items.Add(NewOutput(type, index, i, name, Json.Get(attr, "FeatureDescriptor") as string, gap));
                    }

                    if (type == "ScalarCmd") continue;
                    int count = Json.Int(Json.Get(Json.Map(Json.Get(commands, type)), "FeatureCount"));
                    for (int i = 0; attrs.Length == 0 && i < Math.Min(256, count); i++)
                        items.Add(NewOutput(type, index, i, name, null, gap));
                }

                if (items.Any(o => o.Type == "RotateCmd")) items.RemoveAll(o => o.Type == "ScalarCmd");
            }

            return new Device { Index = index, Name = name, Outputs = items.OrderBy(o => o.Feature).ToArray() };
        }

        static Output NewOutput(string type, int device, int feature, string deviceName, string description, int gap)
        {
            return new Output
            {
                Device = device, Feature = feature, Type = type, TimingGap = gap,
                Name = String.IsNullOrWhiteSpace(description) || description == "N/A" ? deviceName : deviceName + " / " + description,
                MinDuration = 1, MaxDuration = int.MaxValue
            };
        }

        public static Message Rotate(Output channel, double speed, bool clockwise)
        {
            if (channel.Type == "RotateCmd")
                return new Message("RotateCmd", "DeviceIndex", channel.Device, "Rotations",
                    new[] { Message.Fields("Index", channel.Feature, "Speed", speed, "Clockwise", clockwise) });
            if (channel.Type == "ScalarCmd")
                return new Message("ScalarCmd", "DeviceIndex", channel.Device, "Scalars",
                    new[] { Message.Fields("Index", channel.Feature, "Scalar", speed, "ActuatorType", "Rotate") });
            int value = (int)Math.Round(speed * (clockwise ? channel.Max : channel.Min), MidpointRounding.AwayFromZero);
            return OutputCommand(channel, Message.Fields("Value", value));
        }

        public static Message Position(Output channel, double position, int duration)
        {
            if (channel.Type == "LinearCmd")
                return new Message("LinearCmd", "DeviceIndex", channel.Device, "Vectors",
                    new[] { Message.Fields("Index", channel.Feature, "Position", position, "Duration", duration) });
            int value = (int)Math.Round(channel.Min + position * ((double)channel.Max - channel.Min), MidpointRounding.AwayFromZero);
            return OutputCommand(channel, channel.IsTimed ? Message.Fields("Value", value, "Duration", duration) : Message.Fields("Value", value));
        }

        static Message OutputCommand(Output channel, Dictionary<string, object> body)
        {
            return new Message("OutputCmd", "DeviceIndex", channel.Device, "FeatureIndex", channel.Feature,
                "Command", Message.Fields(channel.Type, body));
        }

        public static IEnumerable<Message> Stop(int version, IEnumerable<Output> channels)
        {
            if (version == 4)
                return channels.GroupBy(o => o.Address).Select(g => g.First()).Select(o =>
                    new Message("StopCmd", "DeviceIndex", o.Device, "FeatureIndex", o.Feature, "Inputs", false, "Outputs", true));
            return channels.Select(o => o.Device).Distinct().Select(i => new Message("StopDeviceCmd", "DeviceIndex", i));
        }

        public static IEnumerable<Message> StopScript(int version, Output[] channels, ISet<int> sharedDevices)
        {
            if (version == 4) return Stop(version, channels);
            // Legacy StopDeviceCmd would also stop the other script on a shared device.
            // A position move already sent to a shared device completes its current segment.
            var dedicated = Stop(version, channels.Where(o => !sharedDevices.Contains(o.Device)));
            var zeroRotation = channels.Where(o => !o.IsPosition && sharedDevices.Contains(o.Device))
                .Select(o => Rotate(o, 0, true));
            return dedicated.Concat(Batch(zeroRotation));
        }

        public static IEnumerable<Message> Batch(IEnumerable<Message> messages)
        {
            // Older servers may dispatch separate messages to one motor array back to back.
            // Combine their subcommands so both sides of a dual-channel device update together.
            foreach (var group in messages.GroupBy(m => new { m.Name, Device = m.Body["DeviceIndex"] }))
            {
                string field;
                switch (group.Key.Name)
                {
                    case "RotateCmd": field = "Rotations"; break;
                    case "ScalarCmd": field = "Scalars"; break;
                    case "LinearCmd": field = "Vectors"; break;
                    default:
                        foreach (var message in group) yield return message;
                        continue;
                }
                var values = group.SelectMany(m => (Dictionary<string, object>[])m.Body[field]).ToArray();
                yield return new Message(group.Key.Name, "DeviceIndex", group.Key.Device, field, values);
            }
        }
    }

    sealed class Scheduler
    {
        readonly Dictionary<Lane, PlaybackLane> state = new Dictionary<Lane, PlaybackLane>();
        public void Reset() { state.Clear(); }

        public void ResetScript(bool position)
        {
            if (position) state.Remove(Lane.Funscript);
            else
            {
                state.Remove(Lane.CsvLeft);
                state.Remove(Lane.CsvRight);
            }
        }

        public Message Update(Track track, Output channel, long time, double strength)
        {
            PlaybackLane last;
            if (!state.TryGetValue(track.Lane, out last))
                state.Add(track.Lane, last = new PlaybackLane());
            int index = track.IndexAt(time);
            if (index < 0) return null;

            var point = track.Points[index];
            if (!channel.IsPosition)
            {
                bool active = time - track.End <= Track.RotationTailMs;
                double value = active ? TrackFiles.Clamp(point.Value * strength, 0, 1) : 0;
                bool clockwise = channel.Type == "ScalarCmd" || !active || point.Clockwise;
                if (last.Index >= 0 && last.Value == value && (value == 0 || last.Clockwise == clockwise)) return null;
                if (last.Index < 0 && !active) return null;
                last.Index = index;
                last.Value = value;
                last.Clockwise = clockwise;
                return Buttplug.Rotate(channel, value, clockwise);
            }

            if (time > track.End && last.Index < 0) return null;
            if (!channel.IsTimed)
            {
                double position = track.PositionAt(time, index);
                int step = (int)Math.Round(position * 10000);
                if (last.Index >= 0 && (last.Value == step || time - last.SentAt < Math.Max(33, channel.TimingGap))) return null;
                last.Index = index;
                last.Value = step;
                last.SentAt = time;
                return Buttplug.Position(channel, position, 0);
            }

            if (last.Index < 0)
            {
                int initial = Math.Max(channel.MinDuration, Math.Min(channel.MaxDuration, 40));
                last.Index = index;
                last.Until = time + initial;
                last.Target = time;
                return Buttplug.Position(channel, track.PositionAt(time, index), initial);
            }

            if (time < last.Until) return null;
            if (index == track.Points.Length - 1 && last.Target >= track.End) return null;
            long next = index < track.Points.Length - 1 ? track.Points[index + 1].At : track.End;
            long remaining = next > time ? next - time : 40;
            int duration = (int)Math.Max(channel.MinDuration, Math.Min(Math.Min(channel.MaxDuration, 500), remaining));
            long target = Math.Min(next, time + duration);
            last.Index = index;
            last.Until = time + duration;
            last.Target = target;
            return Buttplug.Position(channel, track.PositionAt(target, index), duration);
        }

        sealed class PlaybackLane
        {
            public int Index = -1;
            public double Value;
            public bool Clockwise;
            public long SentAt;
            public long Until;
            public long Target;
        }
    }
}
