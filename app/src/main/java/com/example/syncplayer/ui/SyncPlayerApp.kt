@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.syncplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.syncplayer.data.device.IntifaceDeviceRepository
import com.example.syncplayer.ui.screen.DeviceScreen
import com.example.syncplayer.ui.screen.PlayerScreen
import com.example.syncplayer.ui.screen.SettingsScreen
import com.example.syncplayer.ui.theme.SyncPlayerTheme

@Composable
fun SyncPlayerApp() {
    val deviceRepository = remember { IntifaceDeviceRepository() }

    SyncPlayerTheme {
        var currentRoute by remember { mutableStateOf(SyncPlayerRoute.Player.route) }
        val focusManager = LocalFocusManager.current

        LaunchedEffect(currentRoute) {
            focusManager.clearFocus()
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(getTitleForRoute(currentRoute)) }
                )
            },
            bottomBar = {
                BottomNavBar(
                    currentRoute = currentRoute,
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

private fun getTitleForRoute(route: String): String = when (route) {
    SyncPlayerRoute.Player.route -> "播放"
    SyncPlayerRoute.Device.route -> "连接"
    SyncPlayerRoute.Settings.route -> "设置"
    else -> "SyncPlayer"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomNavBar(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    NavigationBar {
        NavigationBarItem(
            icon = { PlayIcon(selected = currentRoute == SyncPlayerRoute.Player.route) },
            label = { Text("播放") },
            selected = currentRoute == SyncPlayerRoute.Player.route,
            onClick = { onNavigate(SyncPlayerRoute.Player.route) }
        )
        NavigationBarItem(
            icon = { ConnectIcon(selected = currentRoute == SyncPlayerRoute.Device.route) },
            label = { Text("连接") },
            selected = currentRoute == SyncPlayerRoute.Device.route,
            onClick = { onNavigate(SyncPlayerRoute.Device.route) }
        )
        NavigationBarItem(
            icon = { SettingsIcon(selected = currentRoute == SyncPlayerRoute.Settings.route) },
            label = { Text("设置") },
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
    Canvas(modifier = Modifier.size(24.dp)) {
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
private fun ConnectIcon(selected: Boolean) {
    val color = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Canvas(modifier = Modifier.size(24.dp)) {
        val left = Offset(size.width * 0.18f, size.height * 0.5f)
        val right = Offset(size.width * 0.82f, size.height * 0.5f)
        drawLine(
            color = color,
            start = left,
            end = right,
            strokeWidth = 2.8f,
            cap = StrokeCap.Round
        )
        drawCircle(color = color, radius = 4.2f, center = left)
        drawCircle(color = color, radius = 4.2f, center = right)
    }
}

@Composable
private fun SettingsIcon(selected: Boolean) {
    val color = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Canvas(modifier = Modifier.size(24.dp)) {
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
