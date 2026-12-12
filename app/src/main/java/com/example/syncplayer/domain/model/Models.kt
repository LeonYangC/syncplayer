package com.example.syncplayer.domain.model

data class MediaFile(
    val name: String,
    val path: String,
    val size: Long,
    val isDirectory: Boolean,
    val lastModified: Long
)

data class ScriptAction(
    val atMs: Long,
    val position: Int,
    val clockwise: Boolean? = null,
    val rightPosition: Int? = null,
    val rightClockwise: Boolean? = null
)

data class Script(
    val videoName: String,
    val actions: List<ScriptAction>,
    val format: ScriptFormat
)

enum class ScriptFormat {
    FUNSCRIPT,
    CSV,
    VORZE_CSV
}

data class DeviceInfo(
    val index: Int,
    val name: String,
    val displayName: String,
    val rotateFeatureCount: Int = 0
)

data class DeviceState(
    val name: String?,
    val isConnected: Boolean,
    val batteryLevel: Int?,
    val currentSpeed: Float,
    val clockwise: Boolean
)

data class PlayerState(
    val isPlaying: Boolean,
    val currentPositionMs: Long,
    val durationMs: Long,
    val bufferedPositionMs: Long
)

data class SmbConfig(
    val host: String,
    val share: String,
    val username: String,
    val password: String,
    val domain: String = ""
)
