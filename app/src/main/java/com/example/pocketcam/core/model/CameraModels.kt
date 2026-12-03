package com.example.pocketcam.core.model

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest

enum class LensFacing(val camera2Constant: Int, val displayName: String) {
    BACK(CameraCharacteristics.LENS_FACING_BACK, "Rear Camera"),
    FRONT(CameraCharacteristics.LENS_FACING_FRONT, "Front Camera"),
    EXTERNAL(CameraCharacteristics.LENS_FACING_EXTERNAL, "External Camera");

    companion object {
        fun fromCamera2(value: Int): LensFacing = when (value) {
            CameraCharacteristics.LENS_FACING_FRONT -> FRONT
            CameraCharacteristics.LENS_FACING_EXTERNAL -> EXTERNAL
            else -> BACK
        }
    }
}

data class CameraResolution(val width: Int, val height: Int) {
    val label: String
        get() = when {
            width == 3840 && height == 2160 -> "4K UHD (3840×2160)"
            width == 2560 && height == 1440 -> "1440p QHD (2560×1440)"
            width == 1920 && height == 1080 -> "1080p FHD (1920×1080)"
            width == 1280 && height == 720 -> "720p HD (1280×720)"
            width == 640 && height == 480 -> "480p SD (640×480)"
            else -> "${width}×${height}"
        }

    val shortLabel: String
        get() = when {
            width == 3840 && height == 2160 -> "4K"
            width == 2560 && height == 1440 -> "1440p"
            width == 1920 && height == 1080 -> "1080p"
            width == 1280 && height == 720 -> "720p"
            width == 640 && height == 480 -> "480p"
            else -> "${height}p"
        }

    val aspectRatio: Float
        get() = if (height > 0) width.toFloat() / height.toFloat() else 16f / 9f
}

data class FpsRange(val min: Int, val max: Int) {
    val label: String
        get() = if (min == max) "$max FPS" else "$min–$max FPS"

    val shortLabel: String
        get() = "$max FPS"
}

enum class FocusMode(val camera2Constant: Int, val displayName: String) {
    CONTINUOUS_VIDEO(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO, "Continuous AF"),
    AUTO(CaptureRequest.CONTROL_AF_MODE_AUTO, "Auto / Tap AF"),
    LOCKED(CaptureRequest.CONTROL_AF_MODE_OFF, "Locked / Manual");

    companion object {
        fun fromCamera2(value: Int): FocusMode = when (value) {
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO -> CONTINUOUS_VIDEO
            CaptureRequest.CONTROL_AF_MODE_AUTO -> AUTO
            CaptureRequest.CONTROL_AF_MODE_OFF -> LOCKED
            else -> CONTINUOUS_VIDEO
        }
    }
}

data class CameraDeviceInfo(
    val id: String,
    val lensFacing: LensFacing,
    val sensorOrientation: Int,
    val supportedResolutions: List<CameraResolution>,
    val supportedFpsRanges: List<FpsRange>,
    val maxDigitalZoom: Float,
    val hasFlash: Boolean,
    val supportedAfModes: List<FocusMode>,
    val isHardwareLevelLegacy: Boolean
)

sealed interface CameraSessionStatus {
    data object Uninitialized : CameraSessionStatus
    data object PermissionRequired : CameraSessionStatus
    data object Starting : CameraSessionStatus
    data class Active(val actualFps: Int = 30) : CameraSessionStatus
    data class Error(val message: String, val canRetry: Boolean = true) : CameraSessionStatus
}
