package com.example.syncplayer.ui.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.syncplayer.data.device.IntifaceDeviceRepository
import com.example.syncplayer.data.device.PreviewDeviceRepository
import com.example.syncplayer.data.script.CsvScriptParser
import com.example.syncplayer.data.script.NamedDocument
import com.example.syncplayer.data.script.ScriptAutoMatcher
import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.model.ScriptAction
import com.example.syncplayer.domain.sync.SyncEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withContext

@Composable
fun SmbConfigScreen(
    onBrowse: () -> Unit,
    onDevice: () -> Unit,
    onSettings: () -> Unit
) {
    SyncScaffold(title = "SMB Connection") { modifier ->
        var host by remember { mutableStateOf("") }
        var share by remember { mutableStateOf("") }
        var username by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }

        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(host, { host = it }, label = { Text("Host") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(share, { share = it }, label = { Text("Share") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(username, { username = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onBrowse) { Text("Browse") }
                OutlinedButton(onClick = onDevice) { Text("Device") }
                OutlinedButton(onClick = onSettings) { Text("Settings") }
            }
            StatusBlock(
                title = "Current focus",
                body = "Video playback and CSV sync are implemented first; SMB will plug into this path later."
            )
        }
    }
}

@Composable
fun BrowserScreen(
    onPlay: () -> Unit,
    onDevice: () -> Unit,
    onBack: () -> Unit
) {
    SyncScaffold(title = "SMB Browser") { modifier ->
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("SMB browsing is still pending.", fontWeight = FontWeight.SemiBold)
            HorizontalDivider()
            PlaceholderRow("Next integration", "Use selected SMB media and matching CSV as Player input.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPlay) { Text("Open Player") }
                OutlinedButton(onClick = onDevice) { Text("Device") }
                OutlinedButton(onClick = onBack) { Text("Back") }
            }
        }
    }
}

@Composable
fun DeviceScreen(
    modifier: Modifier = Modifier,
    repository: com.example.syncplayer.domain.repository.DeviceRepository = PreviewDeviceRepository()
) {
    val scope = rememberCoroutineScope()
    var serverUrl by remember { mutableStateOf("ws://192.168.1.100:12345") }
    var connectionStatus by remember { mutableStateOf("Not connected") }
    var devices by remember { mutableStateOf(listOf<com.example.syncplayer.domain.model.DeviceInfo>()) }
    var selectedDevice by remember { mutableStateOf<com.example.syncplayer.domain.model.DeviceInfo?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var isConnecting by remember { mutableStateOf(false) }
    var selectedMode by remember { mutableStateOf(0) }
    var lastError by remember { mutableStateOf<String?>(null) }

    val intifaceRepo = repository as? IntifaceDeviceRepository

    // Observe repository state if it's IntifaceDeviceRepository
    if (intifaceRepo != null) {
        LaunchedEffect(Unit) {
            intifaceRepo.connectionState.collect { state ->
                connectionStatus = when (state) {
                    IntifaceDeviceRepository.ConnectionState.Connected -> "Connected"
                    IntifaceDeviceRepository.ConnectionState.Connecting -> "Connecting..."
                    IntifaceDeviceRepository.ConnectionState.Error -> "Connection error"
                    IntifaceDeviceRepository.ConnectionState.Disconnected -> "Not connected"
                }
            }
        }
        LaunchedEffect(Unit) {
            intifaceRepo.isScanning.collect { scanning ->
                isScanning = scanning
            }
        }
        LaunchedEffect(Unit) {
            intifaceRepo.startScanning().collect { list ->
                devices = list
            }
        }
        LaunchedEffect(Unit) {
            intifaceRepo.lastError.collect { error ->
                lastError = error
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Connection mode selector
        val modes = listOf("External Intiface", "Embedded (coming soon)")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            modes.forEachIndexed { index, label ->
                val isSelected = selectedMode == index
                Button(
                    onClick = { selectedMode = index },
                    modifier = Modifier.weight(1f),
                    enabled = index == 0 // Only external is implemented
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        if (selectedMode == 0) {
            // External Intiface mode
            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("Intiface Central URL") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Text(
                "Default: ws://YOUR_PC_IP:12345\nFind IP in Intiface Central → Settings",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            isConnecting = true
                            lastError = null
                            repository.connectToServer(serverUrl)
                                .onSuccess {
                                    connectionStatus = "Connected"
                                    lastError = null
                                }
                                .onFailure {
                                    connectionStatus = "Error: ${it.message}"
                                    lastError = it.message
                                }
                            isConnecting = false
                        }
                    },
                    enabled = !isConnecting && connectionStatus != "Connected"
                ) {
                    Text(if (isConnecting) "Connecting..." else "Connect")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            intifaceRepo?.disconnect()
                            connectionStatus = "Disconnected"
                            selectedDevice = null
                            lastError = null
                        }
                    },
                    enabled = connectionStatus == "Connected"
                ) {
                    Text("Disconnect")
                }
            }

            // Network diagnostics
            var diagResult by remember { mutableStateOf<String?>(null) }
            var isDiagnosing by remember { mutableStateOf(false) }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        isDiagnosing = true
                        diagResult = null
                        diagResult = runNetworkDiagnostics(serverUrl)
                        isDiagnosing = false
                    }
                },
                enabled = !isDiagnosing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isDiagnosing) "Testing..." else "Test Network Reachability")
            }

            if (diagResult != null) {
                Text(
                    text = diagResult!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (diagResult!!.startsWith("OK")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
            }

            // Show error details if any
            if (lastError != null) {
                Text(
                    text = "Error: $lastError",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Status: $connectionStatus", fontWeight = FontWeight.Medium)
                Button(
                    onClick = {
                        scope.launch {
                            repository.startScanning()
                        }
                    },
                    enabled = connectionStatus == "Connected" && !isScanning
                ) {
                    Text(if (isScanning) "Scanning..." else "Scan")
                }
            }

            HorizontalDivider()

            Text("Devices", fontWeight = FontWeight.SemiBold)

            if (devices.isEmpty()) {
                Text("No devices found. Tap Scan to discover.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                devices.forEach { device ->
                    val isSelected = selectedDevice?.index == device.index
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent,
                                shape = MaterialTheme.shapes.small
                            )
                            .clickable {
                                selectedDevice = device
                                scope.launch {
                                    repository.connectDevice(device.index)
                                }
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = device.displayName,
                            modifier = Modifier.weight(1f),
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                        if (isSelected) {
                            Text(
                                "Selected",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        } else {
            // Embedded mode placeholder
            Text(
                "Embedded Intiface mode is not yet implemented.\n\n" +
                "This will allow direct BLE connection to U.F.O. TW without running Intiface Central separately.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PlayerScreen(
    modifier: Modifier = Modifier,
    deviceRepository: com.example.syncplayer.domain.repository.DeviceRepository = PreviewDeviceRepository()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val csvParser = remember { CsvScriptParser() }

    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var mediaName by remember { mutableStateOf<String?>(null) }
    var csvName by remember { mutableStateOf<String?>(null) }
    var script by remember { mutableStateOf<Script?>(null) }
    var scriptStatus by remember { mutableStateOf("No CSV loaded") }
    var scriptFolders by remember { mutableStateOf(loadScriptFolders(context)) }
    var matchStatus by remember { mutableStateOf("Add script folders, then pick media.") }
    var showFolderMenu by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val player = remember {
        ExoPlayer.Builder(context).build()
    }
    val syncEngine = remember(script) {
        script?.let { SyncEngine(it, deviceRepository) }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val pickedMediaName = getDisplayName(context, uri) ?: uri.lastPathSegment ?: "selected-media"
        videoUri = uri
        mediaName = pickedMediaName
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        scope.launch {
            autoLoadMatchingScript(
                context = context,
                csvParser = csvParser,
                mediaName = pickedMediaName,
                scriptFolderUris = scriptFolders
            )
                .onSuccess { loaded ->
                    script = loaded.script
                    csvName = loaded.csvName
                    scriptStatus = buildScriptStatus(loaded.script)
                    matchStatus = "Matched CSV automatically."
                }
                .onFailure {
                    script = null
                    scriptStatus = "No CSV loaded"
                    matchStatus = it.message ?: "No matching CSV found."
                }
        }
    }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        csvName = getDisplayName(context, uri) ?: uri.lastPathSegment ?: "selected.csv"
        scope.launch {
            val result = readCsvScript(
                context = context,
                csvParser = csvParser,
                videoName = mediaName ?: videoUri?.lastPathSegment ?: "selected-media",
                csvUri = uri
            )
            result
                .onSuccess { loadedScript ->
                    script = loadedScript
                    scriptStatus = buildScriptStatus(loadedScript)
                }
                .onFailure {
                    script = null
                    scriptStatus = it.message ?: "CSV load failed"
                }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        val updatedFolders = (scriptFolders + uri.toString()).distinct()
        scriptFolders = updatedFolders
        saveScriptFolders(context, updatedFolders)
        matchStatus = "Script folders: ${updatedFolders.size}"

        val currentMediaName = mediaName ?: return@rememberLauncherForActivityResult
        scope.launch {
            autoLoadMatchingScript(
                context = context,
                csvParser = csvParser,
                mediaName = currentMediaName,
                scriptFolderUris = updatedFolders
            )
                .onSuccess { loaded ->
                    script = loaded.script
                    csvName = loaded.csvName
                    scriptStatus = buildScriptStatus(loaded.script)
                    matchStatus = "Matched CSV automatically."
                }
                .onFailure {
                    script = null
                    scriptStatus = "No CSV loaded"
                    matchStatus = it.message ?: "No matching CSV found."
                }
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(player, syncEngine) {
        while (true) {
            delay(50)
            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            val engine = syncEngine
            if (player.isPlaying && engine != null) {
                engine.onPositionUpdate(currentPositionMs)
            } else {
                deviceRepository.stop()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showFolderMenu) {
            ScriptFolderMenu(
                folders = scriptFolders,
                onAdd = { folderPicker.launch(null) },
                onRemove = { folderUri ->
                    val updatedFolders = scriptFolders - folderUri
                    scriptFolders = updatedFolders
                    saveScriptFolders(context, updatedFolders)
                    matchStatus = "Script folders: ${updatedFolders.size}"
                },
                onBack = { showFolderMenu = false }
            )
            return@Column
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = player
                        useController = true
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { videoPicker.launch(arrayOf("video/*", "audio/*")) }) {
                Text("Pick Media")
            }
            Button(onClick = { csvPicker.launch(arrayOf("text/*", "text/comma-separated-values", "*/*")) }) {
                Text("Pick CSV")
            }
            OutlinedButton(onClick = { showFolderMenu = true }) {
                Text("Folders")
            }
        }

        PlaceholderRow("Media", mediaName ?: "No media selected")
        PlaceholderRow("CSV", csvName ?: scriptStatus)
        MotionPreview(
            script = script,
            currentPositionMs = currentPositionMs,
            durationMs = durationMs
        )
    }
}

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", fontWeight = FontWeight.SemiBold)
        PlaceholderRow("Sync offset", "Not yet implemented.")
        PlaceholderRow("Poll interval", "Not yet implemented.")
    }
}

@Composable
private fun ScriptFolderMenu(
    folders: List<String>,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onBack: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onBack) {
                Text("Back")
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onAdd) {
                Text("Add")
            }
        }

        if (folders.isEmpty()) {
            Text("No script folders added.")
        } else {
            folders.forEach { folderUri ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = folderUri.toFolderLabel(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = { onRemove(folderUri) }) {
                        Text("Remove")
                    }
                }
            }
        }
    }
}

@Composable
private fun MotionPreview(
    script: Script?,
    currentPositionMs: Long,
    durationMs: Long
) {
    val actions = script?.actions.orEmpty()
    val currentAction = actions.lastOrNull { it.atMs <= currentPositionMs }
    val previousAction = actions.lastOrNull { it.atMs < (currentAction?.atMs ?: currentPositionMs) }
    val speed = currentAction?.position ?: 0
    val clockwise = currentAction?.clockwise
        ?: currentAction?.let { current -> previousAction?.let { current.position >= it.position } }
        ?: true

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DirectionIndicator(
                clockwise = clockwise,
                modifier = Modifier
                    .width(44.dp)
                    .fillMaxHeight()
                    .padding(4.dp)
            )
            StrengthBar(
                strength = speed,
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp, vertical = 10.dp)
            )
            ScriptTimelinePreview(
                actions = actions,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun DirectionIndicator(
    clockwise: Boolean,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.outline
    val arrowColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = minOf(size.width, size.height) * 0.40f

            // 外圈细圆环
            drawCircle(
                color = trackColor.copy(alpha = 0.30f),
                radius = radius,
                center = center,
                style = Stroke(width = 2.5f)
            )

            // 弧线（占圆约 220°，缺口 140° 明显可见）
            val arcRadius = radius * 0.68f
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val startAngle = if (clockwise) 150f else -30f
            val sweepAngle = if (clockwise) 220f else -220f

            drawArc(
                color = arrowColor,
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = arcTopLeft,
                size = Size(arcRadius * 2f, arcRadius * 2f),
                style = Stroke(width = 6.5f, cap = StrokeCap.Round)
            )

            // 箭头头：在弧线末端画一个实心三角形
            val endAngleRad = Math.toRadians((startAngle + sweepAngle).toDouble())
            val tipX = center.x + kotlin.math.cos(endAngleRad).toFloat() * arcRadius
            val tipY = center.y + kotlin.math.sin(endAngleRad).toFloat() * arcRadius

            // 切线方向（弧线前进方向）
            val tx = if (clockwise) {
                -kotlin.math.sin(endAngleRad).toFloat()
            } else {
                kotlin.math.sin(endAngleRad).toFloat()
            }
            val ty = if (clockwise) {
                kotlin.math.cos(endAngleRad).toFloat()
            } else {
                -kotlin.math.cos(endAngleRad).toFloat()
            }

            // 垂直于切线的方向（指向圆心外侧）
            val nx = kotlin.math.cos(endAngleRad).toFloat()
            val ny = kotlin.math.sin(endAngleRad).toFloat()

            val arrowSize = 14f
            val baseSize = 8f

            val path = Path().apply {
                moveTo(tipX + tx * arrowSize, tipY + ty * arrowSize)
                lineTo(tipX - nx * baseSize - tx * baseSize * 0.3f, tipY - ny * baseSize - ty * baseSize * 0.3f)
                lineTo(tipX + nx * baseSize - tx * baseSize * 0.3f, tipY + ny * baseSize - ty * baseSize * 0.3f)
                close()
            }
            drawPath(path = path, color = arrowColor)

            // 中心小圆点装饰
            drawCircle(color = arrowColor.copy(alpha = 0.45f), radius = 3.5f, center = center)
        }

        Text(
            text = if (clockwise) "CW" else "CCW",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ScriptTimelinePreview(
    actions: List<ScriptAction>,
    currentPositionMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    var showFullPreview by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val graphEndMs = maxOf(durationMs, actions.lastOrNull()?.atMs ?: 0L, 1L)
    val windowStartMs = currentPositionMs.coerceAtLeast(0L)
    val windowEndMs = (windowStartMs + 60_000L).coerceAtLeast(windowStartMs + 1L)
    val visibleActions = actions.filter { it.atMs in windowStartMs..windowEndMs }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val error = MaterialTheme.colorScheme.error
    val outline = MaterialTheme.colorScheme.outline

    Box(modifier = modifier.height(96.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            val job = scope.launch {
                                delay(viewConfiguration.longPressTimeoutMillis)
                                showFullPreview = true
                            }
                            tryAwaitRelease()
                            job.cancel()
                            showFullPreview = false
                        }
                    )
                }
                .padding(vertical = 8.dp)
        ) {
            val left = 0f
            val right = size.width
            val top = 4f
            val bottom = size.height - 4f
            val height = (bottom - top).coerceAtLeast(1f)

            drawLine(
                color = outline.copy(alpha = 0.35f),
                start = Offset(left, bottom),
                end = Offset(right, bottom),
                strokeWidth = 1f
            )

            visibleActions.forEach { action ->
                val x = left + ((action.atMs - windowStartMs).toFloat() / (windowEndMs - windowStartMs).toFloat())
                    .coerceIn(0f, 1f) * (right - left)
                val strength = (action.position / 100f).coerceIn(0f, 1f)
                val markTop = bottom - (height * (0.18f + strength * 0.82f))
                drawLine(
                    color = strengthColor(strength, primary, secondary, tertiary, error),
                    start = Offset(x, markTop),
                    end = Offset(x, bottom),
                    strokeWidth = 2.2f
                )
            }

            val playheadX = left
            drawLine(
                color = error,
                start = Offset(playheadX, top),
                end = Offset(playheadX, bottom),
                strokeWidth = 3f
            )
        }

        if (showFullPreview) {
            Popup(
                alignment = Alignment.TopCenter,
                offset = with(density) { IntOffset(0, (-152).dp.roundToPx()) }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(horizontal = 4.dp),
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    ) {
                        val left = 0f
                        val right = size.width
                        val top = 4f
                        val bottom = size.height - 4f
                        val height = (bottom - top).coerceAtLeast(1f)

                        drawLine(
                            color = outline.copy(alpha = 0.35f),
                            start = Offset(left, bottom),
                            end = Offset(right, bottom),
                            strokeWidth = 1f
                        )

                        actions.forEach { action ->
                            val x = left + (action.atMs.toFloat() / graphEndMs.toFloat())
                                .coerceIn(0f, 1f) * (right - left)
                            val strength = (action.position / 100f).coerceIn(0f, 1f)
                            val markTop = bottom - (height * (0.18f + strength * 0.82f))
                            drawLine(
                                color = strengthColor(strength, primary, secondary, tertiary, error),
                                start = Offset(x, markTop),
                                end = Offset(x, bottom),
                                strokeWidth = 2.2f
                            )
                        }

                        val playheadFraction = (currentPositionMs.toFloat() / graphEndMs.toFloat()).coerceIn(0f, 1f)
                        val playheadX = left + playheadFraction * (right - left)
                        drawLine(
                            color = error,
                            start = Offset(playheadX, top),
                            end = Offset(playheadX, bottom),
                            strokeWidth = 3f
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StrengthBar(
    strength: Int,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    val fillColor = strengthColor(
        strength = (strength / 100f).coerceIn(0f, 1f),
        primary = MaterialTheme.colorScheme.primary,
        secondary = MaterialTheme.colorScheme.secondary,
        tertiary = MaterialTheme.colorScheme.tertiary,
        error = MaterialTheme.colorScheme.error
    )

    Canvas(modifier = modifier) {
        val barWidth = size.width.coerceAtLeast(1f)
        val fillHeight = size.height * (strength / 100f).coerceIn(0f, 1f)
        drawRect(
            color = trackColor,
            topLeft = Offset(0f, 0f),
            size = Size(barWidth, size.height)
        )
        drawRect(
            color = fillColor,
            topLeft = Offset(0f, size.height - fillHeight),
            size = Size(barWidth, fillHeight)
        )
    }
}

@Composable
private fun CsvMovementGraph(
    script: Script?,
    currentPositionMs: Long,
    durationMs: Long
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("CSV movement", fontWeight = FontWeight.Medium)
        val actions = script?.actions.orEmpty()
        if (actions.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text("Load a CSV with at least two actions to preview movement.")
            }
            return
        }

        val axisColor = MaterialTheme.colorScheme.outline
        val lineColor = MaterialTheme.colorScheme.primary
        val pointColor = MaterialTheme.colorScheme.tertiary
        val playheadColor = MaterialTheme.colorScheme.error
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        val graphEndMs = maxOf(durationMs, actions.last().atMs, 1L)
        val fullScriptSpanMs = (actions.last().atMs - actions.first().atMs).coerceAtLeast(1L)
        val windowSizeMs = if (fullScriptSpanMs <= 20_000L) fullScriptSpanMs else 20_000L
        val halfWindowMs = windowSizeMs / 2L
        val windowStartMs = (currentPositionMs - halfWindowMs)
            .coerceIn(0L, (graphEndMs - windowSizeMs).coerceAtLeast(0L))
        val windowEndMs = (windowStartMs + windowSizeMs).coerceAtLeast(windowStartMs + 1L)
        val visibleActions = actions.filter { it.atMs in windowStartMs..windowEndMs }
        val currentAction = actions.lastOrNull { it.atMs <= currentPositionMs }
        val nextAction = actions.firstOrNull { it.atMs > currentPositionMs }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(8.dp)
        ) {
            val left = 42f
            val top = 18f
            val right = size.width - 16f
            val bottom = size.height - 30f
            val width = (right - left).coerceAtLeast(1f)
            val height = (bottom - top).coerceAtLeast(1f)

            for (step in 0..4) {
                val y = top + height * step / 4f
                drawLine(
                    color = axisColor.copy(alpha = 0.35f),
                    start = Offset(left, y),
                    end = Offset(right, y),
                    strokeWidth = 1f
                )
            }

            drawLine(axisColor, Offset(left, top), Offset(left, bottom), strokeWidth = 2f)
            drawLine(axisColor, Offset(left, bottom), Offset(right, bottom), strokeWidth = 2f)

            val path = Path()
            visibleActions.forEachIndexed { index, action ->
                val x = left + ((action.atMs - windowStartMs).toFloat() / windowSizeMs.toFloat())
                    .coerceIn(0f, 1f) * width
                val y = bottom - (action.position.toFloat() / 100f).coerceIn(0f, 1f) * height
                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )

            visibleActions.forEach { action ->
                val x = left + ((action.atMs - windowStartMs).toFloat() / windowSizeMs.toFloat())
                    .coerceIn(0f, 1f) * width
                val y = bottom - (action.position.toFloat() / 100f).coerceIn(0f, 1f) * height
                drawCircle(color = pointColor, radius = 5f, center = Offset(x, y))
            }

            val playheadX = left + ((currentPositionMs - windowStartMs).toFloat() / windowSizeMs.toFloat())
                .coerceIn(0f, 1f) * width
            drawLine(
                color = playheadColor,
                start = Offset(playheadX, top),
                end = Offset(playheadX, bottom),
                strokeWidth = 5f
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("100", color = labelColor)
            Text("position", color = labelColor)
            Text("0", color = labelColor)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(windowStartMs), color = labelColor)
            Text("${visibleActions.size}/${actions.size} actions", color = labelColor)
            Text(formatTime(windowEndMs), color = labelColor)
        }
        PlaceholderRow(
            "Current action",
            currentAction?.let { "${formatTime(it.atMs)} position ${it.position}" } ?: "none yet"
        )
        PlaceholderRow(
            "Next action",
            nextAction?.let { "${formatTime(it.atMs)} position ${it.position}" } ?: "end of script"
        )
    }
}

private fun strengthColor(
    strength: Float,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    error: Color
): Color =
    when {
        strength < 0.25f -> secondary
        strength < 0.5f -> primary
        strength < 0.75f -> tertiary
        else -> error
    }.copy(alpha = 0.55f + strength.coerceIn(0f, 1f) * 0.45f)

@Composable
private fun PlaybackProgress(currentPositionMs: Long, durationMs: Long) {
    val progress = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    Text("${formatTime(currentPositionMs)} / ${formatTime(durationMs)}")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SyncScaffold(
    title: String,
    content: @Composable (Modifier) -> Unit
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }) }
    ) { padding ->
        content(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        )
    }
}

@Composable
private fun PlaceholderRow(title: String, detail: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(title, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
        Text(detail)
    }
}

@Composable
private fun StatusBlock(title: String, body: String) {
    Spacer(Modifier.height(8.dp))
    HorizontalDivider()
    Spacer(Modifier.height(8.dp))
    Row {
        Text(title, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Text(body)
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

private fun buildScriptStatus(script: Script): String {
    val first = script.actions.first()
    val last = script.actions.last()
    return "Loaded ${script.actions.size} actions, first ${formatTime(first.atMs)} pos ${first.position}, last ${formatTime(last.atMs)} pos ${last.position}"
}

private suspend fun readCsvScript(
    context: Context,
    csvParser: CsvScriptParser,
    videoName: String,
    csvUri: Uri
): Result<Script> = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(csvUri)?.bufferedReader()?.use { it.readText() }
            ?: error("Could not read CSV file.")
    }.mapCatching { csvText ->
        csvParser.parse(videoName, csvText).getOrThrow()
    }
}

private suspend fun autoLoadMatchingScript(
    context: Context,
    csvParser: CsvScriptParser,
    mediaName: String,
    scriptFolderUris: List<String>
): Result<LoadedScript> = withContext(Dispatchers.IO) {
    runCatching {
        require(scriptFolderUris.isNotEmpty()) { "No script folders configured." }

        val scripts = scriptFolderUris
            .flatMap { folderUri -> listCsvDocumentsInFolder(context, Uri.parse(folderUri)) }
        val match = ScriptAutoMatcher.findScriptForMedia(mediaName, scripts)
            ?: error("No CSV found for $mediaName. Expected same name or same name + UFO.")

        val script = readCsvScript(
            context = context,
            csvParser = csvParser,
            videoName = mediaName,
            csvUri = Uri.parse(match.uri)
        ).getOrThrow()
        LoadedScript(script = script, csvName = match.name)
    }
}

private data class LoadedScript(
    val script: Script,
    val csvName: String
)

private fun listCsvDocumentsInFolder(context: Context, folderUri: Uri): List<NamedDocument> {
    val resolver = context.contentResolver
    val treeDocumentId = DocumentsContract.getTreeDocumentId(folderUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, treeDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    val documents = mutableListOf<NamedDocument>()

    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

        while (cursor.moveToNext()) {
            val mimeType = cursor.getString(mimeColumn)
            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue

            val name = cursor.getString(nameColumn) ?: continue
            if (!name.endsWith(".csv", ignoreCase = true)) continue

            val documentId = cursor.getString(idColumn)
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, documentId)
            documents += NamedDocument(name = name, uri = documentUri.toString())
        }
    }

    return documents
}

private fun getDisplayName(context: Context, uri: Uri): String? {
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
    return context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
    }
}

private fun loadScriptFolders(context: Context): List<String> =
    context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(SCRIPT_FOLDERS_KEY, emptySet())
        .orEmpty()
        .toList()

private fun saveScriptFolders(context: Context, folders: List<String>) {
    context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(SCRIPT_FOLDERS_KEY, folders.toSet())
        .apply()
}

private fun String.toFolderLabel(): String {
    val decoded = Uri.decode(this)
    return decoded.substringAfterLast('/').substringAfterLast(':').ifBlank { decoded }
}

private suspend fun runNetworkDiagnostics(serverUrl: String): String = withContext(Dispatchers.IO) {
    val results = mutableListOf<String>()

    // 1. Parse the URL
    val host: String
    val port: Int
    try {
        val uri = java.net.URI(serverUrl)
        host = uri.host ?: return@withContext "FAIL: Cannot parse host from URL"
        port = if (uri.port != -1) uri.port else 12345
    } catch (e: Exception) {
        return@withContext "FAIL: Invalid URL format: ${e.message}"
    }

    // 2. Test public internet access (proves App has network permission)
    try {
        java.net.URL("https://httpbin.org/get")
            .openConnection()
            .apply { connectTimeout = 5000; readTimeout = 5000 }
            .getInputStream()
            .use { it.readBytes() }
        results.add("Internet: OK (App has network permission)")
    } catch (e: Exception) {
        results.add("Internet: FAIL (${e.javaClass.simpleName}: ${e.message})")
        results.add("-> If this fails, the App may be blocked by system firewall or data saver")
    }

    // 3. Test TCP socket to Intiface host:port
    try {
        java.net.Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, port), 5000)
            results.add("TCP to $host:$port: OK (host is reachable, port is open)")
        }
    } catch (e: java.net.UnknownHostException) {
        results.add("TCP to $host:$port: FAIL (Unknown host: $host)")
        results.add("-> Check that the IP address is correct")
    } catch (e: java.net.SocketTimeoutException) {
        results.add("TCP to $host:$port: FAIL (Timeout - host reachable but port $port closed/firewalled)")
        results.add("-> 1. Is Intiface Central running and Server started?")
        results.add("-> 2. Is Windows Firewall blocking port $port?")
        results.add("-> 3. Are phone and PC on the same WiFi?")
    } catch (e: Exception) {
        results.add("TCP to $host:$port: FAIL (${e.javaClass.simpleName}: ${e.message})")
    }

    // 4. Test WebSocket handshake
    try {
        val wsUri = java.net.URI("ws://$host:$port")
        val client = object : org.java_websocket.client.WebSocketClient(wsUri) {
            override fun onOpen(handshake: org.java_websocket.handshake.ServerHandshake?) {}
            override fun onMessage(message: String?) {}
            override fun onClose(code: Int, reason: String?, remote: Boolean) {}
            override fun onError(ex: Exception?) {}
        }
        val connected = client.connectBlocking(3, java.util.concurrent.TimeUnit.SECONDS)
        if (connected) {
            results.add("WebSocket handshake: OK (Intiface is responding)")
            client.close()
        } else {
            results.add("WebSocket handshake: FAIL (Could not complete handshake)")
        }
    } catch (e: Exception) {
        results.add("WebSocket handshake: FAIL (${e.javaClass.simpleName}: ${e.message})")
    }

    results.joinToString("\n")
}

private const val PLAYER_PREFS_NAME = "player_prefs"
private const val SCRIPT_FOLDERS_KEY = "script_folders"
