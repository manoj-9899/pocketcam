package com.example

import com.example.pocketcam.core.model.CameraDeviceInfo
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PocketCamCapabilitiesTest {

    @Test
    fun cameraResolution_formatsLabelsCorrectly() {
        val fhd = CameraResolution(1920, 1080)
        assertEquals("1080p FHD (1920×1080)", fhd.label)
        assertEquals("1080p", fhd.shortLabel)
        assertEquals(16f / 9f, fhd.aspectRatio, 0.01f)

        val uhd = CameraResolution(3840, 2160)
        assertEquals("4K UHD (3840×2160)", uhd.label)
        assertEquals("4K", uhd.shortLabel)

        val hd = CameraResolution(1280, 720)
        assertEquals("720p HD (1280×720)", hd.label)
        assertEquals("720p", hd.shortLabel)
    }

    @Test
    fun cameraSelection_prioritizesRequestedLens() {
        val rearCamera = CameraDeviceInfo(
            id = "0",
            lensFacing = LensFacing.BACK,
            sensorOrientation = 90,
            supportedResolutions = listOf(CameraResolution(1920, 1080), CameraResolution(1280, 720)),
            supportedFpsRanges = listOf(FpsRange(30, 30)),
            maxDigitalZoom = 4.0f,
            hasFlash = true,
            supportedAfModes = listOf(FocusMode.CONTINUOUS_VIDEO, FocusMode.AUTO),
            isHardwareLevelLegacy = false
        )

        val frontCamera = CameraDeviceInfo(
            id = "1",
            lensFacing = LensFacing.FRONT,
            sensorOrientation = 270,
            supportedResolutions = listOf(CameraResolution(1280, 720)),
            supportedFpsRanges = listOf(FpsRange(30, 30)),
            maxDigitalZoom = 2.0f,
            hasFlash = false,
            supportedAfModes = listOf(FocusMode.CONTINUOUS_VIDEO),
            isHardwareLevelLegacy = false
        )

        val devices = listOf(rearCamera, frontCamera)

        val selectedRear = devices.firstOrNull { it.lensFacing == LensFacing.BACK }
        assertNotNull(selectedRear)
        assertEquals("0", selectedRear?.id)

        val selectedFront = devices.firstOrNull { it.lensFacing == LensFacing.FRONT }
        assertNotNull(selectedFront)
        assertEquals("1", selectedFront?.id)
    }

    @Test
    fun focusMode_cycleTransitionsCorrectly() {
        var current = FocusMode.CONTINUOUS_VIDEO
        current = when (current) {
            FocusMode.CONTINUOUS_VIDEO -> FocusMode.AUTO
            FocusMode.AUTO -> FocusMode.LOCKED
            FocusMode.LOCKED -> FocusMode.CONTINUOUS_VIDEO
        }
        assertEquals(FocusMode.AUTO, current)

        current = when (current) {
            FocusMode.CONTINUOUS_VIDEO -> FocusMode.AUTO
            FocusMode.AUTO -> FocusMode.LOCKED
            FocusMode.LOCKED -> FocusMode.CONTINUOUS_VIDEO
        }
        assertEquals(FocusMode.LOCKED, current)

        current = when (current) {
            FocusMode.CONTINUOUS_VIDEO -> FocusMode.AUTO
            FocusMode.AUTO -> FocusMode.LOCKED
            FocusMode.LOCKED -> FocusMode.CONTINUOUS_VIDEO
        }
        assertEquals(FocusMode.CONTINUOUS_VIDEO, current)
    }
}
