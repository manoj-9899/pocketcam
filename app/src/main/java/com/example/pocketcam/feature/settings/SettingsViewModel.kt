package com.example.pocketcam.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.core.update.AppReleaseInfo
import com.example.pocketcam.core.update.GitHubAppUpdater
import com.example.pocketcam.core.update.UpdateCheckResult
import com.example.pocketcam.data.model.AppThemeMode
import com.example.pocketcam.data.model.PocketCamPreferences
import com.example.pocketcam.data.preferences.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val currentVersion: String) : AppUpdateUiState
    data class Available(val release: AppReleaseInfo) : AppUpdateUiState
    data class Downloading(val release: AppReleaseInfo, val progress: Float) : AppUpdateUiState
    data class ReadyToInstall(val release: AppReleaseInfo, val apkPath: String) : AppUpdateUiState
    data class NeedsInstallPermission(val release: AppReleaseInfo, val apkPath: String) : AppUpdateUiState
    data class Error(val message: String) : AppUpdateUiState
}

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
    val isSavedToastVisible: Boolean = false,
    val updateState: AppUpdateUiState = AppUpdateUiState.Idle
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

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            settingsRepository.updateThemeMode(mode)
        }
    }

    fun checkForUpdates() {
        if (_uiState.value.updateState is AppUpdateUiState.Checking ||
            _uiState.value.updateState is AppUpdateUiState.Downloading
        ) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(updateState = AppUpdateUiState.Checking) }
            when (val result = GitHubAppUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update { it.copy(updateState = AppUpdateUiState.UpToDate(result.currentVersion)) }
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update { it.copy(updateState = AppUpdateUiState.Available(result.release)) }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update { it.copy(updateState = AppUpdateUiState.Error(result.message)) }
                }
            }
        }
    }

    fun downloadAndInstallUpdate(release: AppReleaseInfo) {
        viewModelScope.launch {
            val appContext = getApplication<Application>().applicationContext
            _uiState.update { it.copy(updateState = AppUpdateUiState.Downloading(release, 0f)) }
            val result = GitHubAppUpdater.downloadApk(appContext, release) { progress ->
                _uiState.update { it.copy(updateState = AppUpdateUiState.Downloading(release, progress)) }
            }
            result.fold(
                onSuccess = { apkFile ->
                    val launched = GitHubAppUpdater.launchApkInstaller(appContext, apkFile)
                    _uiState.update {
                        it.copy(
                            updateState = if (launched) {
                                AppUpdateUiState.ReadyToInstall(release, apkFile.absolutePath)
                            } else {
                                AppUpdateUiState.NeedsInstallPermission(release, apkFile.absolutePath)
                            }
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            updateState = AppUpdateUiState.Error(
                                err.localizedMessage ?: "Failed to download update APK."
                            )
                        )
                    }
                }
            )
        }
    }

    fun installDownloadedUpdate(release: AppReleaseInfo, apkPath: String) {
        val file = File(apkPath)
        if (!file.exists()) {
            downloadAndInstallUpdate(release)
            return
        }
        val appContext = getApplication<Application>().applicationContext
        val launched = GitHubAppUpdater.launchApkInstaller(appContext, file)
        _uiState.update {
            it.copy(
                updateState = if (launched) {
                    AppUpdateUiState.ReadyToInstall(release, apkPath)
                } else {
                    AppUpdateUiState.NeedsInstallPermission(release, apkPath)
                }
            )
        }
    }
}
