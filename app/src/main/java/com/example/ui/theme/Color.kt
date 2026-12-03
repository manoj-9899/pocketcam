package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class PocketCamColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val recessed: Color,
    val border: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentDark: Color,
    val accentContainer: Color,
    val onAccent: Color,
    val signal: Color,
    val signalContainer: Color,
    val emerald: Color,
    val emeraldContainer: Color,
    val amber: Color,
    val error: Color,
    val errorContainer: Color,
    val errorBorder: Color,
    val errorText: Color,
    val reticle: Color,
    val viewfinderBackground: Color
)

// Light Hardware Studio Palette (Default)
val LightPocketCamColors = PocketCamColors(
    isDark = false,
    canvas = Color(0xFFF4F5F8),
    surface = Color(0xFFFFFFFF),
    recessed = Color(0xFFECEEF3),
    border = Color(0xFFDCE0E8),
    inkPrimary = Color(0xFF14161B),
    inkSecondary = Color(0xFF555E6D),
    inkTertiary = Color(0xFF7D8696),
    accent = Color(0xFF0C7377),
    accentDark = Color(0xFF00595C),
    accentContainer = Color(0xFFE0F2F2),
    onAccent = Color(0xFFFFFFFF),
    signal = Color(0xFFE04F16),
    signalContainer = Color(0xFFFFEDE6),
    emerald = Color(0xFF059669),
    emeraldContainer = Color(0xFFDFF7EE),
    amber = Color(0xFFD97706),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    errorBorder = Color(0xFFFCA5A5),
    errorText = Color(0xFFB91C1C),
    reticle = Color(0xFF2DD4BF),
    viewfinderBackground = Color(0xFF14161B)
)

// Dark Obsidian Hardware Studio Palette
val DarkPocketCamColors = PocketCamColors(
    isDark = true,
    canvas = Color(0xFF0B0D12),
    surface = Color(0xFF141821),
    recessed = Color(0xFF0E1118),
    border = Color(0xFF252B36),
    inkPrimary = Color(0xFFF8FAFC),
    inkSecondary = Color(0xFF94A3B8),
    inkTertiary = Color(0xFF64748B),
    accent = Color(0xFF00E5FF),
    accentDark = Color(0xFF00B8D4),
    accentContainer = Color(0xFF003840),
    onAccent = Color(0xFF0B0D12),
    signal = Color(0xFFFF6B35),
    signalContainer = Color(0xFF38180E),
    emerald = Color(0xFF10B981),
    emeraldContainer = Color(0xFF0D2B22),
    amber = Color(0xFFF59E0B),
    error = Color(0xFFEF4444),
    errorContainer = Color(0xFF3F161B),
    errorBorder = Color(0xFF7F2931),
    errorText = Color(0xFFFCA5A5),
    reticle = Color(0xFF00E5FF),
    viewfinderBackground = Color(0xFF05070A)
)
