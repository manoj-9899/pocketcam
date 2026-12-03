package com.example.pocketcam.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketcam.core.camera.CameraCapabilities
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.data.model.PocketCamPreferences
import com.example.pocketcam.data.preferences.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferences: PocketCamPreferences = PocketCamPreferences(),
    val commonResolutions: List<CameraResolution> = listOf(
        CameraResolution(3840, 2160),
        CameraResolution(1920, 1080),
        CameraResolution(1280, 720),
        CameraResolution(640, 480)
    ),
    val commonFpsOptions: List<FpsRange> = listOf(
        FpsRange(60, 60),
        FpsRange(30, 30),
        FpsRange(24, 24),
        FpsRange(15, 30)
    ),
    val isSavedToastVisible: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.preferencesFlow.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
    }

    fun setDefaultLens(lens: LensFacing) {
        viewModelScope.launch {
            settingsRepository.updateDefaultLens(lens)
        }
    }

    fun setPreferredResolution(resolution: CameraResolution) {
        viewModelScope.launch {
            settingsRepository.updatePreferredResolution(resolution)
        }
    }

    fun setPreferredFps(fps: FpsRange) {
        viewModelScope.launch {
            settingsRepository.updatePreferredFps(fps)
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateKeepScreenOn(enabled)
        }
    }
}
