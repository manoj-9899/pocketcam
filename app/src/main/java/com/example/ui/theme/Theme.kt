package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PocketCamColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF00363D),
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = OnElectricCyanContainer,
    secondary = ElectricCyanDark,
    onSecondary = Color(0xFF002F3B),
    secondaryContainer = DeepCharcoalSurfaceVariant,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusReady,
    onTertiary = Color(0xFF003919),
    background = DarkGraphiteBackground,
    onBackground = TextPrimary,
    surface = DeepCharcoalSurface,
    onSurface = TextPrimary,
    surfaceVariant = DeepCharcoalSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    outlineVariant = CharcoalContainer,
    error = StatusError,
    onError = Color(0xFF410002)
)

@Composable
fun PocketCamTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PocketCamColorScheme,
        typography = Typography,
        content = content
    )
}

// Backward compatibility alias
@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) = PocketCamTheme(content = content)
