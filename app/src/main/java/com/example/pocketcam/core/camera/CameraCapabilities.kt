package com.example.pocketcam.core.camera

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.util.Log
import android.util.Range
import android.util.Size
import com.example.pocketcam.core.model.CameraDeviceInfo
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing

class CameraCapabilities(private val cameraManager: CameraManager) {

    companion object {
        private const val TAG = "CameraCapabilities"
    }

    fun discoverAvailableCameras(): List<CameraDeviceInfo> {
        val result = mutableListOf<CameraDeviceInfo>()
        try {
            val cameraIds = cameraManager.cameraIdList
            for (id in cameraIds) {
                val characteristics = cameraManager.getCameraCharacteristics(id)
                val facingInt = characteristics.get(CameraCharacteristics.LENS_FACING) ?: continue
                val lensFacing = LensFacing.fromCamera2(facingInt)
                val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0

                val hardwareLevel = characteristics.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                val isLegacy = hardwareLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY

                val map: StreamConfigurationMap? = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val supportedResolutions = extractResolutions(map)
                val supportedFpsRanges = extractFpsRanges(characteristics)
                val maxZoom = extractMaxZoom(characteristics)
                val hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
                val afModes = extractAfModes(characteristics)

                result.add(
                    CameraDeviceInfo(
                        id = id,
                        lensFacing = lensFacing,
                        sensorOrientation = sensorOrientation,
                        supportedResolutions = supportedResolutions,
                        supportedFpsRanges = supportedFpsRanges,
                        maxDigitalZoom = maxZoom,
                        hasFlash = hasFlash,
                        supportedAfModes = afModes,
                        isHardwareLevelLegacy = isLegacy
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error discovering cameras", e)
        }
        return result
    }

    fun findCameraForLens(lensFacing: LensFacing, devices: List<CameraDeviceInfo>): CameraDeviceInfo? {
        return devices.firstOrNull { it.lensFacing == lensFacing } ?: devices.firstOrNull()
    }

    private fun extractResolutions(map: StreamConfigurationMap?): List<CameraResolution> {
        val fallback = listOf(
            CameraResolution(1280, 720),
            CameraResolution(1920, 1080),
            CameraResolution(640, 480)
        )
        if (map == null) return fallback

        val sizes = map.getOutputSizes(SurfaceTexture::class.java)
            ?: map.getOutputSizes(ImageFormat.PRIVATE)
            ?: emptyArray()

        val allSupported = sizes
            .filter { it.width >= 640 && it.height >= 480 }
            .map { CameraResolution(it.width, it.height) }
            .distinctBy { "${it.width}x${it.height}" }

        // Keep standard webcam presets simple and low-latency
        val preferredOrder = listOf(
            CameraResolution(1280, 720),
            CameraResolution(1920, 1080),
            CameraResolution(640, 480)
        )
        val presets = preferredOrder.filter { preset ->
            allSupported.any { it.width == preset.width && it.height == preset.height }
        }
        if (presets.isNotEmpty()) return presets

        return allSupported
            .filter { it.width <= 1920 && it.height <= 1080 }
            .sortedByDescending { it.width * it.height }
            .take(3)
            .ifEmpty { fallback }
    }

    private fun extractFpsRanges(characteristics: CameraCharacteristics): List<FpsRange> {
        val ranges: Array<Range<Int>>? = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        if (ranges == null || ranges.isEmpty()) {
            return listOf(FpsRange(30, 30), FpsRange(60, 60))
        }

        val fixed = ranges
            .map { FpsRange(it.lower, it.upper) }
            .filter { it.min == it.max && it.max in listOf(24, 30, 60) }
            .distinct()
            .sortedBy { it.max }
            .let { list ->
                // Put 30 FPS first as default, then 60, then 24
                val thirty = list.filter { it.max == 30 }
                val sixty = list.filter { it.max == 60 }
                val twentyFour = list.filter { it.max == 24 }
                thirty + sixty + twentyFour
            }

        if (fixed.isNotEmpty()) return fixed

        return ranges
            .map { FpsRange(it.lower, it.upper) }
            .filter { it.max in 15..60 }
            .distinct()
            .sortedWith(compareByDescending<FpsRange> { it.max == 30 }.thenByDescending { it.max })
            .take(3)
            .ifEmpty { listOf(FpsRange(30, 30)) }
    }

    private fun extractMaxZoom(characteristics: CameraCharacteristics): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val zoomRange = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (zoomRange != null) {
                return zoomRange.upper
            }
        }
        val maxDigital = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
        return maxDigital.coerceAtLeast(1.0f)
    }

    private fun extractAfModes(characteristics: CameraCharacteristics): List<FocusMode> {
        val modes: IntArray? = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
        if (modes == null || modes.isEmpty()) {
            return listOf(FocusMode.CONTINUOUS_VIDEO)
        }

        val result = mutableListOf<FocusMode>()
        if (modes.contains(CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
            result.add(FocusMode.CONTINUOUS_VIDEO)
        }
        if (modes.contains(CameraCharacteristics.CONTROL_AF_MODE_AUTO)) {
            result.add(FocusMode.AUTO)
        }
        if (modes.contains(CameraCharacteristics.CONTROL_AF_MODE_OFF)) {
            result.add(FocusMode.LOCKED)
        }
        return if (result.isEmpty()) listOf(FocusMode.CONTINUOUS_VIDEO) else result
    }
}
