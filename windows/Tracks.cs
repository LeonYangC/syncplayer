using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using System.Web.Script.Serialization;

namespace SyncPlayer.Windows
{
    enum Lane { Funscript, CsvLeft, CsvRight }

    sealed class Point
    {
        public readonly long At;
        public readonly double Value;
        public readonly bool Clockwise;

        public Point(long at, double value, bool clockwise = true)
        {
            At = at;
            Value = value;
            Clockwise = clockwise;
        }
    }

    sealed class Track
    {
        public const int RotationTailMs = 100;
        public readonly Lane Lane;
        public readonly Point[] Points;
        public long End { get { return Points[Points.Length - 1].At; } }

        public Track(Lane lane, IEnumerable<Point> points)
        {
            Lane = lane;
            Points = points.OrderBy(p => p.At).GroupBy(p => p.At).Select(g => g.First()).ToArray();
            if (Points.Length == 0) throw new FormatException("脚本中没有动作。");
        }

        public int IndexAt(long time)
        {
            int left = 0, right = Points.Length;
            while (left < right)
            {
                int middle = left + (right - left) / 2;
                if (Points[middle].At <= time) left = middle + 1;
                else right = middle;
            }
            return left - 1;
        }

        public double PositionAt(long time, int index)
        {
            var from = Points[index];
            if (index == Points.Length - 1) return from.Value;
            var to = Points[index + 1];
            return from.Value + (to.Value - from.Value) * (time - from.At) / (to.At - from.At);
        }

        public static string Name(Lane lane)
        {
            switch (lane)
            {
                case Lane.Funscript: return "Funscript 位置";
                case Lane.CsvLeft: return "CSV 左／单轨";
                default: return "CSV 右";
            }
        }
    }

    static class Json
    {
        public static JavaScriptSerializer Serializer()
        {
            return new JavaScriptSerializer { MaxJsonLength = 32 * 1024 * 1024 };
        }

        public static Dictionary<string, object> Map(object value)
        {
            return value as Dictionary<string, object> ?? new Dictionary<string, object>();
        }

        public static object Get(Dictionary<string, object> map, string key)
        {
            object result;
            return map.TryGetValue(key, out result) ? result : null;
        }

        public static object[] Array(object value) { return value as object[] ?? new object[0]; }
        public static int Int(object value, int fallback = 0) { int n; return int.TryParse(Convert.ToString(value, CultureInfo.InvariantCulture), out n) ? n : fallback; }
    }

    static class TrackFiles
    {
        static readonly string[] MediaExtensions = ".mp3 .wav .mp4 .mkv .avi .mov .flac .aac .ogg .webm .m4a .3gp".Split(' ');
        static readonly string[] AudioOnlyExtensions = ".mp3 .wav .flac .aac .m4a".Split(' ');
        public static readonly string[] SubtitleExtensions = ".srt .vtt .ass .ssa".Split(' ');

        public static bool IsMedia(string path) { return MediaExtensions.Contains(Path.GetExtension(path), StringComparer.OrdinalIgnoreCase); }
        public static bool IsAudioOnly(string path) { return AudioOnlyExtensions.Contains(Path.GetExtension(path), StringComparer.OrdinalIgnoreCase); }
        public static bool IsSubtitle(string path) { return SubtitleExtensions.Contains(Path.GetExtension(path), StringComparer.OrdinalIgnoreCase); }
        public static bool HasExtension(string path, string ext) { return String.Equals(Path.GetExtension(path), ext, StringComparison.OrdinalIgnoreCase); }
        public static string ReadText(string path) { return File.ReadAllText(path); }

        public static Track[] Load(string path)
        {
            return Parse(ReadText(path), HasExtension(path, ".funscript"));
        }

        public static Track[] Parse(string content, bool funscript)
        {
            if (funscript)
            {
                var root = Json.Map(Json.Serializer().DeserializeObject(content));
                bool inverted = Object.Equals(Json.Get(root, "inverted"), true);
                double range;
                if (!Number(Convert.ToString(Json.Get(root, "range"), CultureInfo.InvariantCulture), out range)) range = 100;
                range = Clamp(range / 100, 0, 1);
                var points = Json.Array(Json.Get(root, "actions")).Select((raw, index) =>
                {
                    var action = Json.Map(raw);
                    double time;
                    double position;
                    if (!Number(Convert.ToString(Json.Get(action, "at"), CultureInfo.InvariantCulture), out time) ||
                        !Number(Convert.ToString(Json.Get(action, "pos"), CultureInfo.InvariantCulture), out position))
                        throw new FormatException("Funscript 动作 #" + (index + 1) + " 缺少有效的 at 或 pos。");
                    double value = Clamp(position / 100, 0, 1);
                    if (inverted) value = 1 - value;
                    return new Point(Milliseconds(time), .5 + (value - .5) * range);
                });
                return new[] { new Track(Lane.Funscript, points) };
            }

            return ParseCsv(content);
        }

        static Track[] ParseCsv(string content)
        {
            var rows = content.TrimStart('\uFEFF').Split('\n').Select((line, index) => new CsvRow(line, index + 1))
                .Where(r => r.Cells.Length >= 2).ToList();
            if (rows.Count == 0) throw new FormatException("CSV 中没有数据。");
            var header = rows[0].Cells.Any(IsNumber) ? new string[0] : rows[0].Cells.Select(NormalizeHeader).ToArray();
            if (header.Length > 0) rows.RemoveAt(0);
            if (rows.Count == 0) throw new FormatException("CSV 中没有动作。");

            int timeColumn = FindColumn(header, "at time timestamp t ms milliseconds seconds sec s timems timestampms timeseconds timestampseconds");
            if (timeColumn < 0) timeColumn = 0;
            var data = rows.Where(r => IsNumber(r.Cell(timeColumn))).ToArray();
            if (data.Length == 0) throw new FormatException("CSV 中没有有效时间。");

            bool dualHeader = header.Length >= 5 &&
                (header[1].StartsWith("left") || header[1].StartsWith("ldir")) &&
                (header[3].StartsWith("right") || header[3].StartsWith("rdir"));
            bool dual = dualHeader || data.Any(r => r.Cells.Length == 5 && IsDirection(r.Cell(1)) &&
                IsDirection(r.Cell(3)) && IsNumber(r.Cell(2)) && IsNumber(r.Cell(4)));
            bool directional = dual || (header.Length >= 3 && (header[1] == "direction" || header[1] == "dir")) ||
                data.Any(r => r.Cells.Length == 3 && IsDirection(r.Cell(1)) && IsNumber(r.Cell(2)));
            int valueColumn = directional ? 2 : FindColumn(header, "pos position p value stroke speed strength");
            if (valueColumn < 0) valueColumn = 1;
            double[] times = data.Select(r => r.NumberAt(timeColumn)).ToArray();
            string timeHeader = timeColumn < header.Length ? header[timeColumn] : "";
            double multiplier = TimeMultiplier(timeHeader, times, directional);
            double[] values = data.Select(r => r.NumberAt(valueColumn)).ToArray();
            double scale = directional || values.Any(v => v > 1 || v < 0) ? 100 : 1;

            var ordered = data.Select((row, i) => new { Row = row, At = Milliseconds(times[i] * multiplier), Value = Clamp(values[i] / scale, 0, 1) })
                .OrderBy(r => r.At).GroupBy(r => r.At).Select(g => g.First()).ToArray();
            var left = new List<Point>();
            var right = new List<Point>();
            foreach (var item in ordered)
            {
                bool clockwise = directional ? item.Row.DirectionAt(1) : left.Count == 0 || item.Value >= left[left.Count - 1].Value;
                left.Add(new Point(item.At, item.Value, clockwise));
                if (dual) right.Add(new Point(item.At, Clamp(item.Row.NumberAt(4) / 100, 0, 1), item.Row.DirectionAt(3)));
            }
            return dual ? new[] { new Track(Lane.CsvLeft, left), new Track(Lane.CsvRight, right) } :
                new[] { new Track(Lane.CsvLeft, left) };
        }

        static double TimeMultiplier(string header, double[] times, bool ufo)
        {
            if (header.Contains("ms") || header.Contains("millisecond")) return 1;
            if (header.Contains("sec") || header == "s") return 1000;
            if (ufo) return 100;
            if (times.Any(t => t != Math.Truncate(t))) return 1000;
            var deltas = times.Skip(1).Select((t, i) => t - times[i]).Where(t => t > 0).OrderBy(t => t).ToArray();
            return (deltas.Length > 0 && deltas[deltas.Length / 2] < 50) || times.Max() > 10000 ? 1 : 1000;
        }

        static string NormalizeHeader(string text) { return Regex.Replace(text.ToLowerInvariant(), @"[\s_\-]", ""); }
        static int FindColumn(string[] header, string names) { return Array.FindIndex(header, h => names.Split(' ').Contains(h)); }
        static long Milliseconds(double value)
        {
            if (value >= long.MaxValue || Double.IsInfinity(value)) throw new FormatException("脚本时间超出范围。");
            return (long)Math.Round(Math.Max(0, value), MidpointRounding.AwayFromZero);
        }

        static bool Number(string text, out double result)
        {
            return Double.TryParse(text, NumberStyles.Float, CultureInfo.InvariantCulture, out result) &&
                !Double.IsNaN(result) && !Double.IsInfinity(result);
        }

        static bool IsNumber(string text) { double n; return Number(text, out n); }
        static bool IsDirection(string text) { double n; return Number(text, out n) && (n == 0 || n == 1); }
        public static double Clamp(double value, double min, double max) { return Math.Max(min, Math.Min(value, max)); }

        sealed class CsvRow
        {
            public readonly string[] Cells;
            readonly int line;

            public CsvRow(string text, int line)
            {
                this.line = line;
                char delimiter = text.Contains('\t') ? '\t' : text.Contains(';') && !text.Contains(',') ? ';' : ',';
                Cells = text.Split(delimiter).Select(s => s.Trim().Trim('"')).ToArray();
            }

            public string Cell(int index) { return index < Cells.Length ? Cells[index] : ""; }
            public double NumberAt(int index)
            {
                double value;
                if (!Number(Cell(index), out value)) throw new FormatException("CSV 第 " + line + " 行的第 " + (index + 1) + " 列无效。");
                return value;
            }

            public bool DirectionAt(int index)
            {
                if (!IsDirection(Cell(index))) throw new FormatException("CSV 第 " + line + " 行的旋转方向应为 0 或 1。");
                return NumberAt(index) == 1;
            }
        }
    }

    static class MediaMatching
    {
        public static string Script(string media, IEnumerable<string> candidates, string extension)
        {
            string stem = Path.GetFileNameWithoutExtension(media);
            string[] files = candidates.Where(f => TrackFiles.HasExtension(f, extension)).ToArray();
            var exact = files.FirstOrDefault(f => Same(Path.GetFileNameWithoutExtension(f), stem));
            if (exact != null) return exact;
            if (extension != ".csv") return files.FirstOrDefault(f => Same(Path.GetFileNameWithoutExtension(f), Path.GetFileName(media)));
            exact = files.FirstOrDefault(f => Same(Path.GetFileNameWithoutExtension(f), stem + "UFO"));
            if (exact != null) return exact;

            string title = Normalize(stem);
            if (title.Length == 0) return null;
            return files.Select(f => new { Path = f, Score = Similarity(title, Normalize(Path.GetFileNameWithoutExtension(f))) })
                .Where(f => f.Score >= .85).OrderByDescending(f => f.Score).Select(f => f.Path).FirstOrDefault();
        }

        public static string Subtitle(string media, IEnumerable<string> candidates)
        {
            string stem = Path.GetFileNameWithoutExtension(media);
            string filename = Path.GetFileName(media);
            return candidates.Where(TrackFiles.IsSubtitle).FirstOrDefault(f =>
                Same(Path.GetFileNameWithoutExtension(f), stem) || Same(Path.GetFileNameWithoutExtension(f), filename));
        }

        static bool Same(string a, string b) { return String.Equals(a, b, StringComparison.OrdinalIgnoreCase); }

        static string Normalize(string stem)
        {
            stem = Regex.Replace(stem.ToLowerInvariant(), @"[\[(（【].*?[\])）】]", "");
            stem = Regex.Replace(stem, @"ufo\s*tw|ufo|緩和|乳輪有|乳輪無", "");
            return new string(stem.Where(Char.IsLetterOrDigit).ToArray());
        }

        static double Similarity(string a, string b)
        {
            var row = Enumerable.Range(0, b.Length + 1).ToArray();
            for (int i = 0; i < a.Length; i++)
            {
                int diagonal = row[0];
                row[0]++;
                for (int j = 0; j < b.Length; j++)
                {
                    int above = row[j + 1];
                    row[j + 1] = Math.Min(Math.Min(row[j] + 1, above + 1), diagonal + (a[i] == b[j] ? 0 : 1));
                    diagonal = above;
                }
            }
            return 1 - (double)row[b.Length] / Math.Max(a.Length, b.Length);
        }
    }
}
