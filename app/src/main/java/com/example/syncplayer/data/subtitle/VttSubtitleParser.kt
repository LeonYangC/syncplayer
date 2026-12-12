package com.example.syncplayer.data.subtitle

import com.example.syncplayer.domain.model.SubtitleCue
import com.example.syncplayer.domain.model.SubtitleTrack

class VttSubtitleParser {
    fun parse(name: String, vttText: String): Result<SubtitleTrack> = runCatching {
        val cues = parseCues(vttText)
        require(cues.isNotEmpty()) { "VTT file has no cues." }
        SubtitleTrack(name = name, cues = cues)
    }

    private fun parseCues(text: String): List<SubtitleCue> {
        val normalized = text
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        // Skip WEBVTT header and any preamble (STYLE, REGION, NOTE blocks)
        val lines = normalized.split("\n")
        var i = 0

        // Skip empty lines at start
        while (i < lines.size && lines[i].trim().isEmpty()) i++

        // Skip WEBVTT signature line (case-insensitive)
        if (i < lines.size && lines[i].trim().startsWith("WEBVTT", ignoreCase = true)) i++

        // Skip any header metadata (lines until first empty line after WEBVTT)
        while (i < lines.size && lines[i].trim().isNotEmpty()) i++
        while (i < lines.size && lines[i].trim().isEmpty()) i++

        val cues = mutableListOf<SubtitleCue>()
        while (i < lines.size) {
            // Skip empty lines
            while (i < lines.size && lines[i].trim().isEmpty()) i++
            if (i >= lines.size) break

            // Skip NOTE blocks
            if (lines[i].trim().startsWith("NOTE")) {
                while (i < lines.size && lines[i].trim().isNotEmpty()) i++
                continue
            }

            // Skip STYLE blocks
            if (lines[i].trim().startsWith("STYLE")) {
                while (i < lines.size && lines[i].trim().isNotEmpty()) i++
                continue
            }

            // Skip REGION blocks
            if (lines[i].trim().startsWith("REGION")) {
                while (i < lines.size && lines[i].trim().isNotEmpty()) i++
                continue
            }

            // Collect cue block lines until empty line or end
            val blockLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().isNotEmpty()) {
                blockLines.add(lines[i])
                i++
            }

            if (blockLines.isEmpty()) continue

            // Find timing line (contains -->)
            val timingLineIndex = blockLines.indexOfFirst { "-->" in it }
            if (timingLineIndex == -1) continue

            val timingLine = blockLines[timingLineIndex]
            val (startMs, endMs) = parseTimingLine(timingLine) ?: continue

            // Cue text: all lines after timing line
            val textLines = blockLines.drop(timingLineIndex + 1)
            val cueText = textLines.joinToString("\n").trim()
            if (cueText.isEmpty()) continue

            cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = cueText))
        }

        return cues
    }

    private fun parseTimingLine(line: String): Pair<Long, Long>? {
        val parts = line.split("-->")
        if (parts.size < 2) return null
        val start = parseTimestamp(parts[0].trim()) ?: return null
        // End timestamp may have cue settings after it (e.g. "00:00:05.000 align:start")
        val endPart = parts[1].trim().takeWhile { it != ' ' }
        val end = parseTimestamp(endPart) ?: return null
        return start to end
    }

    private fun parseTimestamp(ts: String): Long? {
        // WebVTT formats:
        // HH:MM:SS.mmm
        // MM:SS.mmm
        val clean = ts.trim()
        val segments = clean.split(':')

        return when (segments.size) {
            3 -> {
                // HH:MM:SS.mmm
                val hours = segments[0].toIntOrNull() ?: return null
                val minutes = segments[1].toIntOrNull() ?: return null
                val secondsParts = segments[2].split('.')
                val seconds = secondsParts[0].toIntOrNull() ?: return null
                val millis = secondsParts.getOrNull(1)?.let {
                    it.padEnd(3, '0').take(3).toIntOrNull()
                } ?: 0
                (hours * 3600L + minutes * 60L + seconds) * 1000L + millis
            }
            2 -> {
                // MM:SS.mmm
                val minutes = segments[0].toIntOrNull() ?: return null
                val secondsParts = segments[1].split('.')
                val seconds = secondsParts[0].toIntOrNull() ?: return null
                val millis = secondsParts.getOrNull(1)?.let {
                    it.padEnd(3, '0').take(3).toIntOrNull()
                } ?: 0
                (minutes * 60L + seconds) * 1000L + millis
            }
            else -> null
        }
    }
}
