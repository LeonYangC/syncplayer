package com.example.syncplayer.data.device

import android.util.Log
import com.example.syncplayer.data.device.buttplug.ButtplugJson
import com.example.syncplayer.data.device.buttplug.ButtplugMessage
import com.example.syncplayer.data.device.buttplug.DeviceAdded
import com.example.syncplayer.data.device.buttplug.DeviceList
import com.example.syncplayer.data.device.buttplug.DeviceRemoved
import com.example.syncplayer.data.device.buttplug.ErrorMsg
import com.example.syncplayer.data.device.buttplug.Ping
import com.example.syncplayer.data.device.buttplug.RequestDeviceList
import com.example.syncplayer.data.device.buttplug.RequestServerInfo
import com.example.syncplayer.data.device.buttplug.RotateCmd
import com.example.syncplayer.data.device.buttplug.Rotation
import com.example.syncplayer.data.device.buttplug.ScanningFinished
import com.example.syncplayer.data.device.buttplug.ServerInfo
import com.example.syncplayer.data.device.buttplug.StartScanning
import com.example.syncplayer.data.device.buttplug.StopDeviceCmd
import com.example.syncplayer.data.device.buttplug.StopScanning
import com.example.syncplayer.domain.model.DeviceInfo
import com.example.syncplayer.domain.repository.DeviceRepository
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake

class IntifaceDeviceRepository : DeviceRepository {

    companion object {
        private const val TAG = "IntifaceRepo"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val msgId = AtomicInteger(1)
    private var client: ButtplugWebSocketClient? = null
    private var connectedUrl: String? = null
    private var selectedDeviceIndex: Int? = null
    private var pingJob: Job? = null
    private var scanTimeoutJob: Job? = null

    private val _devices = MutableStateFlow<List<DeviceInfo>>(emptyList())
    private val _isScanning = MutableStateFlow(false)
    private val _connectionState = MutableStateFlow(ConnectionState.Disconnected)
    private val _lastError = MutableStateFlow<String?>(null)
    private var maxPingTimeMs: Int = 1000

    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    enum class ConnectionState {
        Disconnected,
        Connecting,
        Connected,
        Error
    }

    override suspend fun connectToServer(url: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            Log.d(TAG, "Connecting to $url")
            _lastError.value = null
            disconnectInternal()
            _connectionState.value = ConnectionState.Connecting

            val uri = URI(url)
            val newClient = ButtplugWebSocketClient(uri)
            client = newClient
            connectedUrl = url

            // Blocking connect with 5-second timeout on IO thread
            val connected = newClient.connectBlocking(5, TimeUnit.SECONDS)
            if (!connected) {
                throw IllegalStateException("WebSocket connection failed or timed out")
            }
            Log.d(TAG, "WebSocket connected, sending handshake")

            // Handshake: RequestServerInfo -> ServerInfo
            val handshakeId = msgId.getAndIncrement()
            val serverInfo = newClient.sendAndAwait(
                msg = RequestServerInfo(id = handshakeId, clientName = "SyncPlayer", messageVersion = 2),
                timeoutMs = 5000
            ) { it is ServerInfo }

            if (serverInfo == null) {
                throw IllegalStateException("Handshake timeout: no ServerInfo received")
            }
            val serverInfoTyped = serverInfo as ServerInfo
            maxPingTimeMs = serverInfoTyped.maxPingTime
            Log.d(TAG, "Handshake OK: ${serverInfoTyped.serverName}, MaxPingTime=${maxPingTimeMs}ms")

            _connectionState.value = ConnectionState.Connected

            // Request device list after successful handshake
            newClient.sendMsg(RequestDeviceList(id = msgId.getAndIncrement()))

            // Start ping loop
            if (maxPingTimeMs > 0) {
                val pingInterval = (maxPingTimeMs / 3).coerceAtLeast(200).toLong()
                Log.d(TAG, "Starting ping loop every ${pingInterval}ms (MaxPingTime=$maxPingTimeMs)")
                pingJob?.cancel()
                pingJob = scope.launch {
                    var pingCount = 0
                    while (isActive && newClient.isOpen) {
                        delay(pingInterval)
                        if (newClient.isOpen) {
                            val pingId = msgId.getAndIncrement()
                            newClient.sendMsg(Ping(id = pingId))
                            pingCount++
                            if (pingCount % 10 == 0) {
                                Log.d(TAG, "Sent $pingCount pings")
                            }
                        }
                    }
                    Log.d(TAG, "Ping loop ended (isActive=$isActive, isOpen=${newClient.isOpen})")
                }
            } else {
                Log.d(TAG, "MaxPingTime is 0, no ping loop needed")
            }

            Unit
        }.onFailure { ex ->
            Log.e(TAG, "Connection failed", ex)
            _lastError.value = ex.message ?: ex.javaClass.simpleName
            _connectionState.value = ConnectionState.Error
            disconnectInternal()
        }
    }

    override fun startScanning(): Flow<List<DeviceInfo>> {
        val currentClient = client
        if (currentClient == null || !currentClient.isOpen) {
            Log.w(TAG, "Cannot scan: not connected")
            return _devices.asStateFlow()
        }

        scanTimeoutJob?.cancel()
        _isScanning.value = true
        currentClient.sendMsg(StartScanning(id = msgId.getAndIncrement()))
        Log.d(TAG, "Scanning started")

        scanTimeoutJob = scope.launch {
            delay(30_000)
            if (_isScanning.value) {
                client?.sendMsg(StopScanning(id = msgId.getAndIncrement()))
                _isScanning.value = false
                Log.d(TAG, "Scanning auto-stopped")
            }
        }
        return _devices.asStateFlow()
    }

    override suspend fun connectDevice(deviceIndex: Int): Result<Unit> = runCatching {
        selectedDeviceIndex = deviceIndex
        Log.d(TAG, "Selected device $deviceIndex")
        Unit
    }

    override suspend fun disconnectDevice(): Result<Unit> = runCatching {
        selectedDeviceIndex = null
        Log.d(TAG, "Device deselected")
        Unit
    }

    override suspend fun sendRotate(speed: Float, clockwise: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val currentClient = client ?: throw IllegalStateException("Not connected")
            val deviceIndex = selectedDeviceIndex ?: throw IllegalStateException("No device selected")

            val s = speed.coerceIn(0f, 1f).toDouble()
            Log.d(TAG, "sendRotate: device=$deviceIndex speed=$s clockwise=$clockwise")
            currentClient.sendMsg(
                RotateCmd(
                    id = msgId.getAndIncrement(),
                    deviceIndex = deviceIndex,
                    rotations = listOf(
                        Rotation(index = 0, speed = s, clockwise = clockwise),
                        Rotation(index = 1, speed = s, clockwise = clockwise)
                    )
                )
            )
        }.onFailure {
            Log.e(TAG, "sendRotate failed: ${it.message}")
        }
    }

    override suspend fun stop(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val currentClient = client ?: return@runCatching Unit
            val deviceIndex = selectedDeviceIndex ?: return@runCatching Unit

            currentClient.sendMsg(
                StopDeviceCmd(
                    id = msgId.getAndIncrement(),
                    deviceIndex = deviceIndex
                )
            )
        }
    }

    fun disconnect() {
        Log.d(TAG, "Disconnect requested")
        disconnectInternal()
    }

    fun cleanup() {
        Log.d(TAG, "Cleanup")
        disconnectInternal()
        scope.cancel()
    }

    private fun disconnectInternal() {
        pingJob?.cancel()
        pingJob = null
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        client?.close()
        client = null
        connectedUrl = null
        selectedDeviceIndex = null
        _devices.value = emptyList()
        _isScanning.value = false
        _connectionState.value = ConnectionState.Disconnected
    }

    private fun onMessageReceived(jsonStr: String) {
        Log.v(TAG, "Received: $jsonStr")
        try {
            val msgs = ButtplugJson.deserializeBatch(jsonStr)
            for (msg in msgs) {
                when (msg) {
                    is DeviceAdded -> {
                        val current = _devices.value.toMutableList()
                        current.removeAll { it.index == msg.deviceIndex }
                        current.add(
                            DeviceInfo(
                                index = msg.deviceIndex,
                                name = msg.deviceName,
                                displayName = "${msg.deviceName} (#${msg.deviceIndex})"
                            )
                        )
                        _devices.value = current.sortedBy { it.index }
                        Log.d(TAG, "Device added: ${msg.deviceName}")
                    }
                    is DeviceRemoved -> {
                        _devices.value = _devices.value.filter { it.index != msg.deviceIndex }
                        if (selectedDeviceIndex == msg.deviceIndex) {
                            selectedDeviceIndex = null
                        }
                        Log.d(TAG, "Device removed: #${msg.deviceIndex}")
                    }
                    is DeviceList -> {
                        _devices.value = msg.devices.map {
                            DeviceInfo(
                                index = it.deviceIndex,
                                name = it.deviceName,
                                displayName = "${it.deviceName} (#${it.deviceIndex})"
                            )
                        }.sortedBy { it.index }
                        Log.d(TAG, "Device list updated: ${msg.devices.size} devices")
                    }
                    is ScanningFinished -> {
                        _isScanning.value = false
                        Log.d(TAG, "Scanning finished")
                    }
                    is ErrorMsg -> {
                        _connectionState.value = ConnectionState.Error
                        _lastError.value = msg.errorMessage
                        Log.e(TAG, "Buttplug error: ${msg.errorMessage}")
                    }
                    else -> { /* ignore */ }
                }
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Failed to parse message: $jsonStr", ex)
        }
    }

    private inner class ButtplugWebSocketClient(uri: URI) : WebSocketClient(uri) {
        private val pending = ConcurrentHashMap<Int, (ButtplugMessage) -> Boolean>()

        init {
            // Disable WebSocket library's automatic ping/pong detection.
            // We send Buttplug protocol Ping messages manually instead.
            connectionLostTimeout = 0
        }

        override fun onOpen(handshake: ServerHandshake?) {
            Log.d(TAG, "WebSocket onOpen")
            // Handshake will be initiated by connectToServer after this callback
        }

        override fun onMessage(message: String?) {
            message ?: return
            Log.d(TAG, "WebSocket onMessage: $message")
            onMessageReceived(message)

            // Check pending awaits
            try {
                val msgs = ButtplugJson.deserializeBatch(message)
                for (msg in msgs) {
                    val predicate = pending.remove(msg.id)
                    if (predicate != null) {
                        predicate(msg)
                    }
                }
            } catch (ex: Exception) {
                Log.e(TAG, "Failed to parse message for pending: $message", ex)
            }
        }

        override fun onClose(code: Int, reason: String?, remote: Boolean) {
            Log.d(TAG, "WebSocket onClose: code=$code reason=$reason remote=$remote")
            _connectionState.value = ConnectionState.Disconnected
            _devices.value = emptyList()
            _isScanning.value = false
        }

        override fun onError(ex: Exception?) {
            Log.e(TAG, "WebSocket onError", ex)
            _lastError.value = ex?.message ?: "WebSocket error"
            _connectionState.value = ConnectionState.Error
        }

        fun sendMsg(msg: ButtplugMessage) {
            val json = ButtplugJson.serialize(msg)
            Log.d(TAG, "Sending: $json")
            send(json)
        }

        suspend fun sendAndAwait(
            msg: ButtplugMessage,
            timeoutMs: Long,
            predicate: (ButtplugMessage) -> Boolean
        ): ButtplugMessage? = withTimeoutOrNull(timeoutMs) {
            val id = msg.id
            val resultRef = java.util.concurrent.atomic.AtomicReference<ButtplugMessage?>(null)
            pending[id] = {
                if (predicate(it)) {
                    resultRef.set(it)
                    true
                } else false
            }
            sendMsg(msg)
            while (resultRef.get() == null) {
                delay(50)
            }
            resultRef.get()
        }
    }
}
