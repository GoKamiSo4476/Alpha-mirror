package com.example.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.MonitorScreen
import com.example.ui.screens.StabilityScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberDim
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.MonitorViewModel

object Routes {
    const val MONITOR = "monitor"
    const val CONNECT = "connect"
    const val TOOLS = "tools"
    const val STABILITY = "stability"
}

private data class NavDestination(
    val route: String,
    val label: String,
    val iconSelected: ImageVector,
    val iconUnselected: ImageVector,
    val testTag: String,
)

private val destinations = listOf(
    NavDestination(Routes.MONITOR, "Giám sát", Icons.Filled.Monitor, Icons.Outlined.Monitor, "nav_monitor"),
    NavDestination(Routes.CONNECT, "Kết nối", Icons.Filled.Wifi, Icons.Outlined.Wifi, "nav_connect"),
    NavDestination(Routes.TOOLS, "Màu & LUT", Icons.Filled.ColorLens, Icons.Outlined.ColorLens, "nav_tools"),
    NavDestination(Routes.STABILITY, "Ổn định", Icons.Filled.Shield, Icons.Outlined.Shield, "nav_stability"),
)

@Composable
fun CineLinkApp(
    viewModel: MonitorViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val snapshots by viewModel.snapshots.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.MONITOR

    val view = LocalView.current
    val hideChrome = currentRoute == Routes.MONITOR && state.isUiHidden

    DisposableEffect(state.stability.keepScreenOn, hideChrome, view) {
        val window = (view.context as? Activity)?.window
        if (state.stability.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (window != null) {
            val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideChrome) {
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                androidx.core.view.WindowCompat.getInsetsController(window, view)
                    .show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBlack,
            contentWindowInsets = if (hideChrome) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = ElevatedSurface,
                        contentColor = TextPrimary,
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !hideChrome) {
                    NavigationBar(
                        containerColor = GraphiteSurface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.iconSelected else dest.iconUnselected,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CinemaAmber,
                                    selectedTextColor = CinemaAmber,
                                    indicatorColor = CinemaAmberDim,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                ),
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail && !hideChrome) {
                    NavigationRail(
                        containerColor = GraphiteSurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.iconSelected else dest.iconUnselected,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CinemaAmber,
                                    selectedTextColor = CinemaAmber,
                                    indicatorColor = CinemaAmberDim,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                ),
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.MONITOR,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                ) {
                    composable(Routes.MONITOR) {
                        MonitorScreen(
                            state = state,
                            viewModel = viewModel,
                            onNavigateToConnect = { navigateTo(Routes.CONNECT) },
                        )
                    }
                    composable(Routes.CONNECT) {
                        ConnectScreen(
                            state = state,
                            profiles = profiles,
                            viewModel = viewModel,
                            onConnectedToMonitor = { navigateTo(Routes.MONITOR) },
                        )
                    }
                    composable(Routes.TOOLS) {
                        ToolsScreen(
                            state = state,
                            snapshots = snapshots,
                            viewModel = viewModel,
                            onJumpToMonitor = { navigateTo(Routes.MONITOR) },
                        )
                    }
                    composable(Routes.STABILITY) {
                        StabilityScreen(
                            state = state,
                            logs = logs,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }
    }
}
