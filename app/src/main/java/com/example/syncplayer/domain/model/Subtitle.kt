package com.example.syncplayer.domain.model

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class SubtitleTrack(
    val name: String,
    val cues: List<SubtitleCue>
)
