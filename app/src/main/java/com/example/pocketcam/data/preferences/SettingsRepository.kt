package com.example.pocketcam.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.data.model.AppThemeMode
import com.example.pocketcam.data.model.PocketCamPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.pocketCamDataStore: DataStore<Preferences> by preferencesDataStore(name = "pocketcam_preferences")

class SettingsRepository(private val context: Context) {

    private object PreferencesKeys {
        val DEFAULT_LENS = stringPreferencesKey("default_lens")
        val RES_WIDTH = intPreferencesKey("preferred_res_width")
        val RES_HEIGHT = intPreferencesKey("preferred_res_height")
        val FPS_MIN = intPreferencesKey("preferred_fps_min")
        val FPS_MAX = intPreferencesKey("preferred_fps_max")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<PocketCamPreferences> = context.pocketCamDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val lensName = preferences[PreferencesKeys.DEFAULT_LENS] ?: LensFacing.BACK.name
            val lens = try {
                LensFacing.valueOf(lensName)
            } catch (e: Exception) {
                LensFacing.BACK
            }

            val width = preferences[PreferencesKeys.RES_WIDTH] ?: 1920
            val height = preferences[PreferencesKeys.RES_HEIGHT] ?: 1080
            val fpsMin = preferences[PreferencesKeys.FPS_MIN] ?: 30
            val fpsMax = preferences[PreferencesKeys.FPS_MAX] ?: 30
            val keepScreenOn = preferences[PreferencesKeys.KEEP_SCREEN_ON] ?: true
            val themeModeName = preferences[PreferencesKeys.THEME_MODE] ?: AppThemeMode.SYSTEM.name
            val themeMode = try {
                AppThemeMode.valueOf(themeModeName)
            } catch (_: Exception) {
                AppThemeMode.SYSTEM
            }

            PocketCamPreferences(
                defaultLens = lens,
                preferredResolution = CameraResolution(width, height),
                preferredFps = FpsRange(fpsMin, fpsMax),
                keepScreenOn = keepScreenOn,
                themeMode = themeMode
            )
        }

    suspend fun updateDefaultLens(lens: LensFacing) {
        context.pocketCamDataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_LENS] = lens.name
        }
    }

    suspend fun updatePreferredResolution(resolution: CameraResolution) {
        context.pocketCamDataStore.edit { preferences ->
            preferences[PreferencesKeys.RES_WIDTH] = resolution.width
            preferences[PreferencesKeys.RES_HEIGHT] = resolution.height
        }
    }

    suspend fun updatePreferredFps(fps: FpsRange) {
        context.pocketCamDataStore.edit { preferences ->
            preferences[PreferencesKeys.FPS_MIN] = fps.min
            preferences[PreferencesKeys.FPS_MAX] = fps.max
        }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.pocketCamDataStore.edit { preferences ->
            preferences[PreferencesKeys.KEEP_SCREEN_ON] = enabled
        }
    }

    suspend fun updateThemeMode(mode: AppThemeMode) {
        context.pocketCamDataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME_MODE] = mode.name
        }
    }
}
