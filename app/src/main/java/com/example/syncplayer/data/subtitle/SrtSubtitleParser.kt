package com.example.syncplayer.data.subtitle

import com.example.syncplayer.domain.model.SubtitleCue
import com.example.syncplayer.domain.model.SubtitleTrack

class SrtSubtitleParser {
    fun parse(name: String, srtText: String): Result<SubtitleTrack> = runCatching {
        val cues = parseCues(srtText)
        require(cues.isNotEmpty()) { "SRT file has no cues." }
        SubtitleTrack(name = name, cues = cues)
    }

    private fun parseCues(text: String): List<SubtitleCue> {
        val blocks = text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return blocks.mapNotNull { block ->
            val lines = block.split("\n")
            if (lines.size < 2) return@mapNotNull null

            // Find the timing line (contains -->)
            val timingLineIndex = lines.indexOfFirst { "-->" in it }
            if (timingLineIndex == -1) return@mapNotNull null

            val timingLine = lines[timingLineIndex]
            val (startMs, endMs) = parseTimingLine(timingLine) ?: return@mapNotNull null
            val textLines = lines.drop(timingLineIndex + 1)
            val cueText = textLines.joinToString("\n").trim()
            if (cueText.isEmpty()) return@mapNotNull null

            SubtitleCue(startMs = startMs, endMs = endMs, text = cueText)
        }
    }

    private fun parseTimingLine(line: String): Pair<Long, Long>? {
        val parts = line.split("-->")
        if (parts.size != 2) return null
        val start = parseTimestamp(parts[0].trim()) ?: return null
        val end = parseTimestamp(parts[1].trim().takeWhile { it != ' ' }) ?: return null
        return start to end
    }

    private fun parseTimestamp(ts: String): Long? {
        // Format: 00:00:00,000 or 00:00:00.000
        val clean = ts.replace(',', '.')
        val segments = clean.split(':')
        if (segments.size != 3) return null
        val hours = segments[0].toIntOrNull() ?: return null
        val minutes = segments[1].toIntOrNull() ?: return null
        val secondsParts = segments[2].split('.')
        val seconds = secondsParts[0].toIntOrNull() ?: return null
        val millis = secondsParts.getOrNull(1)?.let {
            it.padEnd(3, '0').take(3).toIntOrNull()
        } ?: 0
        return (hours * 3600L + minutes * 60L + seconds) * 1000L + millis
    }
}
