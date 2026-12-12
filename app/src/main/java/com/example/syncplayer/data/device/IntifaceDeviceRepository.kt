package com.example.syncplayer.data.device

import android.util.Log
import com.example.syncplayer.data.device.buttplug.ButtplugJson
import com.example.syncplayer.data.device.buttplug.ButtplugMessage
import com.example.syncplayer.data.device.buttplug.DeviceAdded
import com.example.syncplayer.data.device.buttplug.DeviceList
import com.example.syncplayer.data.device.buttplug.DeviceRemoved
import com.example.syncplayer.data.device.buttplug.ErrorMsg
import com.example.syncplayer.data.device.buttplug.Ok
import com.example.syncplayer.data.device.buttplug.Ping
import com.example.syncplayer.data.device.buttplug.RequestDeviceList
import com.example.syncplayer.data.device.buttplug.RequestServerInfo
import com.example.syncplayer.data.device.buttplug.RotateCmd
import com.example.syncplayer.data.device.buttplug.Rotation
import com.example.syncplayer.data.device.buttplug.Scalar
import com.example.syncplayer.data.device.buttplug.ScalarCmd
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

    private data class DeviceCommandCapabilities(
        val name: String,
        val rotateFeatureCount: Int,
        val scalarRotateFeatureCount: Int
    ) {
        val controllableRotateFeatureCount: Int
            get() = maxOf(rotateFeatureCount, scalarRotateFeatureCount)

        val usesScalarFallback: Boolean
            get() = rotateFeatureCount == 0 && scalarRotateFeatureCount > 0

        val isUfoTwLike: Boolean
            get() {
                val normalized = name.uppercase()
                return "UFO" in normalized || "U.F.O" in normalized
            }
    }

    private data class RotateOutput(
        val index: Int,
        val speed: Double,
        val clockwise: Boolean
    )

    // Device capability cache: deviceIndex -> rotate/scalar command capabilities
    private val deviceCapabilities = ConcurrentHashMap<Int, DeviceCommandCapabilities>()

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
                    var missedPings = 0
                    while (isActive && newClient.isOpen) {
                        delay(pingInterval)
                        if (newClient.isOpen) {
                            val pingId = msgId.getAndIncrement()
                            val response = newClient.sendAndAwait(
                                msg = Ping(id = pingId),
                                timeoutMs = (pingInterval / 2).coerceAtLeast(500)
                            ) { it is Ok }
                            if (response == null) {
                                missedPings++
                                Log.w(TAG, "Ping $pingId timeout (missed $missedPings)")
                                if (missedPings >= 2) {
                                    Log.e(TAG, "Connection dead after $missedPings missed pings, disconnecting")
                                    disconnectInternal()
                                    break
                                }
                            } else {
                                missedPings = 0
                                pingCount++
                                if (pingCount % 10 == 0) {
                                    Log.d(TAG, "Sent $pingCount pings")
                                }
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
        lastStopDeviceIndex = null
        Log.d(TAG, "Selected device $deviceIndex")
        Unit
    }

    override suspend fun disconnectDevice(): Result<Unit> = runCatching {
        // Best-effort stop before deselecting
        try {
            stop()
        } catch (e: Exception) {
            Log.w(TAG, "Stop before deselect failed: ${e.message}")
        }
        selectedDeviceIndex = null
        lastStopDeviceIndex = null
        Log.d(TAG, "Device deselected")
        Unit
    }

    override suspend fun sendRotate(speed: Float, clockwise: Boolean, rightSpeed: Float?, rightClockwise: Boolean?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val currentClient = client ?: throw IllegalStateException("Not connected")
            val deviceIndex = selectedDeviceIndex ?: throw IllegalStateException("No device selected")
            val capabilities = deviceCapabilities[deviceIndex]
                ?: DeviceCommandCapabilities(name = "Device #$deviceIndex", rotateFeatureCount = 0, scalarRotateFeatureCount = 0)
            val featureCount = capabilities.controllableRotateFeatureCount

            if (featureCount == 0) {
                throw IllegalStateException("Selected device does not support RotateCmd or ScalarCmd")
            }

            val leftS = speed.coerceIn(0f, 1f).toDouble()
            val rightS = rightSpeed?.coerceIn(0f, 1f)?.toDouble()
            val hasDualChannel = rightS != null && rightClockwise != null && featureCount >= 2

            Log.d(TAG, "sendRotate: device=$deviceIndex leftSpeed=$leftS leftCW=$clockwise rightSpeed=$rightS rightCW=$rightClockwise rotateFeatures=${capabilities.rotateFeatureCount} scalarFeatures=${capabilities.scalarRotateFeatureCount} dual=$hasDualChannel")

            val outputs = if (hasDualChannel) {
                listOf(
                    RotateOutput(index = 0, speed = leftS, clockwise = clockwise),
                    RotateOutput(index = 1, speed = rightS, clockwise = rightClockwise!!)
                )
            } else {
                (0 until featureCount).map { idx ->
                    RotateOutput(index = idx, speed = leftS, clockwise = clockwise)
                }
            }

            if (hasDualChannel && capabilities.isUfoTwLike) {
                for (output in outputs) {
                    sendRotateOutputs(currentClient, deviceIndex, capabilities, listOf(output))
                    delay(30)
                }
            } else {
                sendRotateOutputs(currentClient, deviceIndex, capabilities, outputs)
            }
            Unit
        }.onFailure {
            Log.e(TAG, "sendRotate failed: ${it.message}")
        }
    }

    private suspend fun sendRotateOutputs(
        currentClient: ButtplugWebSocketClient,
        deviceIndex: Int,
        capabilities: DeviceCommandCapabilities,
        outputs: List<RotateOutput>
    ) {
        val msgId = msgId.getAndIncrement()
        val commandName: String
        val command: ButtplugMessage

        if (capabilities.usesScalarFallback) {
            commandName = "ScalarCmd"
            command = ScalarCmd(
                id = msgId,
                deviceIndex = deviceIndex,
                scalars = outputs
                    .filter { it.index < capabilities.scalarRotateFeatureCount }
                    .map {
                        Scalar(
                            index = it.index,
                            scalar = it.speed,
                            actuatorType = "Rotate"
                        )
                    }
            )
        } else {
            commandName = "RotateCmd"
            command = RotateCmd(
                id = msgId,
                deviceIndex = deviceIndex,
                rotations = outputs
                    .filter { it.index < capabilities.rotateFeatureCount }
                    .map {
                        Rotation(
                            index = it.index,
                            speed = it.speed,
                            clockwise = it.clockwise
                        )
                    }
            )
        }

        val response = currentClient.sendAndAwait(
            msg = command,
            timeoutMs = 1000
        ) { it is Ok || it is ErrorMsg }

        when (response) {
            is ErrorMsg -> {
                Log.e(TAG, "$commandName rejected: ${response.errorMessage}")
                throw IllegalStateException("$commandName failed: ${response.errorMessage}")
            }
            is Ok -> {
                Log.d(TAG, "$commandName acknowledged")
                lastStopDeviceIndex = null
            }
            else -> {
                Log.w(TAG, "$commandName response timeout or unexpected")
                throw IllegalStateException("$commandName no response")
            }
        }
    }

    private var lastStopDeviceIndex: Int? = null

    override suspend fun stop(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val currentClient = client ?: return@runCatching Unit
            val deviceIndex = selectedDeviceIndex ?: return@runCatching Unit

            // Deduplicate: skip if we already sent stop for this device and it's still the same
            if (lastStopDeviceIndex == deviceIndex) {
                return@runCatching Unit
            }

            val msgId = msgId.getAndIncrement()
            val response = currentClient.sendAndAwait(
                msg = StopDeviceCmd(
                    id = msgId,
                    deviceIndex = deviceIndex
                ),
                timeoutMs = 1000
            ) { it is Ok || it is ErrorMsg }

            when (response) {
                is ErrorMsg -> {
                    Log.e(TAG, "StopDeviceCmd rejected: ${response.errorMessage}")
                    // Still treat as success — we did our best to stop
                }
                is Ok -> {
                    Log.d(TAG, "StopDeviceCmd acknowledged")
                }
                else -> {
                    Log.w(TAG, "StopDeviceCmd response timeout")
                }
            }
            lastStopDeviceIndex = deviceIndex
            Unit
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
        // Best-effort stop before closing connection
        val deviceIndex = selectedDeviceIndex
        if (deviceIndex != null && client?.isOpen == true) {
            try {
                val msgId = msgId.getAndIncrement()
                client?.sendMsg(
                    StopDeviceCmd(
                        id = msgId,
                        deviceIndex = deviceIndex
                    )
                )
                Log.d(TAG, "Sent StopDeviceCmd before disconnect for device $deviceIndex")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to send stop before disconnect: ${e.message}")
            }
        }
        pingJob?.cancel()
        pingJob = null
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        client?.close()
        client = null
        connectedUrl = null
        selectedDeviceIndex = null
        lastStopDeviceIndex = null
        deviceCapabilities.clear()
        _devices.value = emptyList()
        _isScanning.value = false
        _connectionState.value = ConnectionState.Disconnected
    }

    private fun onMessageReceivedSingle(msg: ButtplugMessage) {
        when (msg) {
            is DeviceAdded -> {
                val capabilities = msg.toCommandCapabilities()
                deviceCapabilities[msg.deviceIndex] = capabilities
                val current = _devices.value.toMutableList()
                current.removeAll { it.index == msg.deviceIndex }
                current.add(
                    DeviceInfo(
                        index = msg.deviceIndex,
                        name = msg.deviceName,
                        displayName = "${msg.deviceName} (#${msg.deviceIndex})",
                        rotateFeatureCount = capabilities.controllableRotateFeatureCount
                    )
                )
                _devices.value = current.sortedBy { it.index }
                Log.d(TAG, "Device added: ${msg.deviceName}, rotateFeatures=${capabilities.rotateFeatureCount}, scalarRotateFeatures=${capabilities.scalarRotateFeatureCount}")
            }
            is DeviceRemoved -> {
                _devices.value = _devices.value.filter { it.index != msg.deviceIndex }
                deviceCapabilities.remove(msg.deviceIndex)
                if (selectedDeviceIndex == msg.deviceIndex) {
                    selectedDeviceIndex = null
                }
                Log.d(TAG, "Device removed: #${msg.deviceIndex}")
            }
            is DeviceList -> {
                _devices.value = msg.devices.map {
                    val capabilities = it.toCommandCapabilities()
                    deviceCapabilities[it.deviceIndex] = capabilities
                    DeviceInfo(
                        index = it.deviceIndex,
                        name = it.deviceName,
                        displayName = "${it.deviceName} (#${it.deviceIndex})",
                        rotateFeatureCount = capabilities.controllableRotateFeatureCount
                    )
                }.sortedBy { it.index }
                Log.d(TAG, "Device list updated: ${msg.devices.size} devices")
            }
            is ScanningFinished -> {
                _isScanning.value = false
                Log.d(TAG, "Scanning finished")
            }
            is ErrorMsg -> {
                // Only treat as connection-level error if this is NOT a response to a pending command.
                // Command-level errors (e.g. RotateCmd rejected) are handled by the pending callback.
                val clientRef = client
                if (clientRef == null || !clientRef.isPending(msg.id)) {
                    _connectionState.value = ConnectionState.Error
                }
                _lastError.value = msg.errorMessage
                Log.e(TAG, "Buttplug error: ${msg.errorMessage} (id=${msg.id}, pending=${clientRef?.isPending(msg.id) ?: false})")
            }
            else -> { /* ignore */ }
        }
    }

    private fun DeviceAdded.toCommandCapabilities(): DeviceCommandCapabilities =
        DeviceCommandCapabilities(
            name = deviceName,
            rotateFeatureCount = deviceMessages.rotateCmd?.featureCount ?: 0,
            scalarRotateFeatureCount = deviceMessages.scalarCmd?.featureCount ?: 0
        )

    private fun com.example.syncplayer.data.device.buttplug.DeviceInfoMsg.toCommandCapabilities(): DeviceCommandCapabilities =
        DeviceCommandCapabilities(
            name = deviceName,
            rotateFeatureCount = deviceMessages.rotateCmd?.featureCount ?: 0,
            scalarRotateFeatureCount = deviceMessages.scalarCmd?.featureCount ?: 0
        )

    private fun onMessageReceived(jsonStr: String) {
        Log.v(TAG, "Received: $jsonStr")
        try {
            val msgs = ButtplugJson.deserializeBatch(jsonStr)
            for (msg in msgs) {
                onMessageReceivedSingle(msg)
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

            try {
                val msgs = ButtplugJson.deserializeBatch(message)

                // Step 1: Handle pending awaits first (command responses)
                val handledIds = mutableSetOf<Int>()
                for (msg in msgs) {
                    val predicate = pending.remove(msg.id)
                    if (predicate != null) {
                        predicate(msg)
                        handledIds.add(msg.id)
                    }
                }

                // Step 2: Handle global events only for non-pending messages
                for (msg in msgs) {
                    if (msg.id !in handledIds) {
                        onMessageReceivedSingle(msg)
                    }
                }
            } catch (ex: Exception) {
                Log.e(TAG, "Failed to parse message: $message", ex)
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

        fun isPending(msgId: Int): Boolean = pending.containsKey(msgId)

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
            try {
                sendMsg(msg)
                while (resultRef.get() == null) {
                    delay(50)
                }
                resultRef.get()
            } finally {
                pending.remove(id)
            }
        }
    }
}
