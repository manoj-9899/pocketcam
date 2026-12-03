package com.example.pocketcam.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.view.Surface
import com.example.pocketcam.core.model.CameraDeviceInfo
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.CameraSessionStatus
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class CameraEngine(private val context: Context) {

    companion object {
        private const val TAG = "CameraEngine"
        private const val CAMERA_LOCK_TIMEOUT_MS = 2500L
    }

    private val cameraManager: CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    val capabilities: CameraCapabilities = CameraCapabilities(cameraManager)

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private val cameraOpenCloseLock = Semaphore(1)

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null
    private var currentSurfaceTexture: SurfaceTexture? = null

    private val _status = MutableStateFlow<CameraSessionStatus>(CameraSessionStatus.Uninitialized)
    val status: StateFlow<CameraSessionStatus> = _status.asStateFlow()

    private val _availableCameras = MutableStateFlow<List<CameraDeviceInfo>>(emptyList())
    val availableCameras: StateFlow<List<CameraDeviceInfo>> = _availableCameras.asStateFlow()

    private val _activeCamera = MutableStateFlow<CameraDeviceInfo?>(null)
    val activeCamera: StateFlow<CameraDeviceInfo?> = _activeCamera.asStateFlow()

    private val _currentResolution = MutableStateFlow(CameraResolution(1920, 1080))
    val currentResolution: StateFlow<CameraResolution> = _currentResolution.asStateFlow()

    private val _currentFpsRange = MutableStateFlow(FpsRange(30, 30))
    val currentFpsRange: StateFlow<FpsRange> = _currentFpsRange.asStateFlow()

    private val _zoomRatio = MutableStateFlow(1.0f)
    val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _focusMode = MutableStateFlow(FocusMode.CONTINUOUS_VIDEO)
    val focusMode: StateFlow<FocusMode> = _focusMode.asStateFlow()

    private var targetLens: LensFacing = LensFacing.BACK
    private var fpsCounter = 0
    private var lastFpsTimestamp = 0L

    init {
        refreshCapabilities()
    }

    fun refreshCapabilities() {
        val list = capabilities.discoverAvailableCameras()
        _availableCameras.value = list
        if (_activeCamera.value == null && list.isNotEmpty()) {
            val initial = capabilities.findCameraForLens(targetLens, list) ?: list.first()
            _activeCamera.value = initial
            initial.supportedResolutions.firstOrNull()?.let { _currentResolution.value = it }
            initial.supportedFpsRanges.firstOrNull()?.let { _currentFpsRange.value = it }
        }
    }

    fun setTargetLens(lens: LensFacing) {
        if (targetLens == lens && cameraDevice != null) return
        targetLens = lens
        val target = capabilities.findCameraForLens(lens, _availableCameras.value)
        if (target != null && target != _activeCamera.value) {
            _activeCamera.value = target
            // Update default resolution and fps for the selected camera
            target.supportedResolutions.firstOrNull()?.let { _currentResolution.value = it }
            target.supportedFpsRanges.firstOrNull()?.let { _currentFpsRange.value = it }
            _zoomRatio.value = 1.0f
            restartCamera()
        }
    }

    fun setResolution(resolution: CameraResolution) {
        if (_currentResolution.value == resolution) return
        _currentResolution.value = resolution
        restartCamera()
    }

    fun setFpsRange(range: FpsRange) {
        _currentFpsRange.value = range
        updateCaptureRequest()
    }

    fun setZoom(ratio: Float) {
        val maxZoom = _activeCamera.value?.maxDigitalZoom ?: 1.0f
        val clamped = ratio.coerceIn(1.0f, maxZoom)
        _zoomRatio.value = clamped
        updateCaptureRequest()
    }

    fun setFocusMode(mode: FocusMode) {
        _focusMode.value = mode
        updateCaptureRequest()
    }

    fun triggerTapToFocus(focusXNormalized: Float, focusYNormalized: Float) {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val device = _activeCamera.value ?: return

        try {
            val characteristics = cameraManager.getCameraCharacteristics(device.id)
            val sensorRect: Rect? = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)

            if (sensorRect != null) {
                val halfTouchWidth = 150
                val halfTouchHeight = 150

                // Map normalized coords (0..1) to sensor array coordinates
                val centerX = (focusXNormalized * sensorRect.width()).toInt().coerceIn(0, sensorRect.width())
                val centerY = (focusYNormalized * sensorRect.height()).toInt().coerceIn(0, sensorRect.height())

                val focusArea = Rect(
                    (centerX - halfTouchWidth).coerceAtLeast(0),
                    (centerY - halfTouchHeight).coerceAtLeast(0),
                    (centerX + halfTouchWidth).coerceAtMost(sensorRect.width()),
                    (centerY + halfTouchHeight).coerceAtMost(sensorRect.height())
                )

                val metering = MeteringRectangle(focusArea, MeteringRectangle.METERING_WEIGHT_MAX - 1)

                builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(metering))
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(metering))
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)

                session.capture(builder.build(), null, backgroundHandler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to trigger tap-to-focus", e)
        }
    }

    fun start(surfaceTexture: SurfaceTexture) {
        currentSurfaceTexture = surfaceTexture
        startBackgroundThread()
        openCamera()
    }

    fun stop() {
        closeCamera()
        stopBackgroundThread()
        currentSurfaceTexture = null
        _status.value = CameraSessionStatus.Uninitialized
    }

    private fun restartCamera() {
        val texture = currentSurfaceTexture ?: return
        closeCamera()
        openCamera()
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        val target = _activeCamera.value ?: run {
            refreshCapabilities()
            _activeCamera.value ?: run {
                _status.value = CameraSessionStatus.Error("No compatible camera found on this device.")
                return
            }
        }

        _status.value = CameraSessionStatus.Starting

        try {
            if (!cameraOpenCloseLock.tryAcquire(CAMERA_LOCK_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                _status.value = CameraSessionStatus.Error("Timed out waiting to acquire camera lock.")
                return
            }

            cameraManager.openCamera(target.id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraOpenCloseLock.release()
                    cameraDevice = camera
                    createCameraPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    cameraOpenCloseLock.release()
                    camera.close()
                    cameraDevice = null
                    _status.value = CameraSessionStatus.Error("Camera disconnected.", canRetry = true)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    cameraOpenCloseLock.release()
                    camera.close()
                    cameraDevice = null
                    val msg = when (error) {
                        ERROR_CAMERA_IN_USE -> "Camera already in use by another app."
                        ERROR_MAX_CAMERAS_IN_USE -> "Maximum number of cameras already open."
                        ERROR_CAMERA_DISABLED -> "Camera disabled by device policy."
                        ERROR_CAMERA_DEVICE -> "Fatal camera device error occurred."
                        ERROR_CAMERA_SERVICE -> "Camera service failed. Please retry."
                        else -> "Camera error code: $error"
                    }
                    _status.value = CameraSessionStatus.Error(msg, canRetry = true)
                }
            }, backgroundHandler)
        } catch (e: SecurityException) {
            cameraOpenCloseLock.release()
            _status.value = CameraSessionStatus.PermissionRequired
        } catch (e: CameraAccessException) {
            cameraOpenCloseLock.release()
            _status.value = CameraSessionStatus.Error("Camera access exception: ${e.message}")
        } catch (e: InterruptedException) {
            _status.value = CameraSessionStatus.Error("Interrupted while opening camera.")
        }
    }

    private fun createCameraPreviewSession() {
        val device = cameraDevice ?: return
        val texture = currentSurfaceTexture ?: return

        try {
            val res = _currentResolution.value
            texture.setDefaultBufferSize(res.width, res.height)

            val surface = Surface(texture)
            previewSurface = surface

            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(surface)
            }
            previewRequestBuilder = builder

            applySettingsToBuilder(builder)

            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        try {
                            session.setRepeatingRequest(
                                builder.build(),
                                captureCallback,
                                backgroundHandler
                            )
                            _status.value = CameraSessionStatus.Active(30)
                        } catch (e: CameraAccessException) {
                            _status.value = CameraSessionStatus.Error("Failed to start preview stream: ${e.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        _status.value = CameraSessionStatus.Error("Camera session configuration failed. Try lower resolution.")
                    }
                },
                backgroundHandler
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error creating camera preview session", e)
            _status.value = CameraSessionStatus.Error("Could not initialize preview: ${e.message}")
        }
    }

    private fun applySettingsToBuilder(builder: CaptureRequest.Builder) {
        val device = _activeCamera.value ?: return

        // 1. Frame Rate (Target FPS Range)
        val fps = _currentFpsRange.value
        builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fps.min, fps.max))

        // 2. Autofocus Mode
        val afMode = _focusMode.value
        builder.set(CaptureRequest.CONTROL_AF_MODE, afMode.camera2Constant)

        // 3. Zoom
        val zoom = _zoomRatio.value
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        } else {
            // SCALER_CROP_REGION fallback for older API levels
            val characteristics = cameraManager.getCameraCharacteristics(device.id)
            val activeArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeArray != null && zoom > 1.0f) {
                val cropW = (activeArray.width() / zoom).roundToInt()
                val cropH = (activeArray.height() / zoom).roundToInt()
                val cropX = (activeArray.width() - cropW) / 2
                val cropY = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(cropX, cropY, cropX + cropW, cropY + cropH))
            } else if (activeArray != null) {
                builder.set(CaptureRequest.SCALER_CROP_REGION, activeArray)
            }
        }

        // Enable auto exposure & auto white balance for clean video feed
        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
    }

    private fun updateCaptureRequest() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return

        try {
            applySettingsToBuilder(builder)
            session.setRepeatingRequest(builder.build(), captureCallback, backgroundHandler)
        } catch (e: Exception) {
            Log.e(TAG, "Error updating capture request parameters", e)
        }
    }

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            fpsCounter++
            val now = System.currentTimeMillis()
            if (now - lastFpsTimestamp >= 1000L) {
                val measuredFps = fpsCounter
                fpsCounter = 0
                lastFpsTimestamp = now
                if (_status.value is CameraSessionStatus.Active) {
                    _status.value = CameraSessionStatus.Active(actualFps = measuredFps)
                }
            }
        }
    }

    private fun closeCamera() {
        try {
            cameraOpenCloseLock.acquire()
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
            previewSurface?.release()
            previewSurface = null
            previewRequestBuilder = null
        } catch (e: InterruptedException) {
            Log.e(TAG, "Interrupted while closing camera", e)
        } finally {
            cameraOpenCloseLock.release()
        }
    }

    private fun startBackgroundThread() {
        if (backgroundThread == null) {
            backgroundThread = HandlerThread("PocketCam-CameraThread").apply {
                start()
                backgroundHandler = Handler(looper)
            }
        }
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            Log.e(TAG, "Error stopping background thread", e)
        }
    }
}
