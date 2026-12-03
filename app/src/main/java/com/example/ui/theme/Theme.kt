package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalPocketCamColors = staticCompositionLocalOf { LightPocketCamColors }

private val PocketCamLightColorScheme = lightColorScheme(
    primary = LightPocketCamColors.accent,
    onPrimary = LightPocketCamColors.onAccent,
    primaryContainer = LightPocketCamColors.accentContainer,
    onPrimaryContainer = LightPocketCamColors.accentDark,
    secondary = LightPocketCamColors.signal,
    onSecondary = LightPocketCamColors.onAccent,
    secondaryContainer = LightPocketCamColors.signalContainer,
    onSecondaryContainer = LightPocketCamColors.signal,
    tertiary = LightPocketCamColors.emerald,
    onTertiary = LightPocketCamColors.onAccent,
    tertiaryContainer = LightPocketCamColors.emeraldContainer,
    onTertiaryContainer = LightPocketCamColors.emerald,
    background = LightPocketCamColors.canvas,
    onBackground = LightPocketCamColors.inkPrimary,
    surface = LightPocketCamColors.surface,
    onSurface = LightPocketCamColors.inkPrimary,
    surfaceVariant = LightPocketCamColors.recessed,
    onSurfaceVariant = LightPocketCamColors.inkSecondary,
    outline = LightPocketCamColors.border,
    outlineVariant = LightPocketCamColors.border,
    error = LightPocketCamColors.error,
    onError = LightPocketCamColors.onAccent,
    errorContainer = LightPocketCamColors.errorContainer,
    onErrorContainer = LightPocketCamColors.errorText
)

private val PocketCamDarkColorScheme = darkColorScheme(
    primary = DarkPocketCamColors.accent,
    onPrimary = DarkPocketCamColors.onAccent,
    primaryContainer = DarkPocketCamColors.accentContainer,
    onPrimaryContainer = DarkPocketCamColors.accent,
    secondary = DarkPocketCamColors.signal,
    onSecondary = DarkPocketCamColors.onAccent,
    secondaryContainer = DarkPocketCamColors.signalContainer,
    onSecondaryContainer = DarkPocketCamColors.signal,
    tertiary = DarkPocketCamColors.emerald,
    onTertiary = DarkPocketCamColors.onAccent,
    tertiaryContainer = DarkPocketCamColors.emeraldContainer,
    onTertiaryContainer = DarkPocketCamColors.emerald,
    background = DarkPocketCamColors.canvas,
    onBackground = DarkPocketCamColors.inkPrimary,
    surface = DarkPocketCamColors.surface,
    onSurface = DarkPocketCamColors.inkPrimary,
    surfaceVariant = DarkPocketCamColors.recessed,
    onSurfaceVariant = DarkPocketCamColors.inkSecondary,
    outline = DarkPocketCamColors.border,
    outlineVariant = DarkPocketCamColors.border,
    error = DarkPocketCamColors.error,
    onError = DarkPocketCamColors.onAccent,
    errorContainer = DarkPocketCamColors.errorContainer,
    onErrorContainer = DarkPocketCamColors.errorText
)

object PocketCamTheme {
    val colors: PocketCamColors
        @Composable
        @ReadOnlyComposable
        get() = LocalPocketCamColors.current
}

@Composable
fun PocketCamTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPocketCamColors else LightPocketCamColors
    val materialScheme = if (darkTheme) PocketCamDarkColorScheme else PocketCamLightColorScheme

    CompositionLocalProvider(LocalPocketCamColors provides palette) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = Typography,
            content = content
        )
    }
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) = PocketCamTheme(darkTheme = darkTheme, content = content)
