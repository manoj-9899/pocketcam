package com.example.pocketcam.feature.connection

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketcam.core.streaming.ConnectionPipelineStatus
import com.example.pocketcam.core.streaming.DesktopHostDevice
import com.example.pocketcam.core.streaming.TransportProtocol
import com.example.ui.theme.PocketCamTheme
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

@Composable
fun ConnectionScreen(
    viewModel: ConnectionViewModel = viewModel(),
    onCameraPermissionGranted: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val discoveredHosts by viewModel.discoveredHosts.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var hostAddressInput by remember { mutableStateOf("") }
    var isQrScannerOpen by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onCameraPermissionGranted()
            pendingAction?.invoke()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Camera permission is required before streaming video.")
            }
        }
        pendingAction = null
    }

    fun runWithCameraPermission(action: () -> Unit) {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            action()
        } else {
            pendingAction = action
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun copyCommand(label: String, command: String) {
        clipboard.setText(AnnotatedString(command))
        coroutineScope.launch {
            snackbarHostState.showSnackbar("Copied $label command")
        }
    }

    DisposableEffect(Unit) {
        viewModel.startDiscovery()
        onDispose {
            viewModel.stopDiscovery()
        }
    }

    val localIp = remember {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces().toList()
            interfaces.flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress ?: "127.0.0.1"
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    val isStreaming = status is ConnectionPipelineStatus.Streaming || status is ConnectionPipelineStatus.Searching

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = colors.canvas,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
                .testTag("connection_screen_root")
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "LINUX V4L2 BRIDGE",
                color = colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Desktop Connection",
                color = colors.inkPrimary,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = "Zero-telemetry H.264 stream over LAN or USB",
                color = colors.inkSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 3.dp)
            )

            Spacer(modifier = Modifier.height(18.dp))

            ConnectionTelemetryCard(
                status = status,
                onDisconnect = { viewModel.disconnect() }
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.recessed)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(4.dp)
            ) {
                TransportRockerButton(
                    label = "Wi-Fi (LAN)",
                    icon = Icons.Default.Wifi,
                    selected = selectedTab == 0,
                    onClick = {
                        selectedTab = 0
                        viewModel.selectProtocol(TransportProtocol.WIFI_WEBRTC)
                    },
                    testTag = "wifi_tab",
                    modifier = Modifier.weight(1f)
                )
                TransportRockerButton(
                    label = "USB (ADB)",
                    icon = Icons.Default.Cable,
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        viewModel.selectProtocol(TransportProtocol.USB_ADB)
                    },
                    testTag = "usb_tab",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (selectedTab == 0) {
                WifiConnectionSection(
                    localIp = localIp,
                    isScanning = isScanning,
                    discoveredHosts = discoveredHosts,
                    hostAddressInput = hostAddressInput,
                    isStreaming = isStreaming,
                    onHostAddressChange = { hostAddressInput = it },
                    onHostSelected = { host ->
                        hostAddressInput = "${host.ipAddress}:${host.port}"
                        runWithCameraPermission {
                            viewModel.connectHost(host)
                        }
                    },
                    onPairClicked = {
                        if (isStreaming) {
                            viewModel.disconnect()
                        } else if (hostAddressInput.isBlank()) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Enter your Linux laptop IP (e.g. 10.228.253.30:8080) or tap a discovered computer.")
                            }
                        } else {
                            runWithCameraPermission {
                                viewModel.connectWifi(hostAddressInput)
                            }
                        }
                    },
                    onScanQrClicked = {
                        if (isStreaming) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Stop active stream before scanning a new QR.")
                            }
                        } else {
                            runWithCameraPermission {
                                isQrScannerOpen = true
                            }
                        }
                    },
                    onCopyLinuxCommand = { cmd -> copyCommand("Linux setup", cmd) }
                )
            } else {
                UsbConnectionSection(
                    isStreaming = isStreaming,
                    onConnectUsb = {
                        if (isStreaming) {
                            viewModel.disconnect()
                        } else {
                            runWithCameraPermission {
                                viewModel.connectUsb()
                            }
                        }
                    },
                    onCopyCommand = { label, cmd -> copyCommand(label, cmd) }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (isQrScannerOpen) {
        QrScannerDialog(
            onEndpointScanned = { endpoint ->
                isQrScannerOpen = false
                hostAddressInput = endpoint.hostAndPort
                viewModel.connectWifi(endpoint.hostAndPort)
            },
            onDismiss = { isQrScannerOpen = false }
        )
    }
}

@Composable
private fun TransportRockerButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.surface else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, colors.border, RoundedCornerShape(10.dp)) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.inkSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = if (selected) colors.inkPrimary else colors.inkSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun ConnectionTelemetryCard(
    status: ConnectionPipelineStatus,
    onDisconnect: () -> Unit
) {
    val colors = PocketCamTheme.colors
    val borderColor = when (status) {
        is ConnectionPipelineStatus.Error -> colors.errorBorder
        is ConnectionPipelineStatus.Searching -> colors.accent.copy(alpha = 0.5f)
        else -> colors.border
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
        color = colors.surface
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            when (status) {
                is ConnectionPipelineStatus.Streaming -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.canvas)
                                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.signal)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "STREAMING LIVE",
                                color = colors.inkPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.canvas)
                                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${status.height}p • ${status.fps} FPS",
                                color = colors.inkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(colors.canvas)
                                    .border(1.dp, colors.border, RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Computer,
                                    contentDescription = null,
                                    tint = colors.inkPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "${status.host.hostname}:${status.host.port}",
                                    color = colors.inkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "v4l2loopback • /dev/video20",
                                    color = colors.inkSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.emeraldContainer)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(colors.emerald)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "READY",
                                color = colors.emerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val mbSent = status.bytesSent / (1024.0 * 1024.0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TelemetryStatBox(
                            label = "TRANSFERRED",
                            value = String.format(Locale.US, "%.1f MB", mbSent),
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatBox(
                            label = "LATENCY",
                            value = "${status.latencyMs} ms",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .clickable(onClick = onDisconnect)
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(colors.signal)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Stop Streaming",
                            color = colors.signal,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                is ConnectionPipelineStatus.Searching -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ESTABLISHING STREAM",
                                color = colors.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = status.message,
                                color = colors.inkPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.signalContainer)
                            .clickable(onClick = onDisconnect)
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Cancel",
                            color = colors.signal,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                is ConnectionPipelineStatus.Error -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.errorContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = colors.errorText,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "CONNECTION FAILED",
                                color = colors.errorText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = status.message,
                                color = colors.inkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.accentContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sensors,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "STANDBY • READY",
                                color = colors.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "Open PocketCam Studio on Linux (or run pocketcam), then scan QR or connect below.",
                                color = colors.inkSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.canvas)
            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(
            text = label,
            color = colors.inkTertiary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            color = colors.inkPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun WifiConnectionSection(
    localIp: String,
    isScanning: Boolean,
    discoveredHosts: List<DesktopHostDevice>,
    hostAddressInput: String,
    isStreaming: Boolean,
    onHostAddressChange: (String) -> Unit,
    onHostSelected: (DesktopHostDevice) -> Unit,
    onPairClicked: () -> Unit,
    onScanQrClicked: () -> Unit,
    onCopyLinuxCommand: (String) -> Unit
) {
    val colors = PocketCamTheme.colors
    Column {
        Button(
            onClick = onScanQrClicked,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = colors.onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("scan_qr_button")
        ) {
            Icon(
                imageVector = Icons.Default.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Scan Laptop QR Code",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.emerald)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "PHONE IP",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Text(
                    text = localIp,
                    color = colors.inkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "NEARBY LINUX COMPUTERS",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = if (isScanning) "mDNS • Scanning" else "mDNS",
                        color = colors.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (discoveredHosts.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.canvas)
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Sensors,
                                contentDescription = null,
                                tint = colors.inkTertiary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "No active desktop daemon detected",
                                color = colors.inkSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Run pocketcam_desktop.py on Linux to advertise",
                                color = colors.inkTertiary,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                } else {
                    Column {
                        discoveredHosts.forEachIndexed { index, host ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onHostSelected(host) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Computer,
                                        contentDescription = null,
                                        tint = colors.inkSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = host.hostname,
                                            color = colors.inkPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = "${host.ipAddress}:${host.port}",
                                            color = colors.inkTertiary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.surface)
                                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "Connect",
                                        color = colors.inkPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            if (index < discoveredHosts.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = colors.border)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "MANUAL HOST PAIRING",
                    color = colors.inkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = hostAddressInput,
                    onValueChange = onHostAddressChange,
                    placeholder = {
                        Text(
                            "10.228.253.30:8080",
                            color = colors.inkTertiary,
                            fontFamily = FontFamily.Monospace
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.canvas,
                        unfocusedContainerColor = colors.canvas,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.inkPrimary,
                        unfocusedTextColor = colors.inkPrimary,
                        cursorColor = colors.accent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("host_address_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onPairClicked,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isStreaming) colors.signalContainer else colors.accent,
                        contentColor = if (isStreaming) colors.signal else colors.onAccent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("test_pairing_button")
                ) {
                    if (!isStreaming) {
                        Icon(
                            imageVector = Icons.Default.CastConnected,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isStreaming) "Disconnect" else "Connect & Stream",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val cmd = "sudo modprobe v4l2loopback devices=1 video_nr=20 card_label=\"PocketCam\" exclusive_caps=1 && python3 desktop/pocketcam_desktop.py"
        TerminalCopyCard(
            command = cmd,
            onCopy = { onCopyLinuxCommand(cmd) }
        )
    }
}

@Composable
fun UsbConnectionSection(
    isStreaming: Boolean,
    onConnectUsb: () -> Unit,
    onCopyCommand: (String, String) -> Unit
) {
    val colors = PocketCamTheme.colors
    val usbCmd = "adb reverse tcp:8080 tcp:8080 && python3 desktop/pocketcam_desktop.py --usb"
    val v4l2Cmd = "sudo modprobe v4l2loopback devices=1 video_nr=20 card_label=\"PocketCam\" exclusive_caps=1"

    Column {
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "ZERO-LATENCY USB MODE",
                    color = colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Connect via USB cable with USB Debugging enabled, run the companion script with --usb, and tap connect below.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                TerminalCopyCard(
                    command = usbCmd,
                    onCopy = { onCopyCommand("USB", usbCmd) },
                    recessed = true
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onConnectUsb,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isStreaming) colors.signalContainer else colors.accent,
                        contentColor = if (isStreaming) colors.signal else colors.onAccent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("test_usb_tunnel_button")
                ) {
                    if (!isStreaming) {
                        Icon(
                            imageVector = Icons.Default.Cable,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isStreaming) "Disconnect USB Stream" else "Connect via USB (127.0.0.1:8080)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        TerminalCopyCard(
            command = v4l2Cmd,
            onCopy = { onCopyCommand("V4L2", v4l2Cmd) }
        )
    }
}

@Composable
private fun TerminalCopyCard(
    command: String,
    onCopy: () -> Unit,
    recessed: Boolean = false
) {
    val colors = PocketCamTheme.colors
    Surface(
        color = if (recessed) colors.canvas else colors.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = command,
                color = colors.inkPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                    .clickable(onClick = onCopy)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Copy",
                    color = colors.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
