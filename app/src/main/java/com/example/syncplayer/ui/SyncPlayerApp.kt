@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.syncplayer.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.syncplayer.R
import com.example.syncplayer.SyncPlayerApplication
import com.example.syncplayer.data.device.IntifaceDeviceRepository
import com.example.syncplayer.ui.screen.DeviceScreen
import com.example.syncplayer.ui.screen.PlayerScreen
import com.example.syncplayer.ui.screen.SettingsScreen
import com.example.syncplayer.ui.screen.loadStrengthScale
import com.example.syncplayer.ui.screen.saveStrengthScale
import com.example.syncplayer.ui.theme.SyncPlayerTheme

@Composable
fun SyncPlayerApp() {
    val context = LocalContext.current
    val deviceRepository = remember {
        (context.applicationContext as SyncPlayerApplication).deviceRepository
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    SyncPlayerTheme {
        var currentRoute by remember { mutableStateOf(SyncPlayerRoute.Player.route) }
        var isPlayerSidebarVisible by remember { mutableStateOf(false) }
        var playerCanRefresh by remember { mutableStateOf(false) }
        var refreshSignal by remember { mutableIntStateOf(0) }
        var strengthScale by remember { mutableIntStateOf(loadStrengthScale(context)) }
        var connectionState by remember { mutableStateOf(IntifaceDeviceRepository.ConnectionState.Disconnected) }
        val focusManager = LocalFocusManager.current

        LaunchedEffect(Unit) {
            deviceRepository.connectionState.collect { state ->
                connectionState = state
            }
        }

        LaunchedEffect(currentRoute) {
            focusManager.clearFocus()
        }

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(titleForRoute(currentRoute)) },
                    navigationIcon = {
                        if (currentRoute == SyncPlayerRoute.Player.route) {
                            IconButton(
                                onClick = { isPlayerSidebarVisible = !isPlayerSidebarVisible }
                            ) {
                                Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.cd_toggle_sidebar))
                            }
                        }
                    },
                    actions = {
                        if (currentRoute == SyncPlayerRoute.Player.route) {
                            IconButton(
                                onClick = { refreshSignal++ },
                                enabled = playerCanRefresh
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_refresh_match))
                            }
                        }
                    }
                )
            },
            bottomBar = {
                BottomNavBar(
                    currentRoute = currentRoute,
                    connectionState = connectionState,
                    onNavigate = { route -> currentRoute = route }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
            ) {
                val isPlayer = currentRoute == SyncPlayerRoute.Player.route
                val isDevice = currentRoute == SyncPlayerRoute.Device.route
                val isSettings = currentRoute == SyncPlayerRoute.Settings.route

                // 播放页面 — 始终存在，切换时不销毁
                PlayerScreen(
                    deviceRepository = deviceRepository,
                    sidebarVisible = isPlayerSidebarVisible,
                    onSidebarToggle = { isPlayerSidebarVisible = it },
                    refreshSignal = refreshSignal,
                    onCanRefreshChange = { playerCanRefresh = it },
                    strengthScale = strengthScale,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isPlayer) 1f else 0f)
                        .zIndex(if (isPlayer) 1f else 0f)
                        .then(
                            if (!isPlayer) {
                                Modifier.pointerInput(Unit) { detectTapGestures { } }
                            } else Modifier
                        )
                )

                // 连接页面 — 始终存在
                DeviceScreen(
                    repository = deviceRepository,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isDevice) 1f else 0f)
                        .zIndex(if (isDevice) 1f else 0f)
                        .then(
                            if (!isDevice) {
                                Modifier.pointerInput(Unit) { detectTapGestures { } }
                            } else Modifier
                        )
                )

                // 设置页面 — 始终存在
                SettingsScreen(
                    strengthScale = strengthScale,
                    onStrengthScaleChange = { newScale ->
                        strengthScale = newScale
                        saveStrengthScale(context, newScale)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isSettings) 1f else 0f)
                        .zIndex(if (isSettings) 1f else 0f)
                        .then(
                            if (!isSettings) {
                                Modifier.pointerInput(Unit) { detectTapGestures { } }
                            } else Modifier
                        )
                )
            }
        }
    }
}

@Composable
private fun titleForRoute(route: String): String = when (route) {
    SyncPlayerRoute.Player.route -> stringResource(R.string.title_player)
    SyncPlayerRoute.Device.route -> stringResource(R.string.title_device)
    SyncPlayerRoute.Settings.route -> stringResource(R.string.title_settings)
    else -> stringResource(R.string.title_player)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomNavBar(
    currentRoute: String,
    connectionState: IntifaceDeviceRepository.ConnectionState,
    onNavigate: (String) -> Unit
) {
    NavigationBar {
        NavigationBarItem(
            icon = { PlayIcon(selected = currentRoute == SyncPlayerRoute.Player.route) },
            label = { Text(stringResource(R.string.nav_player)) },
            selected = currentRoute == SyncPlayerRoute.Player.route,
            onClick = { onNavigate(SyncPlayerRoute.Player.route) }
        )
        NavigationBarItem(
            icon = { ConnectIcon(
                selected = currentRoute == SyncPlayerRoute.Device.route,
                connectionState = connectionState
            ) },
            label = { Text(stringResource(R.string.nav_device)) },
            selected = currentRoute == SyncPlayerRoute.Device.route,
            onClick = { onNavigate(SyncPlayerRoute.Device.route) }
        )
        NavigationBarItem(
            icon = { SettingsIcon(selected = currentRoute == SyncPlayerRoute.Settings.route) },
            label = { Text(stringResource(R.string.nav_settings)) },
            selected = currentRoute == SyncPlayerRoute.Settings.route,
            onClick = { onNavigate(SyncPlayerRoute.Settings.route) }
        )
    }
}

@Composable
private fun PlayIcon(selected: Boolean) {
    val color = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Canvas(modifier = Modifier.size(28.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.15f)
            lineTo(size.width * 0.22f, size.height * 0.85f)
            lineTo(size.width * 0.88f, size.height * 0.5f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
private fun ConnectIcon(
    selected: Boolean,
    connectionState: IntifaceDeviceRepository.ConnectionState = IntifaceDeviceRepository.ConnectionState.Disconnected
) {
    val baseColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusColor = when (connectionState) {
        IntifaceDeviceRepository.ConnectionState.Connected -> Color(0xFF4CAF50)   // green
        IntifaceDeviceRepository.ConnectionState.Connecting -> Color(0xFFFFA000) // amber
        IntifaceDeviceRepository.ConnectionState.Error -> Color(0xFFE53935)      // red
        IntifaceDeviceRepository.ConnectionState.Disconnected -> baseColor
    }
    val color = if (connectionState == IntifaceDeviceRepository.ConnectionState.Disconnected) baseColor else statusColor
    Canvas(modifier = Modifier.size(28.dp)) {
        val left = Offset(size.width * 0.18f, size.height * 0.5f)
        val right = Offset(size.width * 0.82f, size.height * 0.5f)
        val isConnected = connectionState == IntifaceDeviceRepository.ConnectionState.Connected
        val isError = connectionState == IntifaceDeviceRepository.ConnectionState.Error
        val isConnecting = connectionState == IntifaceDeviceRepository.ConnectionState.Connecting

        if (isError) {
            // X mark for error
            val stroke = 2.8f
            drawLine(color = color, start = Offset(size.width * 0.25f, size.height * 0.25f), end = Offset(size.width * 0.75f, size.height * 0.75f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color = color, start = Offset(size.width * 0.75f, size.height * 0.25f), end = Offset(size.width * 0.25f, size.height * 0.75f), strokeWidth = stroke, cap = StrokeCap.Round)
        } else {
            // Line between dots
            if (isConnecting) {
                // Dashed line for connecting
                val dashLength = 4f
                val gapLength = 3f
                val dx = right.x - left.x
                val dy = right.y - left.y
                val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                val steps = (len / (dashLength + gapLength)).toInt()
                for (i in 0 until steps) {
                    val startRatio = i * (dashLength + gapLength) / len
                    val endRatio = kotlin.math.min((i * (dashLength + gapLength) + dashLength) / len, 1f)
                    val start = Offset(left.x + dx * startRatio, left.y + dy * startRatio)
                    val end = Offset(left.x + dx * endRatio, left.y + dy * endRatio)
                    drawLine(color = color, start = start, end = end, strokeWidth = 2.8f, cap = StrokeCap.Round)
                }
            } else {
                // Solid or broken line
                drawLine(
                    color = color,
                    start = left,
                    end = right,
                    strokeWidth = if (isConnected) 3.2f else 2.8f,
                    cap = StrokeCap.Round
                )
            }
            // Dots
            drawCircle(color = color, radius = if (isConnected) 5.0f else 4.2f, center = left)
            drawCircle(color = color, radius = if (isConnected) 5.0f else 4.2f, center = right)
        }
    }
}

@Composable
private fun SettingsIcon(selected: Boolean) {
    val color = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Canvas(modifier = Modifier.size(28.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outerRadius = size.width * 0.40f
        val innerRadius = size.width * 0.26f
        val teeth = 6

        val path = Path().apply {
            for (i in 0 until teeth * 2) {
                val angle = Math.toRadians((i * 30.0 - 90.0))
                val r = if (i % 2 == 0) outerRadius else innerRadius
                val x = center.x + kotlin.math.cos(angle).toFloat() * r
                val y = center.y + kotlin.math.sin(angle).toFloat() * r
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.2f))
        drawCircle(color = color, radius = 2.8f, center = center)
    }
}

private sealed class SyncPlayerRoute(val route: String) {
    data object Device : SyncPlayerRoute("device")
    data object Player : SyncPlayerRoute("player")
    data object Settings : SyncPlayerRoute("settings")
}
