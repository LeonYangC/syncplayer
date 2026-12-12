package com.example.syncplayer.playback

import com.example.syncplayer.domain.model.SubtitleCue

fun subtitleTextAt(cues: List<SubtitleCue>, positionMs: Long): String? {
    var low = 0
    var high = cues.lastIndex
    var candidate = -1
    while (low <= high) {
        val mid = (low + high).ushr(1)
        if (cues[mid].startMs <= positionMs) {
            candidate = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    if (candidate < 0) return null
    return cues.asSequence()
        .take(candidate + 1)
        .filter { positionMs < it.endMs }
        .joinToString("\n") { it.text }
        .ifBlank { null }
}
