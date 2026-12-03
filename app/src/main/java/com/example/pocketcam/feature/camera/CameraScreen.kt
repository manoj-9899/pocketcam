package com.example.pocketcam.feature.camera

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.pocketcam.core.streaming.ConnectionPipelineStatus
import com.example.ui.theme.PocketCamTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onNavigateToSettings: () -> Unit,
    pipelineStatus: ConnectionPipelineStatus = ConnectionPipelineStatus.StandaloneReady,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
            .background(colors.canvas)
            .testTag("camera_screen_root")
    ) {
        if (!uiState.isPermissionGranted) {
            CameraPermissionRequiredView(
                onRequestPermission = {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                CameraTopHudOverlay(
                    status = uiState.sessionStatus,
                    pipelineStatus = pipelineStatus,
                    activeLens = uiState.activeLens,
                    resolution = uiState.currentResolution,
                    fpsRange = uiState.currentFpsRange,
                    onToggleLens = { viewModel.toggleCameraLens() },
                    modifier = Modifier.fillMaxWidth()
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(colors.viewfinderBackground)
                        .clipToBounds()
                ) {
                    CameraViewfinderView(
                        resolution = uiState.currentResolution,
                        sensorOrientation = uiState.activeCamera?.sensorOrientation ?: 90,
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

                    uiState.tapReticlePosition?.let { pos ->
                        FocusReticle(
                            x = pos.x,
                            y = pos.y,
                            reticleColor = colors.reticle,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (uiState.isZoomControlVisible && uiState.maxZoomRatio > 1.0f) {
                        CameraZoomSliderOverlay(
                            currentZoom = uiState.zoomRatio,
                            maxZoom = uiState.maxZoomRatio,
                            onZoomChanged = { viewModel.setZoom(it) },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 14.dp)
                        )
                    }

                    val status = uiState.sessionStatus
                    if (status is CameraSessionStatus.Error) {
                        CameraErrorOverlay(
                            message = status.message,
                            onRetry = { viewModel.retryCamera() },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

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
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (uiState.isResolutionSheetOpen) {
            ResolutionBottomSheet(
                current = uiState.currentResolution,
                supported = uiState.supportedResolutions,
                onSelect = { viewModel.selectResolution(it) },
                onDismiss = { viewModel.toggleResolutionSheet(false) }
            )
        }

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
    sensorOrientation: Int,
    onSurfaceAvailable: (SurfaceTexture) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onTapToFocus: (Float, Float, Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var viewWidth by remember { mutableStateOf(1) }
    var viewHeight by remember { mutableStateOf(1) }
    val orientation = LocalConfiguration.current.orientation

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
                    setAspectRatio(resolution.width, resolution.height, sensorOrientation)
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            viewWidth = w
                            viewHeight = h
                            configureTransform(w, h)
                            onSurfaceAvailable(st)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            viewWidth = w
                            viewHeight = h
                            configureTransform(w, h)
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
                // Trigger re-transform when Compose configuration orientation changes
                @Suppress("UNUSED_EXPRESSION")
                orientation
                textureView.setAspectRatio(resolution.width, resolution.height, sensorOrientation)
                val w = if (textureView.width > 0) textureView.width else viewWidth
                val h = if (textureView.height > 0) textureView.height else viewHeight
                textureView.configureTransform(w, h)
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
    pipelineStatus: ConnectionPipelineStatus = ConnectionPipelineStatus.StandaloneReady,
    activeLens: LensFacing,
    resolution: CameraResolution,
    fpsRange: FpsRange,
    onToggleLens: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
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

    Surface(
        color = colors.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = if (isLandscape) 6.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.canvas)
                            .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        pipelineStatus is ConnectionPipelineStatus.Streaming ->
                                            colors.signal.copy(alpha = ledAlpha)
                                        pipelineStatus is ConnectionPipelineStatus.Searching -> colors.amber
                                        status is CameraSessionStatus.Active -> colors.emerald.copy(alpha = ledAlpha)
                                        status is CameraSessionStatus.Starting -> colors.amber
                                        status is CameraSessionStatus.Error -> colors.error
                                        else -> colors.inkTertiary
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                pipelineStatus is ConnectionPipelineStatus.Streaming -> "LIVE STREAM"
                                pipelineStatus is ConnectionPipelineStatus.Searching -> "CONNECTING"
                                status is CameraSessionStatus.Active -> "READY"
                                status is CameraSessionStatus.Starting -> "STARTING"
                                status is CameraSessionStatus.Error -> "ERROR"
                                else -> "OFFLINE"
                            },
                            color = colors.inkPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    Text(
                        text = "${resolution.shortLabel} • ${fpsRange.shortLabel}",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.recessed)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleLens)
                        .padding(3.dp)
                        .testTag("switch_lens_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LensRockerSegment(
                        label = "Rear",
                        selected = activeLens == LensFacing.BACK
                    )
                    LensRockerSegment(
                        label = "Front",
                        selected = activeLens == LensFacing.FRONT
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = colors.border)
        }
    }
}

@Composable
private fun LensRockerSegment(
    label: String,
    selected: Boolean
) {
    val colors = PocketCamTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) colors.surface else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, colors.border, RoundedCornerShape(7.dp)) else Modifier
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) colors.inkPrimary else colors.inkSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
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
    val colors = PocketCamTheme.colors
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Surface(
        modifier = modifier,
        color = colors.surface
    ) {
        Column(
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            )
        ) {
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isLandscape) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudioReadoutCell(
                    label = "RES",
                    value = resolution.shortLabel,
                    valueColor = colors.inkPrimary,
                    onClick = onOpenResolutionSheet,
                    testTag = "resolution_pill_button",
                    modifier = Modifier.weight(1f)
                )
                DockDivider()
                StudioReadoutCell(
                    label = "FPS",
                    value = fpsRange.shortLabel,
                    valueColor = colors.inkPrimary,
                    onClick = onOpenFpsSheet,
                    testTag = "fps_pill_button",
                    modifier = Modifier.weight(1f)
                )
                DockDivider()
                StudioReadoutCell(
                    label = "FOCUS",
                    value = when (focusMode) {
                        FocusMode.CONTINUOUS_VIDEO -> "AF-C"
                        FocusMode.AUTO -> "AF-A"
                        FocusMode.LOCKED -> "MF"
                    },
                    valueColor = if (focusMode != FocusMode.LOCKED) colors.accent else colors.signal,
                    onClick = onCycleFocusMode,
                    testTag = "focus_pill_button",
                    modifier = Modifier.weight(1f)
                )
                DockDivider()
                StudioReadoutCell(
                    label = "ZOOM",
                    value = String.format(Locale.US, "%.1fx", zoomRatio),
                    valueColor = if (isZoomVisible || zoomRatio > 1.0f) colors.accent else colors.inkPrimary,
                    onClick = onToggleZoom,
                    testTag = "zoom_pill_button",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DockDivider() {
    val colors = PocketCamTheme.colors
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(colors.border)
    )
}

@Composable
fun StudioReadoutCell(
    label: String,
    value: String,
    valueColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = colors.inkTertiary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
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
    val colors = PocketCamTheme.colors
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, colors.border, RoundedCornerShape(18.dp)),
        color = colors.surface.copy(alpha = 0.94f),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = String.format(Locale.US, "%.1fx", currentZoom),
                color = colors.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(8.dp))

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
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.recessed
                ),
                modifier = Modifier
                    .width(150.dp)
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
    val colors = PocketCamTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isCurrent) colors.accent else colors.recessed)
            .border(
                1.dp,
                if (isCurrent) colors.accent else colors.border,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isCurrent) colors.onAccent else colors.inkPrimary,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun FocusReticle(
    x: Float,
    y: Float,
    reticleColor: Color = Color(0xFF2DD4BF),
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
        val color = reticleColor.copy(alpha = reticleAlpha.value)

        drawLine(color, Offset(x - half, y - half), Offset(x - half + cornerLength, y - half), strokeWidth)
        drawLine(color, Offset(x - half, y - half), Offset(x - half, y - half + cornerLength), strokeWidth)

        drawLine(color, Offset(x + half, y - half), Offset(x + half - cornerLength, y - half), strokeWidth)
        drawLine(color, Offset(x + half, y - half), Offset(x + half, y - half + cornerLength), strokeWidth)

        drawLine(color, Offset(x - half, y + half), Offset(x - half + cornerLength, y + half), strokeWidth)
        drawLine(color, Offset(x - half, y + half), Offset(x - half, y + half - cornerLength), strokeWidth)

        drawLine(color, Offset(x + half, y + half), Offset(x + half - cornerLength, y + half), strokeWidth)
        drawLine(color, Offset(x + half, y + half), Offset(x + half, y + half - cornerLength), strokeWidth)

        drawCircle(color, radius = 3.dp.toPx(), center = Offset(x, y))
    }
}

@Composable
fun CameraPermissionRequiredView(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, colors.border, RoundedCornerShape(20.dp)),
            color = colors.surface
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.accentContainer)
                        .border(1.dp, colors.accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Camera Permission",
                        tint = colors.accent,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Camera Permission Required",
                    color = colors.inkPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "PocketCam uses native Camera2 hardware access to stream video locally to your Linux computer. Video never leaves your network.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_camera_permission_button")
                ) {
                    Text(
                        text = "Grant Camera Permission",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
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
    val colors = PocketCamTheme.colors
    Surface(
        modifier = modifier
            .padding(24.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, colors.errorBorder, RoundedCornerShape(18.dp)),
        color = colors.surface,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Camera Error",
                tint = colors.signal,
                modifier = Modifier.size(32.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Camera Unavailable",
                color = colors.inkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = message,
                color = colors.inkSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("retry_camera_button")
            ) {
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
    val colors = PocketCamTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.surface
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "Output Resolution",
                color = colors.inkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Text(
                text = "Select hardware capture & H.264 stream size",
                color = colors.inkSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.height(220.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(supported) { res ->
                    val isSelected = res == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.accentContainer else colors.canvas)
                            .border(
                                1.dp,
                                if (isSelected) colors.accent else colors.border,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelect(res) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = res.label,
                                color = if (isSelected) colors.accent else colors.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = String.format(Locale.US, "Aspect Ratio %.2f:1", res.aspectRatio),
                                color = colors.inkSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = colors.accent,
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
    val colors = PocketCamTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.surface
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
        ) {
            Text(
                text = "Frame Rate",
                color = colors.inkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Text(
                text = "Hardware AE target cadence",
                color = colors.inkSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.height(200.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(supported) { fps ->
                    val isSelected = fps == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.accentContainer else colors.canvas)
                            .border(
                                1.dp,
                                if (isSelected) colors.accent else colors.border,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelect(fps) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = fps.label,
                            color = if (isSelected) colors.accent else colors.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = colors.accent,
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
