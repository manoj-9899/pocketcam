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
import android.view.WindowManager
import com.example.pocketcam.core.model.CameraDeviceInfo
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.CameraSessionStatus
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.core.streaming.CameraFrameSource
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
    private var encoderSurface: Surface? = null
    private var currentSurfaceTexture: SurfaceTexture? = null
    private var streamConfigChangeListener: ((CameraResolution, Int) -> Unit)? = null
    @Volatile
    private var sessionGeneration: Long = 0L

    private val _status = MutableStateFlow<CameraSessionStatus>(CameraSessionStatus.Uninitialized)
    val status: StateFlow<CameraSessionStatus> = _status.asStateFlow()

    private val _availableCameras = MutableStateFlow<List<CameraDeviceInfo>>(emptyList())
    val availableCameras: StateFlow<List<CameraDeviceInfo>> = _availableCameras.asStateFlow()

    private val _activeCamera = MutableStateFlow<CameraDeviceInfo?>(null)
    val activeCamera: StateFlow<CameraDeviceInfo?> = _activeCamera.asStateFlow()

    private val _currentResolution = MutableStateFlow(CameraResolution(1280, 720))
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

    private fun selectDefaultResolution(device: CameraDeviceInfo): CameraResolution {
        return device.supportedResolutions.firstOrNull { it.width == 1280 && it.height == 720 }
            ?: device.supportedResolutions.firstOrNull()
            ?: CameraResolution(1280, 720)
    }

    private fun selectDefaultFps(device: CameraDeviceInfo): FpsRange {
        return device.supportedFpsRanges.firstOrNull { it.min == 30 && it.max == 30 }
            ?: device.supportedFpsRanges.firstOrNull { it.max == 30 }
            ?: device.supportedFpsRanges.firstOrNull()
            ?: FpsRange(30, 30)
    }

    private fun computeStreamRotationDegrees(): Int {
        val device = _activeCamera.value ?: return 0
        val displayRotation = try {
            @Suppress("DEPRECATION")
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        } catch (_: Exception) {
            Surface.ROTATION_0
        }
        val displayDegrees = when (displayRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (device.lensFacing == LensFacing.FRONT) {
            (device.sensorOrientation + displayDegrees) % 360
        } else {
            (device.sensorOrientation - displayDegrees + 360) % 360
        }
    }

    fun refreshCapabilities() {
        val list = capabilities.discoverAvailableCameras()
        _availableCameras.value = list
        if (_activeCamera.value == null && list.isNotEmpty()) {
            val initial = capabilities.findCameraForLens(targetLens, list) ?: list.first()
            _activeCamera.value = initial
            _currentResolution.value = selectDefaultResolution(initial)
            _currentFpsRange.value = selectDefaultFps(initial)
        }
    }

    private val frameSourceAdapter = object : CameraFrameSource {
        override val currentResolution: CameraResolution
            get() = _currentResolution.value

        override val targetFps: Int
            get() = _currentFpsRange.value.max

        override val rotationDegrees: Int
            get() = computeStreamRotationDegrees()

        override fun getPreviewSurface(): Surface? = previewSurface

        override fun attachEncoderSurface(surface: Surface) {
            this@CameraEngine.attachEncoderSurface(surface)
        }

        override fun detachEncoderSurface() {
            this@CameraEngine.detachEncoderSurface()
        }
    }

    fun asFrameSource(): CameraFrameSource = frameSourceAdapter

    fun attachEncoderSurface(surface: Surface) {
        encoderSurface = surface
        if (cameraDevice != null) {
            recreateCaptureSession()
        } else {
            startBackgroundThread()
            val handler = backgroundHandler
            if (handler != null) {
                handler.post {
                    if (encoderSurface != null && cameraDevice == null) {
                        openCamera()
                    }
                }
            } else {
                openCamera()
            }
        }
    }

    fun detachEncoderSurface() {
        if (encoderSurface == null) return
        encoderSurface = null
        if (currentSurfaceTexture != null) {
            if (cameraDevice != null) {
                recreateCaptureSession()
            }
        } else {
            closeCamera()
            stopBackgroundThread()
            _status.value = CameraSessionStatus.Uninitialized
        }
    }

    fun setStreamConfigChangeListener(listener: ((CameraResolution, Int) -> Unit)?) {
        streamConfigChangeListener = listener
    }

    fun setTargetLens(lens: LensFacing) {
        if (targetLens == lens && cameraDevice != null) return
        targetLens = lens
        val target = capabilities.findCameraForLens(lens, _availableCameras.value)
        if (target != null && target != _activeCamera.value) {
            _activeCamera.value = target
            _currentResolution.value = selectDefaultResolution(target)
            _currentFpsRange.value = selectDefaultFps(target)
            _zoomRatio.value = 1.0f
            if (encoderSurface != null && streamConfigChangeListener != null) {
                encoderSurface = null
                closeCamera()
                streamConfigChangeListener?.invoke(_currentResolution.value, _currentFpsRange.value.max)
            } else {
                restartCamera()
            }
        }
    }

    fun setResolution(resolution: CameraResolution) {
        if (_currentResolution.value == resolution) return
        _currentResolution.value = resolution
        if (encoderSurface != null && streamConfigChangeListener != null) {
            encoderSurface = null
            closeCamera()
            streamConfigChangeListener?.invoke(resolution, _currentFpsRange.value.max)
        } else {
            restartCamera()
        }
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
        if (cameraDevice != null) {
            recreateCaptureSession()
        } else {
            val handler = backgroundHandler
            if (handler != null) {
                handler.post {
                    if (currentSurfaceTexture != null && cameraDevice == null) {
                        openCamera()
                    }
                }
            } else {
                openCamera()
            }
        }
    }

    fun stopPreview() {
        currentSurfaceTexture = null
        if (encoderSurface != null) {
            recreateCaptureSession()
        } else {
            stop()
        }
    }

    fun stop() {
        sessionGeneration++
        closeCamera()
        stopBackgroundThread()
        currentSurfaceTexture = null
        _status.value = CameraSessionStatus.Uninitialized
    }

    private fun restartCamera() {
        if (currentSurfaceTexture == null && encoderSurface == null) return
        sessionGeneration++
        closeCamera()
        openCamera()
    }

    private fun recreateCaptureSession() {
        if (cameraDevice == null) return
        val targetGen = ++sessionGeneration
        val handler = backgroundHandler
        if (handler != null) {
            handler.post {
                if (targetGen != sessionGeneration || cameraDevice == null) return@post
                try {
                    captureSession?.close()
                    captureSession = null
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing previous capture session", e)
                }
                previewSurface?.release()
                previewSurface = null
                createCameraPreviewSession(targetGen)
            }
        } else {
            createCameraPreviewSession(targetGen)
        }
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

        val openGen = sessionGeneration
        _status.value = CameraSessionStatus.Starting

        try {
            if (!cameraOpenCloseLock.tryAcquire(CAMERA_LOCK_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                _status.value = CameraSessionStatus.Error("Timed out waiting to acquire camera lock.")
                return
            }

            if (openGen != sessionGeneration || (currentSurfaceTexture == null && encoderSurface == null)) {
                cameraOpenCloseLock.release()
                return
            }

            cameraManager.openCamera(target.id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraOpenCloseLock.release()
                    if (openGen != sessionGeneration || (currentSurfaceTexture == null && encoderSurface == null)) {
                        try {
                            camera.close()
                        } catch (_: Exception) {
                        }
                        return
                    }
                    cameraDevice = camera
                    createCameraPreviewSession(openGen)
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

    private fun createCameraPreviewSession(expectedGen: Long) {
        val device = cameraDevice ?: return
        if (expectedGen != sessionGeneration) return
        val texture = currentSurfaceTexture
        val encodeSurf = encoderSurface

        if (texture == null && encodeSurf == null) return

        try {
            val res = _currentResolution.value
            val targets = mutableListOf<Surface>()

            if (texture != null) {
                texture.setDefaultBufferSize(res.width, res.height)
                val surface = Surface(texture)
                previewSurface = surface
                targets.add(surface)
            }

            if (encodeSurf != null && encodeSurf.isValid) {
                targets.add(encodeSurf)
            }

            if (targets.isEmpty()) return

            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                targets.forEach { addTarget(it) }
            }
            previewRequestBuilder = builder

            applySettingsToBuilder(builder)

            @Suppress("DEPRECATION")
            device.createCaptureSession(
                targets,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null || expectedGen != sessionGeneration) {
                            try {
                                session.close()
                            } catch (_: Exception) {
                            }
                            return
                        }
                        captureSession = session
                        try {
                            session.setRepeatingRequest(
                                builder.build(),
                                captureCallback,
                                backgroundHandler
                            )
                            _status.value = CameraSessionStatus.Active(_currentFpsRange.value.max)
                        } catch (e: CameraAccessException) {
                            _status.value = CameraSessionStatus.Error("Failed to start preview stream: ${e.message}")
                        } catch (e: IllegalStateException) {
                            Log.w(TAG, "Camera session closed before repeating request started", e)
                        } catch (e: SecurityException) {
                            _status.value = CameraSessionStatus.PermissionRequired
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        if (expectedGen != sessionGeneration) return
                        _status.value = CameraSessionStatus.Error("Camera session configuration failed. Try lower resolution.")
                    }
                },
                backgroundHandler
            )
        } catch (e: IllegalStateException) {
            Log.w(TAG, "CameraDevice closed while creating capture session", e)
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
        sessionGeneration++
        try {
            cameraOpenCloseLock.acquire()
            try {
                captureSession?.close()
            } catch (_: Exception) {
            }
            captureSession = null
            try {
                cameraDevice?.close()
            } catch (_: Exception) {
            }
            cameraDevice = null
            try {
                previewSurface?.release()
            } catch (_: Exception) {
            }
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
