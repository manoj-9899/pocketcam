package com.example.pocketcam.navigation

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.pocketcam.feature.about.AboutScreen
import com.example.pocketcam.feature.camera.CameraScreen
import com.example.pocketcam.feature.camera.CameraViewModel
import com.example.pocketcam.feature.connection.ConnectionScreen
import com.example.pocketcam.feature.connection.ConnectionViewModel
import com.example.pocketcam.feature.settings.SettingsScreen
import com.example.pocketcam.feature.settings.SettingsViewModel
import com.example.ui.theme.PocketCamTheme

sealed class Screen(
    val route: String,
    val title: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
    val testTag: String
) {
    data object Camera : Screen(
        route = "camera",
        title = "Camera",
        activeIcon = Icons.Filled.Videocam,
        inactiveIcon = Icons.Outlined.Videocam,
        testTag = "nav_camera_tab"
    )

    data object Connection : Screen(
        route = "connection",
        title = "Connect",
        activeIcon = Icons.Filled.CastConnected,
        inactiveIcon = Icons.Outlined.CastConnected,
        testTag = "nav_connection_tab"
    )

    data object Settings : Screen(
        route = "settings",
        title = "Settings",
        activeIcon = Icons.Filled.Tune,
        inactiveIcon = Icons.Outlined.Tune,
        testTag = "nav_settings_tab"
    )

    data object About : Screen(
        route = "about",
        title = "About",
        activeIcon = Icons.Filled.Info,
        inactiveIcon = Icons.Outlined.Info,
        testTag = "nav_about_tab"
    )
}

@Composable
fun PocketCamApp(
    cameraViewModel: CameraViewModel = viewModel(),
    settingsViewModel: SettingsViewModel = viewModel(),
    connectionViewModel: ConnectionViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    LaunchedEffect(cameraViewModel, connectionViewModel) {
        connectionViewModel.bindCameraViewModel(cameraViewModel)
    }

    val colors = PocketCamTheme.colors
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val pipelineStatus by connectionViewModel.status.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Camera.route

    val navigationItems = listOf(
        Screen.Camera,
        Screen.Connection,
        Screen.Settings,
        Screen.About
    )

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Surface(
                color = colors.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("main_navigation_bar")
            ) {
                Column(
                    modifier = Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    )
                ) {
                    HorizontalDivider(thickness = 1.dp, color = colors.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = if (isLandscape) 4.dp else 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        navigationItems.forEach { screen ->
                            val isSelected = currentRoute == screen.route
                            val interactionSource = remember { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) colors.accent else Color.Transparent)
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null
                                    ) {
                                        if (currentRoute != screen.route) {
                                            navController.navigate(screen.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    }
                                    .padding(vertical = if (isLandscape) 5.dp else 8.dp)
                                    .testTag(screen.testTag),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (isSelected) screen.activeIcon else screen.inactiveIcon,
                                    contentDescription = screen.title,
                                    tint = if (isSelected) colors.onAccent else colors.inkSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = screen.title,
                                    color = if (isSelected) colors.onAccent else colors.inkSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Camera.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Camera.route) {
                CameraScreen(
                    viewModel = cameraViewModel,
                    pipelineStatus = pipelineStatus,
                    onNavigateToSettings = {
                        navController.navigate(Screen.Settings.route)
                    }
                )
            }
            composable(Screen.Connection.route) {
                ConnectionScreen(
                    viewModel = connectionViewModel,
                    onCameraPermissionGranted = {
                        cameraViewModel.onPermissionResult(true)
                    }
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(viewModel = settingsViewModel)
            }
            composable(Screen.About.route) {
                AboutScreen()
            }
        }
    }
}
