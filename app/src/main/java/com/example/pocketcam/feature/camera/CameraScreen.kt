package com.example.pocketcam.feature.camera

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketcam.core.camera.AutoFitTextureView
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.CameraSessionStatus
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.ui.theme.DarkGraphiteBackground
import com.example.ui.theme.DeepCharcoalSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricCyanContainer
import com.example.ui.theme.StatusReady
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onPermissionResult(isGranted)
    }

    LaunchedEffect(Unit) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onPermissionResult(hasPermission)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGraphiteBackground)
            .testTag("camera_screen_root")
    ) {
        if (!uiState.isPermissionGranted) {
            CameraPermissionRequiredView(
                onRequestPermission = {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            )
        } else {
            // Live Camera Viewfinder with True Aspect Ratio and subtle letterbox
            CameraViewfinderView(
                resolution = uiState.currentResolution,
                onSurfaceAvailable = { surfaceTexture ->
                    viewModel.onSurfaceTextureAvailable(surfaceTexture)
                },
                onSurfaceDestroyed = {
                    viewModel.onSurfaceTextureDestroyed()
                },
                onTapToFocus = { normX, normY, screenX, screenY ->
                    viewModel.triggerTapToFocus(normX, normY, screenX, screenY)
                },
                onPinchZoom = { zoomDelta ->
                    val newZoom = (uiState.zoomRatio * zoomDelta).coerceIn(1.0f, uiState.maxZoomRatio)
                    viewModel.setZoom(newZoom)
                }
            )

            // Animated Tap-To-Focus Reticle
            uiState.tapReticlePosition?.let { pos ->
                FocusReticle(
                    x = pos.x,
                    y = pos.y,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Top Status & Controls Overlay (HUD)
            CameraTopHudOverlay(
                status = uiState.sessionStatus,
                activeLens = uiState.activeLens,
                resolution = uiState.currentResolution,
                fpsRange = uiState.currentFpsRange,
                onToggleLens = { viewModel.toggleCameraLens() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Right-side floating zoom slider (when visible or toggled)
            if (uiState.isZoomControlVisible && uiState.maxZoomRatio > 1.0f) {
                CameraZoomSliderOverlay(
                    currentZoom = uiState.zoomRatio,
                    maxZoom = uiState.maxZoomRatio,
                    onZoomChanged = { viewModel.setZoom(it) },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp)
                )
            }

            // Bottom Floating Quick Controls Pill Bar
            CameraBottomPillBar(
                resolution = uiState.currentResolution,
                fpsRange = uiState.currentFpsRange,
                focusMode = uiState.focusMode,
                zoomRatio = uiState.zoomRatio,
                isZoomVisible = uiState.isZoomControlVisible,
                onOpenResolutionSheet = { viewModel.toggleResolutionSheet(true) },
                onOpenFpsSheet = { viewModel.toggleFpsSheet(true) },
                onCycleFocusMode = { viewModel.cycleFocusMode() },
                onToggleZoom = { viewModel.toggleZoomControl() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            )

            // Camera error overlay if needed
            val status = uiState.sessionStatus
            if (status is CameraSessionStatus.Error) {
                CameraErrorOverlay(
                    message = status.message,
                    onRetry = { viewModel.retryCamera() },
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Resolution Selection Bottom Sheet
        if (uiState.isResolutionSheetOpen) {
            ResolutionBottomSheet(
                current = uiState.currentResolution,
                supported = uiState.supportedResolutions,
                onSelect = { viewModel.selectResolution(it) },
                onDismiss = { viewModel.toggleResolutionSheet(false) }
            )
        }

        // FPS Selection Bottom Sheet
        if (uiState.isFpsSheetOpen) {
            FpsBottomSheet(
                current = uiState.currentFpsRange,
                supported = uiState.supportedFpsRanges,
                onSelect = { viewModel.selectFps(it) },
                onDismiss = { viewModel.toggleFpsSheet(false) }
            )
        }
    }
}

@Composable
fun CameraViewfinderView(
    resolution: CameraResolution,
    onSurfaceAvailable: (SurfaceTexture) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onTapToFocus: (Float, Float, Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var viewWidth by remember { mutableStateOf(1) }
    var viewHeight by remember { mutableStateOf(1) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val normX = (offset.x / viewWidth).coerceIn(0f, 1f)
                    val normY = (offset.y / viewHeight).coerceIn(0f, 1f)
                    onTapToFocus(normX, normY, offset.x, offset.y)
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    onPinchZoom(zoom)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                AutoFitTextureView(ctx).apply {
                    setAspectRatio(resolution.width, resolution.height)
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            viewWidth = w
                            viewHeight = h
                            onSurfaceAvailable(st)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            viewWidth = w
                            viewHeight = h
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            onSurfaceDestroyed()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                }
            },
            update = { textureView ->
                textureView.setAspectRatio(resolution.width, resolution.height)
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("camera_viewfinder_texture")
        )
    }
}

@Composable
fun CameraTopHudOverlay(
    status: CameraSessionStatus,
    activeLens: LensFacing,
    resolution: CameraResolution,
    fpsRange: FpsRange,
    onToggleLens: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_led")
    val ledAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(DeepCharcoalSurface.copy(alpha = 0.85f))
            .border(1.dp, Color(0xFF2C3440), RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Status Badge Pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF14171E))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        when (status) {
                            is CameraSessionStatus.Active -> StatusReady.copy(alpha = ledAlpha)
                            is CameraSessionStatus.Starting -> Color(0xFFFFB300)
                            is CameraSessionStatus.Error -> Color(0xFFFF5252)
                            else -> Color(0xFF677385)
                        }
                    )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when (status) {
                    is CameraSessionStatus.Active -> "STANDALONE READY"
                    is CameraSessionStatus.Starting -> "INITIALIZING..."
                    is CameraSessionStatus.Error -> "SENSOR ERROR"
                    else -> "OFFLINE"
                },
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // Resolution & FPS Pill
        Text(
            text = "${resolution.shortLabel} • ${fpsRange.shortLabel}",
            color = ElectricCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        // Lens switch button
        FilledTonalButton(
            onClick = onToggleLens,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = Color(0xFF202632),
                contentColor = TextPrimary
            ),
            shape = RoundedCornerShape(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier
                .height(34.dp)
                .testTag("switch_lens_button")
        ) {
            Icon(
                imageVector = Icons.Default.Cameraswitch,
                contentDescription = "Switch Camera Lens",
                modifier = Modifier.size(16.dp),
                tint = ElectricCyan
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (activeLens == LensFacing.BACK) "REAR" else "FRONT",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
fun CameraBottomPillBar(
    resolution: CameraResolution,
    fpsRange: FpsRange,
    focusMode: FocusMode,
    zoomRatio: Float,
    isZoomVisible: Boolean,
    onOpenResolutionSheet: () -> Unit,
    onOpenFpsSheet: () -> Unit,
    onCycleFocusMode: () -> Unit,
    onToggleZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .border(1.dp, Color(0xFF333B47), RoundedCornerShape(28.dp)),
        color = DeepCharcoalSurface.copy(alpha = 0.88f),
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Resolution Button
            PillControlButton(
                icon = Icons.Default.HighQuality,
                label = resolution.shortLabel,
                isSelected = false,
                onClick = onOpenResolutionSheet,
                testTag = "resolution_pill_button"
            )

            // FPS Button
            PillControlButton(
                icon = Icons.Default.Speed,
                label = fpsRange.shortLabel,
                isSelected = false,
                onClick = onOpenFpsSheet,
                testTag = "fps_pill_button"
            )

            // Autofocus Button
            PillControlButton(
                icon = Icons.Default.CenterFocusStrong,
                label = when (focusMode) {
                    FocusMode.CONTINUOUS_VIDEO -> "AF-C"
                    FocusMode.AUTO -> "AF-A"
                    FocusMode.LOCKED -> "MF"
                },
                isSelected = focusMode != FocusMode.LOCKED,
                onClick = onCycleFocusMode,
                testTag = "focus_pill_button"
            )

            // Zoom Button
            PillControlButton(
                icon = Icons.Default.ZoomIn,
                label = String.format("%.1fx", zoomRatio),
                isSelected = isZoomVisible || zoomRatio > 1.0f,
                onClick = onToggleZoom,
                testTag = "zoom_pill_button"
            )
        }
    }
}

@Composable
fun PillControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (isSelected) ElectricCyanContainer else Color(0xFF1E242E))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isSelected) ElectricCyan else TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = if (isSelected) ElectricCyan else TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun CameraZoomSliderOverlay(
    currentZoom: Float,
    maxZoom: Float,
    onZoomChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, Color(0xFF333B47), RoundedCornerShape(20.dp)),
        color = DeepCharcoalSurface.copy(alpha = 0.9f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = String.format("%.1fx", currentZoom),
                color = ElectricCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Quick 1x / 2x jump pills
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ZoomQuickPill(label = "1x", isCurrent = currentZoom <= 1.05f) {
                    onZoomChanged(1.0f)
                }
                if (maxZoom >= 2.0f) {
                    ZoomQuickPill(label = "2x", isCurrent = currentZoom in 1.95f..2.05f) {
                        onZoomChanged(2.0f)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Slider(
                value = currentZoom,
                onValueChange = onZoomChanged,
                valueRange = 1.0f..maxZoom,
                colors = SliderDefaults.colors(
                    thumbColor = ElectricCyan,
                    activeTrackColor = ElectricCyan,
                    inactiveTrackColor = Color(0xFF2C3440)
                ),
                modifier = Modifier
                    .width(160.dp)
                    .testTag("zoom_slider")
            )
        }
    }
}

@Composable
fun ZoomQuickPill(
    label: String,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) ElectricCyan else Color(0xFF202632))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isCurrent) Color(0xFF00363D) else TextPrimary,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun FocusReticle(
    x: Float,
    y: Float,
    modifier: Modifier = Modifier
) {
    val reticleSize = remember { Animatable(100f) }
    val reticleAlpha = remember { Animatable(1f) }

    LaunchedEffect(x, y) {
        reticleSize.snapTo(120f)
        reticleAlpha.snapTo(1f)
        reticleSize.animateTo(70f, animationSpec = tween(280, easing = FastOutSlowInEasing))
        reticleAlpha.animateTo(0.2f, animationSpec = tween(900))
    }

    Canvas(modifier = modifier) {
        val currentSize = reticleSize.value
        val half = currentSize / 2f
        val strokeWidth = 2.dp.toPx()
        val cornerLength = 14.dp.toPx()
        val color = ElectricCyan.copy(alpha = reticleAlpha.value)

        // Top-Left corner
        drawLine(color, Offset(x - half, y - half), Offset(x - half + cornerLength, y - half), strokeWidth)
        drawLine(color, Offset(x - half, y - half), Offset(x - half, y - half + cornerLength), strokeWidth)

        // Top-Right corner
        drawLine(color, Offset(x + half, y - half), Offset(x + half - cornerLength, y - half), strokeWidth)
        drawLine(color, Offset(x + half, y - half), Offset(x + half, y - half + cornerLength), strokeWidth)

        // Bottom-Left corner
        drawLine(color, Offset(x - half, y + half), Offset(x - half + cornerLength, y + half), strokeWidth)
        drawLine(color, Offset(x - half, y + half), Offset(x - half, y + half - cornerLength), strokeWidth)

        // Bottom-Right corner
        drawLine(color, Offset(x + half, y + half), Offset(x + half - cornerLength, y + half), strokeWidth)
        drawLine(color, Offset(x + half, y + half), Offset(x + half, y + half - cornerLength), strokeWidth)

        // Center dot
        drawCircle(color, radius = 3.dp.toPx(), center = Offset(x, y))
    }
}

@Composable
fun CameraPermissionRequiredView(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, Color(0xFF333B47), RoundedCornerShape(24.dp)),
            color = DeepCharcoalSurface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(ElectricCyanContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Camera Permission",
                        tint = ElectricCyan,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Camera Permission Required",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "PocketCam uses native Camera2 hardware access to capture high-definition webcam footage for your Linux desktop computer. Camera access is never sent to the cloud.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = Color(0xFF00363D)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_camera_permission_button")
                ) {
                    Text(
                        text = "Grant Camera Permission",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
fun CameraErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .padding(24.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, Color(0xFFFF5252).copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
        color = DeepCharcoalSurface.copy(alpha = 0.95f),
        tonalElevation = 10.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Camera Error",
                tint = Color(0xFFFF5252),
                modifier = Modifier.size(36.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Camera Unavailable",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = message,
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = Color(0xFF00363D)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("retry_camera_button")
            ) {
                Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retry Camera", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolutionBottomSheet(
    current: CameraResolution,
    supported: List<CameraResolution>,
    onSelect: (CameraResolution) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = DeepCharcoalSurface
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "Supported Resolutions",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Text(
                text = "Extracted directly from device Camera2 characteristics",
                color = TextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.height(280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(supported) { res ->
                    val isSelected = res == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) ElectricCyanContainer else Color(0xFF1E232B))
                            .clickable { onSelect(res) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = res.label,
                                color = if (isSelected) ElectricCyan else TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Aspect Ratio: ${String.format("%.2f:1", res.aspectRatio)}",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = ElectricCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FpsBottomSheet(
    current: FpsRange,
    supported: List<FpsRange>,
    onSelect: (FpsRange) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = DeepCharcoalSurface
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "Supported Frame Rates",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Text(
                text = "Hardware AE target FPS ranges",
                color = TextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.height(220.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(supported) { fps ->
                    val isSelected = fps == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) ElectricCyanContainer else Color(0xFF1E232B))
                            .clickable { onSelect(fps) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = fps.label,
                            color = if (isSelected) ElectricCyan else TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = ElectricCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
