package com.example.pocketcam.feature.camera

import android.app.Application
import android.graphics.PointF
import android.graphics.SurfaceTexture
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketcam.core.camera.CameraEngine
import com.example.pocketcam.core.model.CameraDeviceInfo
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.CameraSessionStatus
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.core.streaming.CameraFrameSource
import com.example.pocketcam.data.preferences.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CameraUiState(
    val sessionStatus: CameraSessionStatus = CameraSessionStatus.Uninitialized,
    val isPermissionGranted: Boolean = false,
    val availableCameras: List<CameraDeviceInfo> = emptyList(),
    val activeCamera: CameraDeviceInfo? = null,
    val activeLens: LensFacing = LensFacing.BACK,
    val currentResolution: CameraResolution = CameraResolution(1920, 1080),
    val supportedResolutions: List<CameraResolution> = emptyList(),
    val currentFpsRange: FpsRange = FpsRange(30, 30),
    val supportedFpsRanges: List<FpsRange> = emptyList(),
    val zoomRatio: Float = 1.0f,
    val maxZoomRatio: Float = 1.0f,
    val focusMode: FocusMode = FocusMode.CONTINUOUS_VIDEO,
    val tapReticlePosition: PointF? = null,
    val isResolutionSheetOpen: Boolean = false,
    val isFpsSheetOpen: Boolean = false,
    val isZoomControlVisible: Boolean = false
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val cameraEngine = CameraEngine(application.applicationContext)
    private val settingsRepository = SettingsRepository(application.applicationContext)

    val frameSource: CameraFrameSource
        get() = cameraEngine.asFrameSource()

    fun setStreamConfigChangeListener(listener: ((CameraResolution, Int) -> Unit)?) {
        cameraEngine.setStreamConfigChangeListener(listener)
    }

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var activeSurfaceTexture: SurfaceTexture? = null

    init {
        observeEngineState()
        loadInitialPreferences()
    }

    private fun loadInitialPreferences() {
        viewModelScope.launch {
            try {
                val prefs = settingsRepository.preferencesFlow.first()
                cameraEngine.setTargetLens(prefs.defaultLens)
                val active = cameraEngine.activeCamera.value
                if (active != null) {
                    if (active.supportedResolutions.any { it == prefs.preferredResolution }) {
                        cameraEngine.setResolution(prefs.preferredResolution)
                    }
                    if (active.supportedFpsRanges.any { it == prefs.preferredFps }) {
                        cameraEngine.setFpsRange(prefs.preferredFps)
                    }
                }
                _uiState.update { it.copy(activeLens = prefs.defaultLens) }
            } catch (e: Exception) {
                // Default settings used
            }
        }
    }

    private fun observeEngineState() {
        viewModelScope.launch {
            cameraEngine.status.collect { status ->
                _uiState.update { it.copy(sessionStatus = status) }
            }
        }

        viewModelScope.launch {
            cameraEngine.availableCameras.collect { cameras ->
                _uiState.update { it.copy(availableCameras = cameras) }
            }
        }

        viewModelScope.launch {
            cameraEngine.activeCamera.collect { camera ->
                _uiState.update {
                    it.copy(
                        activeCamera = camera,
                        activeLens = camera?.lensFacing ?: it.activeLens,
                        supportedResolutions = camera?.supportedResolutions ?: emptyList(),
                        supportedFpsRanges = camera?.supportedFpsRanges ?: emptyList(),
                        maxZoomRatio = camera?.maxDigitalZoom ?: 1.0f
                    )
                }
            }
        }

        viewModelScope.launch {
            cameraEngine.currentResolution.collect { res ->
                _uiState.update { it.copy(currentResolution = res) }
            }
        }

        viewModelScope.launch {
            cameraEngine.currentFpsRange.collect { fps ->
                _uiState.update { it.copy(currentFpsRange = fps) }
            }
        }

        viewModelScope.launch {
            cameraEngine.zoomRatio.collect { zoom ->
                _uiState.update { it.copy(zoomRatio = zoom) }
            }
        }

        viewModelScope.launch {
            cameraEngine.focusMode.collect { mode ->
                _uiState.update { it.copy(focusMode = mode) }
            }
        }
    }

    fun onPermissionResult(isGranted: Boolean) {
        _uiState.update { it.copy(isPermissionGranted = isGranted) }
        if (isGranted) {
            cameraEngine.refreshCapabilities()
            activeSurfaceTexture?.let { surfaceTexture ->
                cameraEngine.start(surfaceTexture)
            }
        } else {
            _uiState.update { it.copy(sessionStatus = CameraSessionStatus.PermissionRequired) }
        }
    }

    fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture) {
        activeSurfaceTexture = surfaceTexture
        if (_uiState.value.isPermissionGranted) {
            cameraEngine.start(surfaceTexture)
        } else {
            _uiState.update { it.copy(sessionStatus = CameraSessionStatus.PermissionRequired) }
        }
    }

    fun onSurfaceTextureDestroyed() {
        activeSurfaceTexture = null
        cameraEngine.stopPreview()
    }

    fun toggleCameraLens() {
        val nextLens = if (_uiState.value.activeLens == LensFacing.BACK) {
            LensFacing.FRONT
        } else {
            LensFacing.BACK
        }
        cameraEngine.setTargetLens(nextLens)
        _uiState.update { it.copy(activeLens = nextLens) }
    }

    fun selectResolution(resolution: CameraResolution) {
        cameraEngine.setResolution(resolution)
        _uiState.update { it.copy(isResolutionSheetOpen = false) }
    }

    fun selectFps(fpsRange: FpsRange) {
        cameraEngine.setFpsRange(fpsRange)
        _uiState.update { it.copy(isFpsSheetOpen = false) }
    }

    fun setZoom(zoom: Float) {
        cameraEngine.setZoom(zoom)
        _uiState.update { it.copy(zoomRatio = zoom) }
    }

    fun cycleFocusMode() {
        val nextMode = when (_uiState.value.focusMode) {
            FocusMode.CONTINUOUS_VIDEO -> FocusMode.AUTO
            FocusMode.AUTO -> FocusMode.LOCKED
            FocusMode.LOCKED -> FocusMode.CONTINUOUS_VIDEO
        }
        cameraEngine.setFocusMode(nextMode)
        _uiState.update { it.copy(focusMode = nextMode) }
    }

    fun triggerTapToFocus(normX: Float, normY: Float, screenX: Float, screenY: Float) {
        cameraEngine.triggerTapToFocus(normX, normY)
        _uiState.update { it.copy(tapReticlePosition = PointF(screenX, screenY)) }

        // Automatically hide the focus reticle after 1.5 seconds
        viewModelScope.launch {
            delay(1500L)
            _uiState.update { it.copy(tapReticlePosition = null) }
        }
    }

    fun toggleResolutionSheet(isOpen: Boolean) {
        _uiState.update { it.copy(isResolutionSheetOpen = isOpen) }
    }

    fun toggleFpsSheet(isOpen: Boolean) {
        _uiState.update { it.copy(isFpsSheetOpen = isOpen) }
    }

    fun toggleZoomControl() {
        _uiState.update { it.copy(isZoomControlVisible = !it.isZoomControlVisible) }
    }

    fun retryCamera() {
        activeSurfaceTexture?.let { surfaceTexture ->
            cameraEngine.start(surfaceTexture)
        }
    }

    override fun onCleared() {
        super.onCleared()
        cameraEngine.stop()
    }
}
