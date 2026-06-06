@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.syncplayer.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.syncplayer.ui.screen.BrowserScreen
import com.example.syncplayer.ui.screen.DeviceScreen
import com.example.syncplayer.ui.screen.PlayerScreen
import com.example.syncplayer.ui.screen.SettingsScreen
import com.example.syncplayer.ui.screen.SmbConfigScreen
import com.example.syncplayer.ui.theme.SyncPlayerTheme

@Composable
fun SyncPlayerApp() {
    SyncPlayerTheme {
        val navController = rememberNavController()
        val currentBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = currentBackStackEntry?.destination?.route
            ?: SyncPlayerRoute.Player.route

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(getTitleForRoute(currentRoute)) }
                )
            },
            bottomBar = {
                BottomNavBar(
                    currentRoute = currentRoute,
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.startDestinationId) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = SyncPlayerRoute.Player.route,
                modifier = Modifier.padding(padding)
            ) {
                composable(SyncPlayerRoute.Player.route) {
                    PlayerScreen()
                }
                composable(SyncPlayerRoute.Device.route) {
                    DeviceScreen()
                }
                composable(SyncPlayerRoute.Settings.route) {
                    SettingsScreen()
                }
                composable(SyncPlayerRoute.SmbConfig.route) {
                    SmbConfigScreen(
                        onBrowse = { navController.navigate(SyncPlayerRoute.Browser.route) },
                        onDevice = { navController.navigate(SyncPlayerRoute.Device.route) },
                        onSettings = { navController.navigate(SyncPlayerRoute.Settings.route) }
                    )
                }
                composable(SyncPlayerRoute.Browser.route) {
                    BrowserScreen(
                        onPlay = { navController.navigate(SyncPlayerRoute.Player.route) },
                        onDevice = { navController.navigate(SyncPlayerRoute.Device.route) },
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

private fun getTitleForRoute(route: String): String = when (route) {
    SyncPlayerRoute.Player.route -> "播放"
    SyncPlayerRoute.Device.route -> "连接"
    SyncPlayerRoute.Settings.route -> "设置"
    SyncPlayerRoute.SmbConfig.route -> "SMB 连接"
    SyncPlayerRoute.Browser.route -> "SMB 浏览"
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
    data object SmbConfig : SyncPlayerRoute("smb-config")
    data object Browser : SyncPlayerRoute("browser")
    data object Device : SyncPlayerRoute("device")
    data object Player : SyncPlayerRoute("player")
    data object Settings : SyncPlayerRoute("settings")
}
