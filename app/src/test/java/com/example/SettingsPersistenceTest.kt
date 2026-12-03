package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.data.model.AppThemeMode
import com.example.pocketcam.data.preferences.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsPersistenceTest {

    @Test
    fun settingsRepository_persistsAndRetrievesPreferences() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = SettingsRepository(context)

        // Read defaults
        val defaultPrefs = repository.preferencesFlow.first()
        assertEquals(LensFacing.BACK, defaultPrefs.defaultLens)
        assertEquals(1920, defaultPrefs.preferredResolution.width)
        assertEquals(1080, defaultPrefs.preferredResolution.height)
        assertTrue(defaultPrefs.keepScreenOn)
        assertEquals(AppThemeMode.SYSTEM, defaultPrefs.themeMode)

        // Update preferences
        repository.updateDefaultLens(LensFacing.FRONT)
        repository.updatePreferredResolution(CameraResolution(1280, 720))
        repository.updatePreferredFps(FpsRange(60, 60))
        repository.updateKeepScreenOn(false)
        repository.updateThemeMode(AppThemeMode.LIGHT)

        val lightPrefs = repository.preferencesFlow.first()
        assertEquals(AppThemeMode.LIGHT, lightPrefs.themeMode)

        repository.updateThemeMode(AppThemeMode.DARK)

        val updatedPrefs = repository.preferencesFlow.first()
        assertEquals(LensFacing.FRONT, updatedPrefs.defaultLens)
        assertEquals(1280, updatedPrefs.preferredResolution.width)
        assertEquals(720, updatedPrefs.preferredResolution.height)
        assertEquals(60, updatedPrefs.preferredFps.max)
        assertEquals(false, updatedPrefs.keepScreenOn)
        assertEquals(AppThemeMode.DARK, updatedPrefs.themeMode)
    }
}
