package com.example.syncplayer.playback

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.syncplayer.SyncPlayerApplication
import com.example.syncplayer.domain.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession
    private lateinit var overlayWindow: OverlaySubtitleWindow
    private var syncEngine: SyncEngine? = null
    private var lastScript: Any? = null
    private var wasPlaying = false
    private var tickerJob: Job? = null

    private val deviceRepository
        get() = (application as SyncPlayerApplication).deviceRepository

    override fun onCreate() {
        super.onCreate()
        PlaybackRuntime.setOverlaySettings(loadOverlaySubtitleSettings(this))
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        mediaSession = MediaSession.Builder(this, player).build()
        overlayWindow = OverlaySubtitleWindow(this)

        scope.launch {
            PlaybackRuntime.overlaySettings.collectLatest { overlayWindow.applySettings(it) }
        }
        tickerJob = scope.launch {
            while (true) {
                updateRuntimeOutputs()
                delay(50)
            }
        }
    }

    private suspend fun updateRuntimeOutputs() {
        val script = PlaybackRuntime.script.value
        if (script !== lastScript) {
            lastScript = script
            syncEngine = script?.let {
                SyncEngine(it, deviceRepository, PlaybackRuntime.strengthScale.value)
            }
        }
        syncEngine?.strengthScale = PlaybackRuntime.strengthScale.value
        if (player.isPlaying) {
            syncEngine?.onPositionUpdate(player.currentPosition.coerceAtLeast(0L))
            wasPlaying = true
        } else if (wasPlaying) {
            deviceRepository.stop()
            wasPlaying = false
        }

        val overlaySettings = PlaybackRuntime.overlaySettings.value
        if (overlaySettings.enabled) {
            val cueText = PlaybackRuntime.subtitleTrack.value?.let {
                subtitleTextAt(it.cues, player.currentPosition.coerceAtLeast(0L))
            }
            overlayWindow.render(cueText)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        // Closing SyncPlayer from the recent-apps screen is an explicit stop action.
        // Do all visible/output cleanup immediately, then stop the device and service.
        player.pause()
        player.stop()
        player.clearMediaItems()
        overlayWindow.hide()
        PlaybackRuntime.setScript(null)
        PlaybackRuntime.setSubtitleTrack(null)
        syncEngine = null
        lastScript = null
        wasPlaying = false
        scope.launch {
            try {
                deviceRepository.stop()
            } finally {
                stopSelf()
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        overlayWindow.hide()
        mediaSession.release()
        player.release()
        scope.cancel()
        super.onDestroy()
    }
}
