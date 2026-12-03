package com.example.pocketcam.data.model

import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing

enum class AppThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class PocketCamPreferences(
    val defaultLens: LensFacing = LensFacing.BACK,
    val preferredResolution: CameraResolution = CameraResolution(1920, 1080),
    val preferredFps: FpsRange = FpsRange(30, 30),
    val keepScreenOn: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM
)
