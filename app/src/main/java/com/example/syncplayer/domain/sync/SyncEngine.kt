package com.example.syncplayer.domain.sync

import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.repository.DeviceRepository

class SyncEngine(
    private val script: Script,
    private val deviceRepository: DeviceRepository,
    strengthScale: Float = 100f
) {
    /** 运行时可更新，避免改缩放时重建引擎导致 currentIndex 归零 */
    var strengthScale: Float = strengthScale

    private var currentIndex = 0
    private var lastSpeed = -1f
    private var lastClockwise = true
    private var lastRightSpeed = -1f
    private var lastRightClockwise = true
    private var hasSentStop = false

    var offsetMs: Long = 0

    private fun applyScale(speed: Float): Float {
        return (speed * strengthScale / 100f).coerceIn(0f, 1f)
    }

    suspend fun onPositionUpdate(positionMs: Long) {
        val actions = script.actions
        if (actions.isEmpty()) return

        val targetMs = positionMs + offsetMs
        if (currentIndex > 0 && targetMs < actions[currentIndex - 1].atMs) {
            reset()
        }

        while (currentIndex < actions.size && actions[currentIndex].atMs <= targetMs) {
            currentIndex++
        }

        if (currentIndex == 0 || currentIndex >= actions.size && targetMs > actions.last().atMs) {
            if (!hasSentStop) {
                hasSentStop = true
                deviceRepository.stop()
            }
            return
        }

        hasSentStop = false

        val current = actions[currentIndex - 1]
        val previous = actions.getOrNull(currentIndex - 2)
        val speed = (current.position / 100f).coerceIn(0f, 1f)
        val clockwise = current.clockwise
            ?: previous?.let { current.position >= it.position }
            ?: true

        val isDualChannel = current.rightPosition != null
        val rightSpeed = current.rightPosition?.let { (it / 100f).coerceIn(0f, 1f) }
        val rightClockwise = current.rightClockwise
            ?: previous?.rightClockwise
            ?: clockwise

        val scaledSpeed = applyScale(speed)
        val scaledRightSpeed = rightSpeed?.let { applyScale(it) }

        val shouldSend = if (isDualChannel) {
            scaledSpeed != lastSpeed || clockwise != lastClockwise ||
                scaledRightSpeed != lastRightSpeed || rightClockwise != lastRightClockwise
        } else {
            scaledSpeed != lastSpeed || clockwise != lastClockwise
        }

        if (shouldSend) {
            android.util.Log.d("SyncEngine", "Sending rotate: speed=$scaledSpeed (raw=$speed, scale=$strengthScale%), clockwise=$clockwise, rightSpeed=$scaledRightSpeed, rightClockwise=$rightClockwise, positionMs=$positionMs, actionAtMs=${current.atMs}")
            deviceRepository.sendRotate(scaledSpeed, clockwise, scaledRightSpeed, rightClockwise)
                .onSuccess {
                    lastSpeed = scaledSpeed
                    lastClockwise = clockwise
                    if (isDualChannel) {
                        lastRightSpeed = scaledRightSpeed ?: lastRightSpeed
                        lastRightClockwise = rightClockwise
                    }
                }
                .onFailure {
                    android.util.Log.e("SyncEngine", "sendRotate failed: ${it.message}, will retry on next update")
                }
        }
    }

    fun reset() {
        currentIndex = 0
        lastSpeed = -1f
        lastClockwise = true
        lastRightSpeed = -1f
        lastRightClockwise = true
        hasSentStop = false
    }
}
