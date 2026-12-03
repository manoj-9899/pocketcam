package com.example.pocketcam.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.data.model.AppThemeMode
import com.example.ui.theme.PocketCamTheme

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    val systemDark = isSystemInDarkTheme()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState())
            .testTag("settings_screen_root")
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "DEVICE CONFIGURATION",
            color = colors.inkSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Settings",
            color = colors.inkPrimary,
            fontSize = 27.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp
        )
        Text(
            text = "Appearance, camera defaults & local preferences",
            color = colors.inkSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 3.dp)
        )

        Spacer(modifier = Modifier.height(18.dp))

        // APPEARANCE Plate (Light default / Dark toggle)
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "APPEARANCE",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = when (prefs.themeMode) {
                            AppThemeMode.SYSTEM -> if (systemDark) "AUTO · DARK" else "AUTO · LIGHT"
                            AppThemeMode.LIGHT -> "LIGHT STUDIO"
                            AppThemeMode.DARK -> "DARK STUDIO"
                        },
                        color = colors.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Studio Theme",
                    color = colors.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Follow phone dark theme setting or force light / dark",
                    color = colors.inkSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.recessed)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ThemeModeRockerOption(
                        label = "System",
                        icon = Icons.Default.BrightnessAuto,
                        isSelected = prefs.themeMode == AppThemeMode.SYSTEM,
                        onClick = { viewModel.setThemeMode(AppThemeMode.SYSTEM) },
                        testTag = "theme_system_option",
                        modifier = Modifier.weight(1f)
                    )
                    ThemeModeRockerOption(
                        label = "Light",
                        icon = Icons.Default.LightMode,
                        isSelected = prefs.themeMode == AppThemeMode.LIGHT,
                        onClick = { viewModel.setThemeMode(AppThemeMode.LIGHT) },
                        testTag = "theme_light_option",
                        modifier = Modifier.weight(1f)
                    )
                    ThemeModeRockerOption(
                        label = "Dark",
                        icon = Icons.Default.DarkMode,
                        isSelected = prefs.themeMode == AppThemeMode.DARK,
                        onClick = { viewModel.setThemeMode(AppThemeMode.DARK) },
                        testTag = "theme_dark_option",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Grouped CAMERA HARDWARE Plate
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CAMERA HARDWARE",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.canvas)
                            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "HAL3 / V4L2",
                            color = colors.inkSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Default Startup Lens",
                    color = colors.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Physical sensor initialized on launch",
                    color = colors.inkSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.recessed)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    HardwareRockerOption(
                        label = "Rear",
                        isSelected = prefs.defaultLens == LensFacing.BACK,
                        onClick = { viewModel.setDefaultLens(LensFacing.BACK) }
                    )
                    HardwareRockerOption(
                        label = "Front",
                        isSelected = prefs.defaultLens == LensFacing.FRONT,
                        onClick = { viewModel.setDefaultLens(LensFacing.FRONT) }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Default Resolution",
                    color = colors.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "H.264 stream output dimensions",
                    color = colors.inkSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.recessed)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val common = listOf(
                        CameraResolution(1920, 1080),
                        CameraResolution(1280, 720),
                        CameraResolution(640, 480)
                    )
                    common.forEach { res ->
                        HardwareRockerOption(
                            label = res.shortLabel,
                            isSelected = prefs.preferredResolution.width == res.width &&
                                prefs.preferredResolution.height == res.height,
                            onClick = { viewModel.setPreferredResolution(res) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Frame-rate",
                    color = colors.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Target sensor capture cadence",
                    color = colors.inkSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.recessed)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val fpsList = listOf(FpsRange(60, 60), FpsRange(30, 30), FpsRange(24, 24))
                    fpsList.forEach { fps ->
                        HardwareRockerOption(
                            label = fps.shortLabel,
                            isSelected = prefs.preferredFps.max == fps.max,
                            onClick = { viewModel.setPreferredFps(fps) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Keep Screen Awake",
                            color = colors.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Prevent display sleep while streaming",
                            color = colors.inkSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Switch(
                        checked = prefs.keepScreenOn,
                        onCheckedChange = { viewModel.setKeepScreenOn(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.surface,
                            uncheckedTrackColor = colors.recessed,
                            uncheckedBorderColor = colors.border
                        ),
                        modifier = Modifier.testTag("keep_screen_on_switch")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // PRIVACY & TELEMETRY Plate
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "PRIVACY & TELEMETRY",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.emeraldContainer)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.emerald)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "LOCAL ONLY",
                            color = colors.emerald,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Zero Telemetry",
                    color = colors.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "All video processing stays strictly on-device and over local LAN or USB ADB. No analytics, crash reporters, or cloud relays are ever used.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // APP UPDATES Plate (GitHub Releases OTA)
        AppUpdatesPlate(
            updateState = uiState.updateState,
            onCheckForUpdates = { viewModel.checkForUpdates() },
            onDownloadAndInstall = { viewModel.downloadAndInstallUpdate(it) },
            onInstallDownloaded = { release, path -> viewModel.installDownloadedUpdate(release, path) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // SYSTEM INFO Plate
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SYSTEM INFO",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "READ-ONLY",
                        color = colors.inkTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                SystemSpecRow(label = "Version", value = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                SystemSpecRow(label = "Camera2 API", value = "Native Hardware")
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                SystemSpecRow(label = "H.264 MediaCodec", value = "AVC Surface Encoder")
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                SystemSpecRow(label = "Linux V4L2", value = "v4l2loopback bridge")
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun ThemeModeRockerOption(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (isSelected) colors.surface else Color.Transparent)
            .then(
                if (isSelected) Modifier.border(1.dp, colors.accent, RoundedCornerShape(7.dp)) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSelected) colors.accent else colors.inkSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = if (isSelected) colors.accent else colors.inkSecondary,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 1,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun HardwareRockerOption(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colors = PocketCamTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (isSelected) colors.surface else Color.Transparent)
            .then(
                if (isSelected) Modifier.border(1.dp, colors.accent, RoundedCornerShape(7.dp)) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isSelected) colors.accent else colors.inkSecondary,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun AppUpdatesPlate(
    updateState: AppUpdateUiState,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstall: (com.example.pocketcam.core.update.AppReleaseInfo) -> Unit,
    onInstallDownloaded: (com.example.pocketcam.core.update.AppReleaseInfo, String) -> Unit
) {
    val colors = PocketCamTheme.colors
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.border, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "APP UPDATES",
                    color = colors.inkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.canvas)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "GITHUB RELEASES",
                        color = colors.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Current build: v${BuildConfig.VERSION_NAME}",
                color = colors.inkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )

            val subtitleText = when (updateState) {
                AppUpdateUiState.Idle -> "Check GitHub Releases for newer signed builds"
                AppUpdateUiState.Checking -> "Checking github.com/manoj-9899/pocketcam..."
                is AppUpdateUiState.UpToDate -> "You are running the latest version (v${updateState.currentVersion})"
                is AppUpdateUiState.Available -> {
                    val mb = updateState.release.apkSizeBytes / (1024f * 1024f)
                    val sizeLabel = if (mb > 0f) String.format("%.1f MB", mb) else "APK"
                    "Update available: v${updateState.release.versionName} ($sizeLabel)"
                }
                is AppUpdateUiState.Downloading -> {
                    val pct = (updateState.progress * 100).toInt()
                    "Downloading v${updateState.release.versionName}... $pct%"
                }
                is AppUpdateUiState.ReadyToInstall -> "Installer opened for v${updateState.release.versionName}"
                is AppUpdateUiState.NeedsInstallPermission ->
                    "Allow 'Install unknown apps' for PocketCam, then tap Install Update"
                is AppUpdateUiState.Error -> updateState.message
            }

            Text(
                text = subtitleText,
                color = when (updateState) {
                    is AppUpdateUiState.Error -> colors.error
                    is AppUpdateUiState.Available -> colors.emerald
                    else -> colors.inkSecondary
                },
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 3.dp)
            )

            if (updateState is AppUpdateUiState.Downloading) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { updateState.progress },
                    color = colors.accent,
                    trackColor = colors.recessed,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (updateState is AppUpdateUiState.Available && updateState.release.releaseNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = updateState.release.releaseNotes.take(240),
                    color = colors.inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.canvas)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (updateState) {
                is AppUpdateUiState.Available -> {
                    Button(
                        onClick = { onDownloadAndInstall(updateState.release) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_update_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Download & Install v${updateState.release.versionName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
                is AppUpdateUiState.NeedsInstallPermission -> {
                    Button(
                        onClick = { onInstallDownloaded(updateState.release, updateState.apkPath) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Install Update v${updateState.release.versionName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
                is AppUpdateUiState.ReadyToInstall -> {
                    Button(
                        onClick = { onInstallDownloaded(updateState.release, updateState.apkPath) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Re-open Installer",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
                is AppUpdateUiState.Checking, is AppUpdateUiState.Downloading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (updateState is AppUpdateUiState.Checking) "CHECKING..." else "DOWNLOADING...",
                            color = colors.inkSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                else -> {
                    Button(
                        onClick = onCheckForUpdates,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_updates_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Check for Updates",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemSpecRow(
    label: String,
    value: String
) {
    val colors = PocketCamTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = colors.inkSecondary, fontSize = 13.sp)
        Text(
            text = value,
            color = colors.inkPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}
