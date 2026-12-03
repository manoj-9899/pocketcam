package com.example.pocketcam.core.streaming

import android.view.Surface
import com.example.pocketcam.core.model.CameraResolution

/**
 * Abstraction for camera frame delivery to downstream encoding or processing pipelines.
 * Designed to allow direct hardware MediaCodec surface coupling without intermediate bitmap copies.
 */
interface CameraFrameSource {
    val currentResolution: CameraResolution
    val targetFps: Int
    val rotationDegrees: Int
        get() = 0

    /**
     * Obtains the surface intended for preview or encoding consumption.
     */
    fun getPreviewSurface(): Surface?

    /**
     * Attaches a secondary hardware surface (such as a MediaCodec persistent input surface)
     * so that the camera device streams directly to the encoder in parallel with the viewfinder.
     */
    fun attachEncoderSurface(surface: Surface)

    /**
     * Detaches the encoder surface and reconfigures the capture session for preview only.
     */
    fun detachEncoderSurface()
}
