package com.example.syncplayer.domain.repository

import com.example.syncplayer.domain.model.DeviceInfo
import com.example.syncplayer.domain.model.MediaFile
import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.model.SmbConfig
import java.io.InputStream
import kotlinx.coroutines.flow.Flow

interface SmbRepository {
    suspend fun connect(config: SmbConfig): Result<Unit>
    suspend fun listDirectory(path: String): Result<List<MediaFile>>
    suspend fun open(path: String, offset: Long = 0): Result<InputStream>
    suspend fun getFileSize(path: String): Result<Long>
    suspend fun exists(path: String): Boolean
}

interface ScriptRepository {
    suspend fun findScriptForVideo(videoPath: String): Result<String?>
    suspend fun loadScript(videoPath: String): Result<Script>
}

interface DeviceRepository {
    suspend fun connectToServer(url: String): Result<Unit>
    fun startScanning(): Flow<List<DeviceInfo>>
    suspend fun connectDevice(deviceIndex: Int): Result<Unit>
    suspend fun disconnectDevice(): Result<Unit>
    suspend fun sendRotate(speed: Float, clockwise: Boolean, rightSpeed: Float? = null, rightClockwise: Boolean? = null): Result<Unit>
    suspend fun stop(): Result<Unit>
}
