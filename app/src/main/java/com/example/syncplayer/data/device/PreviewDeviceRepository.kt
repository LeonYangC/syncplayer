package com.example.syncplayer.data.device

import com.example.syncplayer.domain.model.DeviceInfo
import com.example.syncplayer.domain.model.DeviceState
import com.example.syncplayer.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

class PreviewDeviceRepository : DeviceRepository {
    private val _state = MutableStateFlow(
        DeviceState(
            name = "CSV preview",
            isConnected = true,
            batteryLevel = null,
            currentSpeed = 0f,
            clockwise = true
        )
    )

    val state: StateFlow<DeviceState> = _state

    override suspend fun connectToServer(url: String): Result<Unit> = Result.success(Unit)

    override fun startScanning(): Flow<List<DeviceInfo>> = flowOf(
        listOf(DeviceInfo(index = 0, name = "preview", displayName = "CSV preview"))
    )

    override suspend fun connectDevice(deviceIndex: Int): Result<Unit> = Result.success(Unit)

    override suspend fun disconnectDevice(): Result<Unit> {
        stop()
        return Result.success(Unit)
    }

    override suspend fun sendRotate(speed: Float, clockwise: Boolean, rightSpeed: Float?, rightClockwise: Boolean?): Result<Unit> {
        _state.value = _state.value.copy(
            currentSpeed = speed.coerceIn(0f, 1f),
            clockwise = clockwise,
            isConnected = true
        )
        return Result.success(Unit)
    }

    override suspend fun stop(): Result<Unit> {
        _state.value = _state.value.copy(currentSpeed = 0f)
        return Result.success(Unit)
    }
}
