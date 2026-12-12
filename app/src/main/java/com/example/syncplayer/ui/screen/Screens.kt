package com.example.syncplayer.ui.screen

import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.example.syncplayer.R
import com.example.syncplayer.data.device.IntifaceDeviceRepository
import com.example.syncplayer.data.device.PreviewDeviceRepository
import com.example.syncplayer.data.script.CsvScriptParser
import com.example.syncplayer.data.script.NamedDocument
import com.example.syncplayer.data.script.ScriptAutoMatcher
import com.example.syncplayer.data.subtitle.SrtSubtitleParser
import com.example.syncplayer.data.subtitle.SubtitleAutoMatcher
import com.example.syncplayer.data.subtitle.VttSubtitleParser
import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.model.ScriptAction
import com.example.syncplayer.domain.model.SubtitleTrack
import com.example.syncplayer.domain.sync.SyncEngine
import com.example.syncplayer.playback.PlaybackRuntime
import com.example.syncplayer.playback.PlaybackService
import com.example.syncplayer.playback.loadOverlaySubtitleSettings
import com.example.syncplayer.playback.saveOverlaySubtitleSettings
import kotlin.math.roundToInt
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    val context = LocalContext.current
    var urlHistory by remember { mutableStateOf(loadUrlHistory(context)) }
    var serverUrl by remember { mutableStateOf(urlHistory.firstOrNull() ?: "ws://192.168.1.100:12345") }
    var embeddedUrl by remember { mutableStateOf("ws://127.0.0.1:12345") }
    var devices by remember { mutableStateOf(listOf<com.example.syncplayer.domain.model.DeviceInfo>()) }
    var selectedDevice by remember { mutableStateOf<com.example.syncplayer.domain.model.DeviceInfo?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var selectedMode by remember { mutableStateOf(0) }
    var lastError by remember { mutableStateOf<String?>(null) }

    val intifaceRepo = repository as? IntifaceDeviceRepository

    // Connection state — single source of truth from repository flow
    val connectionState by intifaceRepo?.connectionState?.collectAsState(
        IntifaceDeviceRepository.ConnectionState.Disconnected
    ) ?: remember { mutableStateOf(IntifaceDeviceRepository.ConnectionState.Disconnected) }

    val connectionStatus = when (connectionState) {
        IntifaceDeviceRepository.ConnectionState.Connected -> stringResource(R.string.conn_connected)
        IntifaceDeviceRepository.ConnectionState.Connecting -> stringResource(R.string.conn_connecting)
        IntifaceDeviceRepository.ConnectionState.Error -> stringResource(R.string.conn_error)
        IntifaceDeviceRepository.ConnectionState.Disconnected -> stringResource(R.string.conn_disconnected)
    }
    val isConnecting = connectionState == IntifaceDeviceRepository.ConnectionState.Connecting
    val isConnected = connectionState == IntifaceDeviceRepository.ConnectionState.Connected

    // Observe repository state if it's IntifaceDeviceRepository
    if (intifaceRepo != null) {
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

    val currentUrl = if (selectedMode == 0) serverUrl else embeddedUrl
    val onUrlChange: (String) -> Unit = if (selectedMode == 0) { { serverUrl = it } } else { { embeddedUrl = it } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Connection mode selector
        val modes = listOf(stringResource(R.string.mode_external), stringResource(R.string.mode_embedded))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            modes.forEachIndexed { index, label ->
                val isSelected = selectedMode == index
                Button(
                    onClick = { selectedMode = index },
                    modifier = Modifier.weight(1f),
                    enabled = !isConnecting && !isConnected
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        // URL input
        OutlinedTextField(
            value = currentUrl,
            onValueChange = onUrlChange,
            label = { Text("Intiface Central URL") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        // URL history chips
        if (urlHistory.isNotEmpty() && selectedMode == 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                urlHistory.forEach { url ->
                    TextButton(
                        onClick = { serverUrl = url },
                        modifier = Modifier.height(32.dp),
                        shape = RectangleShape
                    ) {
                        Text(
                            url.removePrefix("ws://"),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (selectedMode == 0) {
            Text(
                stringResource(R.string.hint_external_url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                stringResource(R.string.hint_embedded_url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        lastError = null
                        repository.connectToServer(currentUrl)
                            .onSuccess {
                                lastError = null
                                if (selectedMode == 0) {
                                    addUrlToHistory(context, currentUrl)
                                    urlHistory = loadUrlHistory(context)
                                }
                            }
                            .onFailure {
                                lastError = it.message
                            }
                    }
                },
                enabled = !isConnecting && !isConnected
            ) {
                Text(if (isConnecting) stringResource(R.string.action_connecting) else stringResource(R.string.action_connect))
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        intifaceRepo?.disconnect()
                        selectedDevice = null
                        lastError = null
                    }
                },
                enabled = isConnected
            ) {
                Text(stringResource(R.string.action_disconnect))
            }
        }

        // Network diagnostics (only for external mode)
        if (selectedMode == 0) {
            var diagResult by remember { mutableStateOf<DiagResult?>(null) }
            var isDiagnosing by remember { mutableStateOf(false) }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        isDiagnosing = true
                        diagResult = null
                        diagResult = runNetworkDiagnostics(context, currentUrl)
                        isDiagnosing = false
                    }
                },
                enabled = !isDiagnosing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isDiagnosing) stringResource(R.string.testing) else stringResource(R.string.test_network))
            }

            diagResult?.let { result ->
                Text(
                    text = result.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.ok) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
            }
        }

        // Show error details if any
        lastError?.let { error ->
            Text(
                text = stringResource(R.string.error_prefix, error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.status_prefix, connectionStatus), fontWeight = FontWeight.Medium)
            Button(
                onClick = {
                    scope.launch {
                        repository.startScanning()
                    }
                },
                enabled = isConnected && !isScanning
            ) {
                Text(if (isScanning) stringResource(R.string.action_scanning) else stringResource(R.string.action_scan))
            }
        }

        HorizontalDivider()

        Text(stringResource(R.string.devices_title), fontWeight = FontWeight.SemiBold)

        if (devices.isEmpty()) {
            Text(stringResource(R.string.no_devices_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            devices.forEach { device ->
                val isSelected = selectedDevice?.index == device.index
                val canRotate = device.rotateFeatureCount > 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else Color.Transparent,
                            shape = MaterialTheme.shapes.small
                        )
                        .then(
                            if (canRotate) {
                                Modifier.clickable {
                                    selectedDevice = device
                                    scope.launch {
                                        repository.connectDevice(device.index)
                                    }
                                }
                            } else Modifier
                        )
                        .alpha(if (canRotate) 1f else 0.5f)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = device.displayName,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                    if (!canRotate) {
                        Text(
                            stringResource(R.string.no_rotation),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (isSelected) {
                        Text(
                            stringResource(R.string.selected),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlayerScreen(
    modifier: Modifier = Modifier,
    deviceRepository: com.example.syncplayer.domain.repository.DeviceRepository = PreviewDeviceRepository(),
    sidebarVisible: Boolean = false,
    onSidebarToggle: (Boolean) -> Unit = {},
    refreshSignal: Int = 0,
    onCanRefreshChange: (Boolean) -> Unit = {},
    strengthScale: Int = 100
) {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var controllerError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { controller = it }
                    .onFailure { controllerError = it.message }
            },
            androidx.core.content.ContextCompat.getMainExecutor(context)
        )
        onDispose {
            controller?.release()
            controller = null
            if (!future.isDone) future.cancel(true)
        }
    }

    val connectedPlayer = controller
    if (connectedPlayer == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(controllerError ?: stringResource(R.string.playback_service_connecting))
        }
        return
    }

    PlayerScreenContent(
        modifier = modifier,
        player = connectedPlayer,
        deviceRepository = deviceRepository,
        sidebarVisible = sidebarVisible,
        onSidebarToggle = onSidebarToggle,
        refreshSignal = refreshSignal,
        onCanRefreshChange = onCanRefreshChange,
        strengthScale = strengthScale
    )
}

@Composable
private fun PlayerScreenContent(
    modifier: Modifier,
    player: Player,
    deviceRepository: com.example.syncplayer.domain.repository.DeviceRepository,
    sidebarVisible: Boolean,
    onSidebarToggle: (Boolean) -> Unit,
    refreshSignal: Int,
    onCanRefreshChange: (Boolean) -> Unit,
    strengthScale: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val csvParser = remember { CsvScriptParser() }

    var videoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var mediaName by rememberSaveable { mutableStateOf<String?>(null) }
    var csvName by rememberSaveable { mutableStateOf<String?>(null) }
    var script by remember { mutableStateOf<Script?>(PlaybackRuntime.script.value) }
    var scriptStatus by rememberSaveable { mutableStateOf(context.getString(R.string.no_csv_loaded)) }
    var matchStatus by rememberSaveable { mutableStateOf(context.getString(R.string.match_hint_add_folders)) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var resumePositionMs by rememberSaveable { mutableLongStateOf(0L) }
    var autoMatchJob by remember { mutableStateOf<Job?>(null) }

    // Media folder & file list state
    var mediaFolderUri by remember { mutableStateOf<Uri?>(null) }

    // Browser state for file-manager-like sidebar
    var browseUri by remember { mutableStateOf<Uri?>(null) }
    var browseStack by remember { mutableStateOf(listOf<Uri>()) }
    var folderContents by remember { mutableStateOf(FolderContents()) }

    // Auto-load last media folder on first launch
    LaunchedEffect(Unit) {
        val saved = loadMediaFolder(context)
        if (saved != null) {
            val uri = Uri.parse(saved)
            mediaFolderUri = uri
            browseUri = uri
            browseStack = emptyList()
            val contents = withContext(Dispatchers.IO) {
                listFolderContents(context, uri)
            }
            folderContents = contents
        }
    }

    var showCsvDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var currentFolderCsvs by remember { mutableStateOf(listOf<NamedDocument>()) }
    var currentFolderSubtitles by remember { mutableStateOf(listOf<NamedDocument>()) }
    var subtitleUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var subtitleName by rememberSaveable { mutableStateOf<String?>(null) }
    var subtitleTrack by remember { mutableStateOf<SubtitleTrack?>(PlaybackRuntime.subtitleTrack.value) }
    val srtParser = remember { SrtSubtitleParser() }
    val vttParser = remember { VttSubtitleParser() }

    LaunchedEffect(script) {
        PlaybackRuntime.setScript(script)
    }
    LaunchedEffect(subtitleTrack) {
        PlaybackRuntime.setSubtitleTrack(subtitleTrack)
    }
    LaunchedEffect(strengthScale) {
        PlaybackRuntime.setStrengthScale(strengthScale.toFloat())
    }

    fun buildMediaItem(videoUri: Uri, subUri: Uri?): MediaItem {
        val builder = MediaItem.Builder().setUri(videoUri)
        if (subUri != null) {
            val mimeType = when (subtitleName?.substringAfterLast('.', "")?.lowercase()) {
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                "vtt" -> MimeTypes.TEXT_VTT
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val subtitleConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
                .setMimeType(mimeType)
                .setLanguage("und")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subtitleConfig))
        }
        return builder.build()
    }

    suspend fun loadAndApplyScript(targetMediaName: String) {
        autoLoadMatchingScript(
            context = context,
            csvParser = csvParser,
            mediaName = targetMediaName,
            scriptFolderUris = loadScriptFolders(context),
            mediaFolderUri = browseUri
        ).onSuccess { loaded ->
            script = loaded.script
            csvName = loaded.csvName
            scriptStatus = buildScriptStatus(context, loaded.script)
            matchStatus = context.getString(R.string.matched_csv_auto)
        }.onFailure {
            script = null
            csvName = null
            scriptStatus = context.getString(R.string.no_csv_loaded)
            matchStatus = it.message ?: context.getString(R.string.error_csv_load_failed)
        }
    }

    fun playMediaFile(file: NamedDocument) {
        val fileUri = Uri.parse(file.uri)
        resumePositionMs = 0
        videoUri = fileUri
        mediaName = file.name
        // Clear previous subtitle state and start playing without subtitle
        subtitleTrack = null
        subtitleName = null
        subtitleUri = null
        player.setMediaItem(buildMediaItem(fileUri, null))
        player.prepare()
        autoMatchJob?.cancel()
        autoMatchJob = scope.launch {
            loadAndApplyScript(file.name)
            // Auto-match subtitle from current media folder
            autoLoadMatchingSubtitle(
                context = context,
                srtParser = srtParser,
                vttParser = vttParser,
                mediaName = file.name,
                mediaFolderUri = browseUri
            )
                .onSuccess { loaded ->
                    subtitleTrack = loaded.track
                    subtitleName = loaded.name
                    subtitleUri = Uri.parse(loaded.uri)
                    // Rebuild media item with subtitle, keep playback position
                    videoUri?.let { player.setMediaItem(buildMediaItem(it, subtitleUri), false) }
                    player.prepare()
                }
                .onFailure {
                    subtitleTrack = null
                    subtitleName = null
                    subtitleUri = null
                    // Ensure player has no subtitle track, keep playback position
                    videoUri?.let { player.setMediaItem(buildMediaItem(it, null), false) }
                    player.prepare()
                }
        }
    }

    // Notify parent when refresh availability changes
    LaunchedEffect(mediaName) {
        onCanRefreshChange(mediaName != null)
    }

    // Respond to external refresh signal
    LaunchedEffect(refreshSignal) {
        if (refreshSignal > 0) {
            val currentMediaName = mediaName ?: return@LaunchedEffect
            autoMatchJob?.cancel()
            autoMatchJob = scope.launch { loadAndApplyScript(currentMediaName) }
        }
    }

    val mediaFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        saveMediaFolder(context, uri.toString())
        mediaFolderUri = uri
        browseUri = uri
        browseStack = emptyList()
        scope.launch {
            val contents = withContext(Dispatchers.IO) {
                listFolderContents(context, uri)
            }
            folderContents = contents
            onSidebarToggle(true)
            matchStatus = context.getString(R.string.found_media_files, contents.files.size)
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
                    scriptStatus = buildScriptStatus(context, loadedScript)
                }
                .onFailure {
                    script = null
                    scriptStatus = it.message ?: context.getString(R.string.error_csv_load_failed)
                }
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val pickedName = getDisplayName(context, uri) ?: uri.lastPathSegment ?: "selected.srt"
        subtitleName = pickedName
        scope.launch {
            val result = readSubtitle(
                context = context,
                srtParser = srtParser,
                vttParser = vttParser,
                name = pickedName,
                uri = uri
            )
            result
                .onSuccess { loaded ->
                    subtitleTrack = loaded.track
                    subtitleUri = loaded.playbackUri
                    // Rebuild media item with subtitle, keep playback position
                    videoUri?.let { player.setMediaItem(buildMediaItem(it, loaded.playbackUri), false) }
                    player.prepare()
                }
                .onFailure {
                    subtitleTrack = null
                }
        }
    }

    var hasAutoAdvanced by remember { mutableStateOf(false) }

    // 配置变更（如旋转）后恢复播放
    LaunchedEffect(Unit) {
        val uri = videoUri
        if (uri != null && player.currentMediaItem == null) {
            player.setMediaItem(buildMediaItem(uri, subtitleUri))
            player.prepare()
            player.seekTo(resumePositionMs)
            val name = mediaName
            if (script == null && name != null) {
                loadAndApplyScript(name)
            }
        }
    }

    LaunchedEffect(player) {
        while (true) {
            delay(50)
            currentPositionMs = player.currentPosition.coerceAtLeast(0L)
            if (currentPositionMs / 1_000L != resumePositionMs / 1_000L) {
                resumePositionMs = currentPositionMs
            }
            durationMs = player.duration.coerceAtLeast(0L)
            if (player.isPlaying) {
                hasAutoAdvanced = false
            }
            // Auto-advance to next file on playback end
            if (player.playbackState == androidx.media3.common.Player.STATE_ENDED && !hasAutoAdvanced) {
                hasAutoAdvanced = true
                val files = folderContents.files
                val currentIndex = files.indexOfFirst { it.name == mediaName }
                if (currentIndex >= 0 && currentIndex < files.size - 1) {
                    playMediaFile(files[currentIndex + 1])
                }
            }
        }
    }

    val folderLabel = mediaFolderUri?.toString()?.toFolderLabel() ?: stringResource(R.string.no_folder)

    BackHandler(enabled = sidebarVisible) {
        onSidebarToggle(false)
    }

    Row(modifier = modifier.fillMaxSize()) {
        // Left sidebar
        if (sidebarVisible) {
            Column(
                modifier = Modifier
                    .width(220.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(8.dp)
            ) {
                // Folder name + pick folder button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Show .. button when not at root
                    if (browseStack.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                val parent = browseStack.lastOrNull()
                                if (parent != null) {
                                    browseStack = browseStack.dropLast(1)
                                    browseUri = parent
                                    scope.launch {
                                        val contents = withContext(Dispatchers.IO) {
                                            listFolderContents(context, parent)
                                        }
                                        folderContents = contents
                                    }
                                }
                            },
                            modifier = Modifier.height(32.dp).padding(end = 4.dp),
                            shape = RectangleShape
                        ) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back_to_parent), modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(
                        text = browseUri?.toString()?.toFolderLabel() ?: folderLabel,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { mediaFolderPicker.launch(null) },
                        modifier = Modifier.height(32.dp),
                        shape = RectangleShape
                    ) {
                        Text("📁", style = MaterialTheme.typography.labelSmall)
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                )
                // File list - mixed folders and files
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (folderContents.folders.isEmpty() && folderContents.files.isEmpty()) {
                        Text(
                            stringResource(R.string.no_media_files_here),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    } else {
                        // Folders first
                        folderContents.folders.forEach { folder ->
                            val coverUri = folderContents.folderCovers[folder.name]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        browseStack = browseStack + (browseUri ?: mediaFolderUri!!)
                                        browseUri = Uri.parse(folder.uri)
                                        scope.launch {
                                            val contents = withContext(Dispatchers.IO) {
                                                listFolderContents(context, Uri.parse(folder.uri))
                                            }
                                            folderContents = contents
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (coverUri != null) {
                                    FolderCoverImage(
                                        coverUri = coverUri,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "📁",
                                            style = MaterialTheme.typography.headlineSmall
                                        )
                                    }
                                }
                                Text(
                                    text = folder.name,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        // Then files
                        folderContents.files.forEach { file ->
                            val isSelected = mediaName == file.name
                            val bgColor = if (isSelected)
                                MaterialTheme.colorScheme.primaryContainer
                            else
                                Color.Transparent
                            val textColor = if (isSelected)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bgColor, shape = MaterialTheme.shapes.small)
                                    .clickable { playMediaFile(file) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "🎵",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = file.name,
                                    color = textColor,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main content
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                            keepScreenOn = true
                            // Subtitle styling: white text, black outline, transparent background
                            subtitleView?.apply {
                                val style = androidx.media3.ui.CaptionStyleCompat(
                                    android.graphics.Color.WHITE,          // foreground
                                    android.graphics.Color.TRANSPARENT,  // background
                                    android.graphics.Color.TRANSPARENT,  // window
                                    androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                    android.graphics.Color.BLACK,        // edge (outline)
                                    null                                   // typeface
                                )
                                setStyle(style)
                                setApplyEmbeddedStyles(false)
                                setApplyEmbeddedFontSizes(false)
                                setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
                            }
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxSize()
                )
            }

            InfoRow(
                label = stringResource(R.string.label_media),
                value = mediaName ?: stringResource(R.string.no_media_selected)
            )
            InfoRow(
                label = "CSV",
                value = csvName ?: scriptStatus,
                actionLabel = if (csvName != null) stringResource(R.string.action_change) else stringResource(R.string.action_select),
                onAction = {
                    scope.launch {
                        val csvs = withContext(Dispatchers.IO) {
                            scanCurrentFolderForCsv(context, browseUri)
                        }
                        currentFolderCsvs = csvs
                        showCsvDialog = true
                    }
                }
            )
            InfoRow(
                label = stringResource(R.string.label_subtitle),
                value = subtitleName ?: stringResource(R.string.no_subtitle),
                actionLabel = if (subtitleName != null) stringResource(R.string.action_change) else stringResource(R.string.action_select),
                onAction = {
                    scope.launch {
                        val subs = withContext(Dispatchers.IO) {
                            scanCurrentFolderForSubtitles(context, browseUri)
                        }
                        currentFolderSubtitles = subs
                        showSubtitleDialog = true
                    }
                }
            )
            MotionPreview(
                script = script,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs
            )
        }
    }

    // CSV picker dialog: show files in current folder
    if (showCsvDialog) {
        AlertDialog(
            onDismissRequest = { showCsvDialog = false },
            title = { Text(stringResource(R.string.dialog_select_csv)) },
            text = {
                Column {
                    Text(stringResource(R.string.files_in_current_folder), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    if (currentFolderCsvs.isEmpty()) {
                        Text(
                            stringResource(R.string.no_csv_in_folder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        currentFolderCsvs.forEach { csv ->
                            TextButton(
                                onClick = {
                                    showCsvDialog = false
                                    csvName = csv.name
                                    scope.launch {
                                        val loaded = readCsvScript(context, csvParser, mediaName ?: csv.name, Uri.parse(csv.uri))
                                        loaded.onSuccess {
                                            script = it
                                            scriptStatus = buildScriptStatus(context, it)
                                        }.onFailure {
                                            script = null
                                            scriptStatus = context.getString(R.string.error_load_csv_failed_detail, it.message)
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = csv.name,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCsvDialog = false
                        csvPicker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"))
                    }
                ) {
                    Text(stringResource(R.string.browse_other_folder))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCsvDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Subtitle picker dialog: show files in current folder
    if (showSubtitleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            title = { Text(stringResource(R.string.dialog_select_subtitle)) },
            text = {
                Column {
                    Text(stringResource(R.string.files_in_current_folder), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    if (currentFolderSubtitles.isEmpty()) {
                        Text(
                            stringResource(R.string.no_subtitle_in_folder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        currentFolderSubtitles.forEach { sub ->
                            TextButton(
                                onClick = {
                                    showSubtitleDialog = false
                                    subtitleName = sub.name
                                    scope.launch {
                                        val loaded = readSubtitle(context, srtParser, vttParser, sub.name, Uri.parse(sub.uri)).getOrNull()
                                        subtitleTrack = loaded?.track
                                        subtitleUri = loaded?.playbackUri
                                        videoUri?.let { player.setMediaItem(buildMediaItem(it, subtitleUri), false) }
                                        player.prepare()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = sub.name,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSubtitleDialog = false
                        subtitlePicker.launch(arrayOf("*/*"))
                    }
                ) {
                    Text(stringResource(R.string.browse_other_folder))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubtitleDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    strengthScale: Int = 100,
    onStrengthScaleChange: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    var scriptFolders by remember { mutableStateOf(loadScriptFolders(context)) }
    var overlaySettings by remember { mutableStateOf(loadOverlaySubtitleSettings(context)) }
    var overlayPermissionGranted by remember {
        mutableStateOf(android.provider.Settings.canDrawOverlays(context))
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        overlayPermissionGranted = android.provider.Settings.canDrawOverlays(context)
        if (overlayPermissionGranted) {
            overlaySettings = overlaySettings.copy(enabled = true)
            saveOverlaySubtitleSettings(context, overlaySettings)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val updatedFolders = (scriptFolders + uri.toString()).distinct()
        scriptFolders = updatedFolders
        saveScriptFolders(context, updatedFolders)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.title_settings), fontWeight = FontWeight.SemiBold)

        PlaceholderRow(stringResource(R.string.sync_offset), stringResource(R.string.not_implemented))
        PlaceholderRow(stringResource(R.string.poll_interval), stringResource(R.string.not_implemented))

        HorizontalDivider()

        Text(stringResource(R.string.overlay_subtitle_title), fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.overlay_subtitle_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.overlay_subtitle_enable))
            Switch(
                checked = overlaySettings.enabled && overlayPermissionGranted,
                onCheckedChange = { enabled ->
                    if (enabled && !android.provider.Settings.canDrawOverlays(context)) {
                        overlayPermissionLauncher.launch(
                            Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } else {
                        overlaySettings = overlaySettings.copy(enabled = enabled)
                        saveOverlaySubtitleSettings(context, overlaySettings)
                    }
                }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.overlay_touch_through))
                Text(
                    stringResource(R.string.overlay_touch_through_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = overlaySettings.touchThrough,
                enabled = overlaySettings.enabled,
                onCheckedChange = {
                    overlaySettings = overlaySettings.copy(touchThrough = it)
                    saveOverlaySubtitleSettings(context, overlaySettings)
                }
            )
        }
        Text(stringResource(R.string.overlay_font_size, overlaySettings.fontSizeSp))
        Slider(
            value = overlaySettings.fontSizeSp.toFloat(),
            onValueChange = { overlaySettings = overlaySettings.copy(fontSizeSp = it.roundToInt()) },
            onValueChangeFinished = { saveOverlaySubtitleSettings(context, overlaySettings) },
            valueRange = 14f..48f,
            steps = 33
        )
        Text(stringResource(R.string.overlay_background_alpha, overlaySettings.backgroundAlpha))
        Slider(
            value = overlaySettings.backgroundAlpha.toFloat(),
            onValueChange = { overlaySettings = overlaySettings.copy(backgroundAlpha = it.roundToInt()) },
            onValueChangeFinished = { saveOverlaySubtitleSettings(context, overlaySettings) },
            valueRange = 0f..100f,
            steps = 19
        )
        Text(
            stringResource(R.string.overlay_srt_vtt_only),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        Text(stringResource(R.string.strength_scale_title), fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.strength_scale_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            var pendingScale by remember(strengthScale) { mutableIntStateOf(strengthScale) }
            Text(text = stringResource(R.string.strength_scale_value, pendingScale), modifier = Modifier.width(48.dp))
            Slider(
                value = pendingScale.toFloat(),
                onValueChange = { pendingScale = ((it / 10).roundToInt() * 10).coerceIn(0, 200) },
                onValueChangeFinished = { onStrengthScaleChange(pendingScale) },
                valueRange = 0f..200f,
                steps = 19,
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider()

        Text(stringResource(R.string.script_folders_title), fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.script_folders_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (scriptFolders.isEmpty()) {
            Text(
                stringResource(R.string.no_script_folders),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            scriptFolders.forEach { folderUri ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = folderUri.toFolderLabel(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = {
                            val updated = scriptFolders - folderUri
                            scriptFolders = updated
                            saveScriptFolders(context, updated)
                        }
                    ) {
                        Text(stringResource(R.string.remove), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Button(onClick = { folderPicker.launch(null) }) {
            Text(stringResource(R.string.add_script_folder))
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

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        val isDualChannel = actions.any { it.rightPosition != null }
        if (isDualChannel) {
            // Dual-channel: two compact rows stacked
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                // Left channel row
                Row(
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScriptTimelinePreview(
                        actions = actions,
                        currentPositionMs = currentPositionMs,
                        durationMs = durationMs,
                        isRightChannel = false,
                        compact = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                // Right channel row
                Row(
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScriptTimelinePreview(
                        actions = actions,
                        currentPositionMs = currentPositionMs,
                        durationMs = durationMs,
                        isRightChannel = true,
                        compact = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            // Single-channel: original layout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScriptTimelinePreview(
                    actions = actions,
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    isRightChannel = false,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun DirectionIndicator(
    clockwise: Boolean,
    label: String? = null,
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
            text = label ?: if (clockwise) "CW" else "CCW",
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
    isRightChannel: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showFullPreview by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val channelActions = if (isRightChannel) {
        actions.filter { it.rightPosition != null }
    } else {
        actions
    }

    val graphEndMs = maxOf(durationMs, channelActions.lastOrNull()?.atMs ?: 0L, 1L)
    val windowStartMs = currentPositionMs.coerceAtLeast(0L)
    val windowEndMs = (windowStartMs + 60_000L).coerceAtLeast(windowStartMs + 1L)
    val error = MaterialTheme.colorScheme.error
    val outline = Color(0xFF263238)

    Box(modifier = modifier) {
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
                .padding(vertical = if (compact) 2.dp else 8.dp)
        ) {
            val left = 0f
            val right = size.width
            val top = if (compact) 2f else 4f
            val bottom = size.height - (if (compact) 2f else 4f)
            val height = (bottom - top).coerceAtLeast(1f)

            channelActions.forEachIndexed { index, action ->
                val intervalStartMs = action.atMs
                val intervalEndMs = channelActions.getOrNull(index + 1)?.atMs ?: return@forEachIndexed
                if (intervalEndMs > windowStartMs && intervalStartMs < windowEndMs) {
                    val strength = action.channelStrength(isRightChannel)
                    if (strength > 0f) {
                        val startFraction = ((intervalStartMs - windowStartMs).toFloat() / (windowEndMs - windowStartMs).toFloat())
                            .coerceIn(0f, 1f)
                        val endFraction = ((intervalEndMs - windowStartMs).toFloat() / (windowEndMs - windowStartMs).toFloat())
                            .coerceIn(0f, 1f)
                        val x = left + startFraction * (right - left)
                        val intervalWidth = ((endFraction - startFraction) * (right - left)).coerceAtLeast(1f)
                        val fillTop = bottom - (height * (0.18f + strength * 0.82f))
                        drawRect(
                            color = strengthColor(strength),
                            topLeft = Offset(x, fillTop),
                            size = Size(intervalWidth, bottom - fillTop)
                        )
                        // Border around each bar for better visibility
                        drawRect(
                            color = outline.copy(alpha = 0.75f),
                            topLeft = Offset(x, fillTop),
                            size = Size(intervalWidth, bottom - fillTop),
                            style = Stroke(width = 1f)
                        )
                    }
                }
            }

            drawRect(
                color = outline.copy(alpha = 0.75f),
                topLeft = Offset(left, top),
                size = Size(right - left, height),
                style = Stroke(width = 1f)
            )

            val playheadX = left
            drawLine(
                color = error,
                start = Offset(playheadX, top),
                end = Offset(playheadX, bottom),
                strokeWidth = if (compact) 2f else 3f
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

                        channelActions.forEachIndexed { index, action ->
                            val intervalStartMs = action.atMs
                            val intervalEndMs = channelActions.getOrNull(index + 1)?.atMs ?: return@forEachIndexed
                            if (intervalEndMs > 0L && intervalStartMs < graphEndMs) {
                                val strength = action.channelStrength(isRightChannel)
                                if (strength > 0f) {
                                    val startFraction = (intervalStartMs.toFloat() / graphEndMs.toFloat()).coerceIn(0f, 1f)
                                    val endFraction = (intervalEndMs.toFloat() / graphEndMs.toFloat()).coerceIn(0f, 1f)
                                    val x = left + startFraction * (right - left)
                                    val intervalWidth = ((endFraction - startFraction) * (right - left)).coerceAtLeast(1f)
                                    val fillTop = bottom - (height * (0.18f + strength * 0.82f))
                                    drawRect(
                                        color = strengthColor(strength),
                                        topLeft = Offset(x, fillTop),
                                        size = Size(intervalWidth, bottom - fillTop)
                                    )
                                }
                            }
                        }

                        drawRect(
                            color = outline.copy(alpha = 0.75f),
                            topLeft = Offset(left, top),
                            size = Size(right - left, height),
                            style = Stroke(width = 1f)
                        )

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
        strength = (strength / 100f).coerceIn(0f, 1f)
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

private fun strengthColor(strength: Float): Color {
    val s = strength.coerceIn(0f, 1f)
    return when {
        s < 0.18f -> Color(0xFFBFE7F3)
        s < 0.36f -> Color(0xFF73B9CF)
        s < 0.54f -> Color(0xFFEED45C)
        s < 0.72f -> Color(0xFFFFAE45)
        s < 0.9f -> Color(0xFFFF7A2F)
        else -> Color(0xFFFF2D1F)
    }
}

private fun ScriptAction.channelStrength(isRightChannel: Boolean): Float =
    if (isRightChannel) {
        ((rightPosition ?: 0) / 100f).coerceIn(0f, 1f)
    } else {
        (position / 100f).coerceIn(0f, 1f)
    }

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
private fun InfoRow(
    label: String,
    value: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onAction != null && actionLabel != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun FolderCoverImage(coverUri: String, modifier: Modifier = Modifier) {
    var bitmap by remember(coverUri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    val context = LocalContext.current
    LaunchedEffect(coverUri) {
        bitmap = null
        if (coverUri.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(Uri.parse(coverUri))?.use {
                        bitmap = android.graphics.BitmapFactory.decodeStream(it)
                    }
                } catch (e: Exception) {
                    // ignore decode errors
                }
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text("📁")
        }
    }
}

private fun scanCurrentFolderForCsv(context: Context, folderUri: Uri?): List<NamedDocument> {
    if (folderUri == null) return emptyList()
    return listCsvDocumentsInFolder(context, folderUri)
}

private fun scanCurrentFolderForSubtitles(context: Context, folderUri: Uri?): List<NamedDocument> {
    if (folderUri == null) return emptyList()
    return listSubtitleDocumentsInFolder(context, folderUri)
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

private fun buildScriptStatus(context: Context, script: Script): String {
    val first = script.actions.firstOrNull()
        ?: return context.getString(R.string.script_status_empty)
    val last = script.actions.last()
    return context.getString(
        R.string.script_status_loaded,
        script.actions.size, formatTime(first.atMs), first.position,
        formatTime(last.atMs), last.position
    )
}

private suspend fun readCsvScript(
    context: Context,
    csvParser: CsvScriptParser,
    videoName: String,
    csvUri: Uri
): Result<Script> = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(csvUri)?.bufferedReader()?.use { it.readText() }
            ?: error(context.getString(R.string.error_read_csv))
    }.mapCatching { csvText ->
        csvParser.parse(videoName, csvText).getOrThrow()
    }
}

private suspend fun autoLoadMatchingScript(
    context: Context,
    csvParser: CsvScriptParser,
    mediaName: String,
    scriptFolderUris: List<String>,
    mediaFolderUri: Uri?
): Result<LoadedScript> = withContext(Dispatchers.IO) {
    runCatching {
        val allScripts = mutableListOf<NamedDocument>()

        // 1. Search configured script folders
        scriptFolderUris.forEach { folderUri ->
            allScripts += listCsvDocumentsInFolder(context, Uri.parse(folderUri))
        }

        // 2. Also search the current media folder
        mediaFolderUri?.let { folderUri ->
            allScripts += listCsvDocumentsInFolder(context, folderUri)
        }

        require(allScripts.isNotEmpty()) { context.getString(R.string.error_no_script_folders) }

        val match = ScriptAutoMatcher.findScriptForMedia(mediaName, allScripts)
            ?: error(context.getString(R.string.error_no_csv_for_media, mediaName))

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
    val (treeUri, targetDocumentId) = resolveFolderUri(folderUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetDocumentId)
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
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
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

private const val MEDIA_FOLDER_KEY = "media_folder"
private const val STRENGTH_SCALE_KEY = "strength_scale"

private fun saveMediaFolder(context: Context, folderUri: String) {
    context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(MEDIA_FOLDER_KEY, folderUri)
        .apply()
}

private fun loadMediaFolder(context: Context): String? {
    return context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(MEDIA_FOLDER_KEY, null)
}

internal fun loadStrengthScale(context: Context): Int {
    return context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        .getInt(STRENGTH_SCALE_KEY, 100)
        .coerceIn(0, 200)
}

internal fun saveStrengthScale(context: Context, scale: Int) {
    context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt(STRENGTH_SCALE_KEY, scale.coerceIn(0, 200))
        .apply()
}

private fun String.toFolderLabel(): String {
    val decoded = Uri.decode(this)
    return decoded.substringAfterLast('/').substringAfterLast(':').ifBlank { decoded }
}

private data class DiagResult(val ok: Boolean, val text: String)

private suspend fun runNetworkDiagnostics(context: Context, serverUrl: String): DiagResult = withContext(Dispatchers.IO) {
    val results = mutableListOf<String>()
    var internetOk = false
    var tcpOk = false
    var wsOk = false

    // 1. Parse the URL
    val host: String
    val port: Int
    try {
        val uri = java.net.URI(serverUrl)
        host = uri.host ?: return@withContext DiagResult(false, context.getString(R.string.diag_fail_parse_host))
        port = if (uri.port != -1) uri.port else 12345
    } catch (e: Exception) {
        return@withContext DiagResult(false, context.getString(R.string.diag_fail_invalid_url, e.message))
    }

    // 2. Test public internet access (proves App has network permission)
    try {
        java.net.URL("https://httpbin.org/get")
            .openConnection()
            .apply { connectTimeout = 5000; readTimeout = 5000 }
            .getInputStream()
            .use { it.readBytes() }
        results.add(context.getString(R.string.diag_internet_ok))
        internetOk = true
    } catch (e: Exception) {
        results.add(context.getString(R.string.diag_internet_fail, e.javaClass.simpleName, e.message))
        results.add(context.getString(R.string.diag_internet_fail_hint))
    }

    // 3. Test TCP socket to Intiface host:port
    try {
        java.net.Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, port), 5000)
            results.add(context.getString(R.string.diag_tcp_ok, host, port))
            tcpOk = true
        }
    } catch (e: java.net.UnknownHostException) {
        results.add(context.getString(R.string.diag_tcp_unknown_host, host, port))
        results.add(context.getString(R.string.diag_tcp_unknown_host_hint))
    } catch (e: java.net.SocketTimeoutException) {
        results.add(context.getString(R.string.diag_tcp_timeout, host, port))
        results.add(context.getString(R.string.diag_tcp_timeout_hint1))
        results.add(context.getString(R.string.diag_tcp_timeout_hint2, port))
        results.add(context.getString(R.string.diag_tcp_timeout_hint3))
    } catch (e: Exception) {
        results.add(context.getString(R.string.diag_tcp_fail, host, port, e.javaClass.simpleName, e.message))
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
            results.add(context.getString(R.string.diag_ws_ok))
            wsOk = true
            client.close()
        } else {
            results.add(context.getString(R.string.diag_ws_fail))
        }
    } catch (e: Exception) {
        results.add(context.getString(R.string.diag_ws_fail_detail, e.javaClass.simpleName, e.message))
    }

    DiagResult(ok = internetOk && tcpOk && wsOk, text = results.joinToString("\n"))
}

private fun listMediaDocumentsInFolder(context: Context, folderUri: Uri): List<NamedDocument> {
    val resolver = context.contentResolver
    val (treeUri, targetDocumentId) = resolveFolderUri(folderUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    val documents = mutableListOf<NamedDocument>()
    val mediaExtensions = setOf("mp3", "mp4", "wav", "mkv", "avi", "mov", "flac", "aac", "ogg", "webm", "m4a", "3gp")

    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

        while (cursor.moveToNext()) {
            val mimeType = cursor.getString(mimeColumn)
            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue

            val name = cursor.getString(nameColumn) ?: continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in mediaExtensions) continue

            val documentId = cursor.getString(idColumn)
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
            documents += NamedDocument(name = name, uri = documentUri.toString())
        }
    }

    return documents
}

private const val PLAYER_PREFS_NAME = "player_prefs"
private const val SCRIPT_FOLDERS_KEY = "script_folders"

private data class LoadedSubtitle(
    val track: com.example.syncplayer.domain.model.SubtitleTrack,
    val name: String,
    val uri: String
)

private data class ReadSubtitleResult(
    val track: com.example.syncplayer.domain.model.SubtitleTrack,
    val playbackUri: Uri
)

private suspend fun readSubtitle(
    context: Context,
    srtParser: com.example.syncplayer.data.subtitle.SrtSubtitleParser,
    vttParser: com.example.syncplayer.data.subtitle.VttSubtitleParser,
    name: String,
    uri: Uri
): Result<ReadSubtitleResult> = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error(context.getString(R.string.error_read_subtitle))
    }.mapCatching { text ->
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "vtt") {
            val normalizedText = normalizeVttForPlayback(text)
            val track = vttParser.parse(name, normalizedText).getOrThrow()
            val playbackUri = writeNormalizedSubtitle(context, name, uri, normalizedText)
            ReadSubtitleResult(track = track, playbackUri = playbackUri)
        } else {
            val track = srtParser.parse(name, text).getOrThrow()
            ReadSubtitleResult(track = track, playbackUri = uri)
        }
    }
}

private fun normalizeVttForPlayback(text: String): String {
    val normalized = text
        .removePrefix("\uFEFF")
        .replace("\r\n", "\n")
        .replace("\r", "\n")
    val lines = normalized.split("\n").toMutableList()
    val firstContentLine = lines.indexOfFirst { it.trim().isNotEmpty() }
    if (firstContentLine == -1) return "WEBVTT\n\n"

    val first = lines[firstContentLine].trim()
    return if (first.startsWith("WEBVTT", ignoreCase = true)) {
        lines[firstContentLine] = "WEBVTT"
        lines.joinToString("\n")
    } else {
        "WEBVTT\n\n$normalized"
    }
}

private fun writeNormalizedSubtitle(context: Context, name: String, sourceUri: Uri, text: String): Uri {
    val subtitleDir = File(context.cacheDir, "normalized_subtitles").apply { mkdirs() }
    val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val fileName = "${Integer.toHexString((name + sourceUri.toString()).hashCode())}_$safeName"
    val file = File(subtitleDir, fileName)
    file.writeText(text)
    return Uri.fromFile(file)
}

private suspend fun autoLoadMatchingSubtitle(
    context: Context,
    srtParser: com.example.syncplayer.data.subtitle.SrtSubtitleParser,
    vttParser: com.example.syncplayer.data.subtitle.VttSubtitleParser,
    mediaName: String,
    mediaFolderUri: Uri?
): Result<LoadedSubtitle> = withContext(Dispatchers.IO) {
    runCatching {
        require(mediaFolderUri != null) { context.getString(R.string.error_no_media_folder) }
        val subtitles = listSubtitleDocumentsInFolder(context, mediaFolderUri)
        val match = com.example.syncplayer.data.subtitle.SubtitleAutoMatcher.findSubtitleForMedia(mediaName, subtitles)
            ?: error(context.getString(R.string.error_no_subtitle_for_media, mediaName))
        val loaded = readSubtitle(
            context = context,
            srtParser = srtParser,
            vttParser = vttParser,
            name = match.name,
            uri = Uri.parse(match.uri)
        ).getOrThrow()
        LoadedSubtitle(track = loaded.track, name = match.name, uri = loaded.playbackUri.toString())
    }
}

private fun listSubtitleDocumentsInFolder(context: Context, folderUri: Uri): List<com.example.syncplayer.data.script.NamedDocument> {
    val resolver = context.contentResolver
    val (treeUri, targetDocumentId) = resolveFolderUri(folderUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    val documents = mutableListOf<com.example.syncplayer.data.script.NamedDocument>()
    val subtitleExtensions = setOf("srt", "ass", "ssa", "vtt")

    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

        while (cursor.moveToNext()) {
            val mimeType = cursor.getString(mimeColumn)
            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue

            val name = cursor.getString(nameColumn) ?: continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in subtitleExtensions) continue

            val documentId = cursor.getString(idColumn)
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
            documents += com.example.syncplayer.data.script.NamedDocument(name = name, uri = documentUri.toString())
        }
    }

    return documents
}


private data class FolderContents(
    val folders: List<NamedDocument> = emptyList(),
    val files: List<NamedDocument> = emptyList(),
    val folderCovers: Map<String, String?> = emptyMap() // folder name -> cover image URI
)

private fun resolveFolderUri(folderUri: Uri): Pair<Uri, String> {
    // Distinguish tree URI (tree/xxx) from document URI (tree/xxx/document/yyy)
    val pathSegments = folderUri.pathSegments
    val isTreeUri = pathSegments.size == 2 && pathSegments[0] == "tree"
    val isDocumentUri = pathSegments.size >= 4 && pathSegments[0] == "tree" && pathSegments[2] == "document"

    return when {
        isTreeUri -> {
            folderUri to DocumentsContract.getTreeDocumentId(folderUri)
        }
        isDocumentUri -> {
            // For subfolders: keep the ROOT tree URI, use the subfolder's document ID
            val rootTreeId = pathSegments[1]
            val treeUri = DocumentsContract.buildTreeDocumentUri(folderUri.authority, rootTreeId)
            val docId = DocumentsContract.getDocumentId(folderUri)
            treeUri to docId
        }
        else -> {
            // Fallback — try tree URI path
            folderUri to DocumentsContract.getTreeDocumentId(folderUri)
        }
    }
}

private fun listFolderContents(context: Context, folderUri: Uri): FolderContents {
    val resolver = context.contentResolver
    val (treeUri, targetDocumentId) = resolveFolderUri(folderUri)

    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    val folders = mutableListOf<NamedDocument>()
    val files = mutableListOf<NamedDocument>()
    val mediaExtensions = setOf("mp3", "mp4", "wav", "mkv", "avi", "mov", "flac", "aac", "ogg", "webm", "m4a", "3gp")
    val imageExtensions = setOf("jpg", "jpeg", "png")

    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

        while (cursor.moveToNext()) {
            val mimeType = cursor.getString(mimeColumn)
            val name = cursor.getString(nameColumn) ?: continue
            val documentId = cursor.getString(idColumn)
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                folders += NamedDocument(name = name, uri = documentUri.toString())
            } else {
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext in mediaExtensions) {
                    files += NamedDocument(name = name, uri = documentUri.toString())
                }
            }
        }
    }

    // Find cover image for each folder
    val folderCovers = mutableMapOf<String, String?>()
    val sortedFolders = folders.sortedBy { it.name.lowercase() }
    for (folder in sortedFolders) {
        val cover = findFolderCover(context, Uri.parse(folder.uri), imageExtensions)
        folderCovers[folder.name] = cover
    }

    return FolderContents(
        folders = sortedFolders,
        files = files.sortedBy { it.name.lowercase() },
        folderCovers = folderCovers
    )
}

private fun findFolderCover(context: Context, folderUri: Uri, imageExtensions: Set<String>): String? {
    val resolver = context.contentResolver
    val (treeUri, targetDocumentId) = resolveFolderUri(folderUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, targetDocumentId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )

    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)

        while (cursor.moveToNext()) {
            val name = cursor.getString(nameColumn) ?: continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in imageExtensions) {
                val documentId = cursor.getString(idColumn)
                return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId).toString()
            }
        }
    }
    return null
}


private const val DEVICE_PREFS_NAME = "device_prefs"
private const val URL_HISTORY_KEY = "url_history"
private const val MAX_URL_HISTORY = 3

private fun loadUrlHistory(context: Context): List<String> {
    return context.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
        .getStringSet(URL_HISTORY_KEY, emptySet())
        ?.toList()
        ?.sorted()
        ?.take(MAX_URL_HISTORY)
        ?: emptyList()
}

private fun saveUrlHistory(context: Context, urls: List<String>) {
    context.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(URL_HISTORY_KEY, urls.take(MAX_URL_HISTORY).toSet())
        .apply()
}

private fun addUrlToHistory(context: Context, url: String) {
    val current = loadUrlHistory(context).toMutableList()
    current.remove(url)
    current.add(0, url)
    saveUrlHistory(context, current)
}
