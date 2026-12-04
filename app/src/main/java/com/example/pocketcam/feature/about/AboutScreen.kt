package com.example.pocketcam.feature.about

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.theme.PocketCamTheme

private const val GITHUB_REPO_URL = "https://github.com/manoj-9899/pocketcam"
private const val GITHUB_RELEASES_URL = "https://github.com/manoj-9899/pocketcam/releases"

@Composable
fun AboutScreen(
    modifier: Modifier = Modifier
) {
    val colors = PocketCamTheme.colors
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState())
            .testTag("about_screen_root")
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Hero Hardware Plate
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.border, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                OpticalReticleBadge(
                    accentColor = colors.accent,
                    signalColor = colors.signal,
                    wellColor = colors.canvas,
                    borderColor = colors.border
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "PocketCam",
                    color = colors.inkPrimary,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.canvas)
                        .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.emerald)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} • Open-Source Hardware Studio",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Studio-grade mobile optics for Linux workstations. Built to turn your smartphone camera into a dependable, ultra-low-latency V4L2 webcam over USB or local Wi-Fi—without cloud servers, accounts, or subscriptions.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                Spacer(modifier = Modifier.height(12.dp))

                AboutSpecBlock(label = "SUPPORTED OUTPUT", value = "1080p / 720p / 480p @ up to 60 FPS", valueColor = colors.inkPrimary)
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                AboutSpecBlock(label = "CONNECTION MODES", value = "QR Wi-Fi Pairing • LAN • USB (ADB)", valueColor = colors.inkPrimary)
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                AboutSpecBlock(label = "TELEMETRY", value = "0 Bytes (100% Local Video)", valueColor = colors.accent)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Open Source & Distribution Card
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
                        text = "OPEN SOURCE",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentContainer)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "PUBLIC REPO",
                            color = colors.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Auditable & Developer-Ready",
                            color = colors.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "PocketCam is openly developed on GitHub. Inspect the Android Camera2 pipeline and Linux V4L2 bridge, contribute features, or verify signed release builds directly.",
                            color = colors.inkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 1.dp, color = colors.border)

                AboutLinkRow(
                    label = "Source Repository",
                    subtitle = "github.com/manoj-9899/pocketcam",
                    onClick = { uriHandler.openUri(GITHUB_REPO_URL) }
                )
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                AboutLinkRow(
                    label = "Signed Releases & Linux App",
                    subtitle = "github.com/manoj-9899/pocketcam/releases",
                    onClick = { uriHandler.openUri(GITHUB_RELEASES_URL) }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Security Model Card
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
                        text = "SECURITY MODEL",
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
                            text = "Verified Local",
                            color = colors.emerald,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.emeraldContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = colors.emerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Strict Local & On-Device Processing",
                            color = colors.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Video frames never touch external servers. Streams travel exclusively over your USB ADB tunnel (127.0.0.1) or private Wi-Fi LAN, with zero ads, trackers, or background analytics.",
                            color = colors.inkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "NETWORK SCOPE",
                        color = colors.inkTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "127.0.0.1 / LAN ONLY",
                        color = colors.inkPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Engine & Pipeline 3-Stage Stack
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
                        text = "ENGINE & PIPELINE",
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "3-STAGE STACK",
                        color = colors.inkTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(thickness = 1.dp, color = colors.border)

                NumberedStageRow(
                    index = "01",
                    indexColor = colors.accent,
                    title = "Camera2 Hardware Acquisition",
                    description = "Direct rear and front sensor capture with target FPS control, tap metering, zoom, and aspect-locked preview."
                )
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                NumberedStageRow(
                    index = "02",
                    indexColor = colors.accent,
                    title = "Zero-Copy H.264 Encoding",
                    description = "GPU-backed MediaCodec AVC encoder streaming framed Annex-B NAL packets with instant format reconfiguration."
                )
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                NumberedStageRow(
                    index = "03",
                    indexColor = colors.signal,
                    title = "Persistent Linux V4L2 Bridge",
                    description = "PocketCam Studio on Linux exposes a stable /dev/video20 webcam to Zoom, Google Meet, OBS Studio, Discord, and browsers."
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun AboutLinkRow(
    label: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = PocketCamTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = colors.inkPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            Text(
                text = subtitle,
                color = colors.accent,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = colors.inkSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun OpticalReticleBadge(
    accentColor: Color,
    signalColor: Color,
    wellColor: Color,
    borderColor: Color
) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(wellColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(44.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = size.minDimension * 0.42f
            val innerRadius = size.minDimension * 0.25f

            drawCircle(
                color = accentColor,
                radius = outerRadius,
                center = center,
                style = Stroke(width = 1.4.dp.toPx())
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.7f),
                radius = innerRadius,
                center = center,
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )
            )
            val tickStart = outerRadius * 0.68f
            val tickEnd = outerRadius * 1.18f
            drawLine(accentColor, Offset(center.x - tickEnd, center.y), Offset(center.x - tickStart, center.y), 1.4.dp.toPx())
            drawLine(accentColor, Offset(center.x + tickStart, center.y), Offset(center.x + tickEnd, center.y), 1.4.dp.toPx())
            drawLine(accentColor, Offset(center.x, center.y - tickEnd), Offset(center.x, center.y - tickStart), 1.4.dp.toPx())
            drawLine(accentColor, Offset(center.x, center.y + tickStart), Offset(center.x, center.y + tickEnd), 1.4.dp.toPx())

            drawCircle(
                color = signalColor,
                radius = 3.5.dp.toPx(),
                center = center
            )
        }
    }
}

@Composable
private fun AboutSpecBlock(
    label: String,
    value: String,
    valueColor: Color
) {
    val colors = PocketCamTheme.colors
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = label,
            color = colors.inkTertiary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun NumberedStageRow(
    index: String,
    indexColor: Color,
    title: String,
    description: String
) {
    val colors = PocketCamTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.canvas)
                .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = index,
                color = indexColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = title,
                color = colors.inkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                color = colors.inkSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}
