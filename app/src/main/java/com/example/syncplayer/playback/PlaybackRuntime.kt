package com.example.syncplayer.playback

import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.model.SubtitleTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OverlaySubtitleSettings(
    val enabled: Boolean = false,
    val touchThrough: Boolean = false,
    val fontSizeSp: Int = 24,
    val backgroundAlpha: Int = 55
)

/** In-process playback metadata shared by the UI and MediaSessionService. */
object PlaybackRuntime {
    private val _script = MutableStateFlow<Script?>(null)
    val script = _script.asStateFlow()

    private val _subtitleTrack = MutableStateFlow<SubtitleTrack?>(null)
    val subtitleTrack = _subtitleTrack.asStateFlow()

    private val _strengthScale = MutableStateFlow(100f)
    val strengthScale = _strengthScale.asStateFlow()

    private val _overlaySettings = MutableStateFlow(OverlaySubtitleSettings())
    val overlaySettings = _overlaySettings.asStateFlow()

    fun setScript(value: Script?) { _script.value = value }
    fun setSubtitleTrack(value: SubtitleTrack?) { _subtitleTrack.value = value }
    fun setStrengthScale(value: Float) { _strengthScale.value = value }
    fun setOverlaySettings(value: OverlaySubtitleSettings) { _overlaySettings.value = value }
}
