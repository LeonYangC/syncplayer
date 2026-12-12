package com.example.syncplayer.domain.sync

import com.example.syncplayer.domain.model.DeviceInfo
import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.model.ScriptAction
import com.example.syncplayer.domain.model.ScriptFormat
import com.example.syncplayer.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {

    private class FakeDeviceRepository : DeviceRepository {
        val rotateCalls = mutableListOf<RotateCall>()
        val stopCalls = mutableListOf<Int>()

        data class RotateCall(
            val speed: Float,
            val clockwise: Boolean,
            val rightSpeed: Float?,
            val rightClockwise: Boolean?
        )

        override suspend fun connectToServer(url: String): Result<Unit> = Result.success(Unit)
        override fun startScanning(): Flow<List<DeviceInfo>> = emptyFlow()
        override suspend fun connectDevice(deviceIndex: Int): Result<Unit> = Result.success(Unit)
        override suspend fun disconnectDevice(): Result<Unit> = Result.success(Unit)
        override suspend fun sendRotate(
            speed: Float,
            clockwise: Boolean,
            rightSpeed: Float?,
            rightClockwise: Boolean?
        ): Result<Unit> {
            rotateCalls.add(RotateCall(speed, clockwise, rightSpeed, rightClockwise))
            return Result.success(Unit)
        }
        override suspend fun stop(): Result<Unit> {
            stopCalls.add(stopCalls.size)
            return Result.success(Unit)
        }
    }

    private fun makeScript(actions: List<ScriptAction>): Script =
        Script(videoName = "test", actions = actions, format = ScriptFormat.CSV)

    @Test
    fun `50% scale halves speed`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(atMs = 0, position = 100, clockwise = true)
        ))
        val engine = SyncEngine(script, repo, strengthScale = 50f)

        engine.onPositionUpdate(0)

        assertEquals(1, repo.rotateCalls.size)
        assertEquals(0.5f, repo.rotateCalls[0].speed, 0.001f)
        assertEquals(true, repo.rotateCalls[0].clockwise)
    }

    @Test
    fun `200% scale doubles but clamps to 1_0`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(atMs = 0, position = 80, clockwise = true)
        ))
        val engine = SyncEngine(script, repo, strengthScale = 200f)

        engine.onPositionUpdate(0)

        assertEquals(1, repo.rotateCalls.size)
        // raw = 80/100 = 0.8, scaled = 0.8 * 2 = 1.6, clamped to 1.0
        assertEquals(1.0f, repo.rotateCalls[0].speed, 0.001f)
    }

    @Test
    fun `dual channel scales left and right independently`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(
                atMs = 0,
                position = 60,
                clockwise = true,
                rightPosition = 40,
                rightClockwise = false
            )
        ))
        val engine = SyncEngine(script, repo, strengthScale = 150f)

        engine.onPositionUpdate(0)

        assertEquals(1, repo.rotateCalls.size)
        // left: 60/100 = 0.6, scaled = 0.6 * 1.5 = 0.9
        assertEquals(0.9f, repo.rotateCalls[0].speed, 0.001f)
        assertEquals(true, repo.rotateCalls[0].clockwise)
        // right: 40/100 = 0.4, scaled = 0.4 * 1.5 = 0.6
        assertEquals(0.6f, repo.rotateCalls[0].rightSpeed!!, 0.001f)
        assertEquals(false, repo.rotateCalls[0].rightClockwise)
    }

    @Test
    fun `scale change causes re-send on next update`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(atMs = 0, position = 50, clockwise = true)
        ))

        // First engine at 100% scale
        val engine100 = SyncEngine(script, repo, strengthScale = 100f)
        engine100.onPositionUpdate(0)
        assertEquals(1, repo.rotateCalls.size)
        assertEquals(0.5f, repo.rotateCalls[0].speed, 0.001f)

        // New engine at 200% scale — same script position but different scale
        val engine200 = SyncEngine(script, repo, strengthScale = 200f)
        engine200.onPositionUpdate(0)
        assertEquals(2, repo.rotateCalls.size)
        // raw = 50/100 = 0.5, scaled = 0.5 * 2 = 1.0, clamped
        assertEquals(1.0f, repo.rotateCalls[1].speed, 0.001f)
    }

    @Test
    fun `0% scale sends zero speed`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(atMs = 0, position = 100, clockwise = true)
        ))
        val engine = SyncEngine(script, repo, strengthScale = 0f)

        engine.onPositionUpdate(0)

        assertEquals(1, repo.rotateCalls.size)
        assertEquals(0.0f, repo.rotateCalls[0].speed, 0.001f)
    }

    @Test
    fun `no re-send when scaled value unchanged`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(atMs = 0, position = 50, clockwise = true),
            ScriptAction(atMs = 100, position = 50, clockwise = true)
        ))
        val engine = SyncEngine(script, repo, strengthScale = 100f)

        engine.onPositionUpdate(0)
        assertEquals(1, repo.rotateCalls.size)

        // Same position, same scale — should not re-send
        engine.onPositionUpdate(50)
        assertEquals(1, repo.rotateCalls.size)
    }

    @Test
    fun `stop is sent when playback ends`() = runBlocking {
        val repo = FakeDeviceRepository()
        val script = makeScript(listOf(
            ScriptAction(atMs = 0, position = 50, clockwise = true)
        ))
        val engine = SyncEngine(script, repo, strengthScale = 100f)

        engine.onPositionUpdate(0)
        assertEquals(1, repo.rotateCalls.size)

        // Past last action
        engine.onPositionUpdate(200)
        assertEquals(1, repo.stopCalls.size)
    }
}
