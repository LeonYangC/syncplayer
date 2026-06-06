package com.example.syncplayer.domain.sync

import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.repository.DeviceRepository

class SyncEngine(
    private val script: Script,
    private val deviceRepository: DeviceRepository
) {
    private var currentIndex = 0
    private var lastSpeed = -1f
    private var lastClockwise = true

    var offsetMs: Long = 0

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
            deviceRepository.stop()
            return
        }

        val current = actions[currentIndex - 1]
        val previous = actions.getOrNull(currentIndex - 2)
        val speed = (current.position / 100f).coerceIn(0f, 1f)
        val clockwise = current.clockwise
            ?: previous?.let { current.position >= it.position }
            ?: true

        if (speed != lastSpeed || clockwise != lastClockwise) {
            android.util.Log.d("SyncEngine", "Sending rotate: speed=$speed, clockwise=$clockwise, positionMs=$positionMs, actionAtMs=${current.atMs}")
            deviceRepository.sendRotate(speed, clockwise)
            lastSpeed = speed
            lastClockwise = clockwise
        }
    }

    fun reset() {
        currentIndex = 0
        lastSpeed = -1f
        lastClockwise = true
    }
}
