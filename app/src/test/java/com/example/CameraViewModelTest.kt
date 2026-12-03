package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.pocketcam.core.model.CameraResolution
import com.example.pocketcam.core.model.CameraSessionStatus
import com.example.pocketcam.core.model.FocusMode
import com.example.pocketcam.core.model.FpsRange
import com.example.pocketcam.core.model.LensFacing
import com.example.pocketcam.feature.camera.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CameraViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun cameraViewModel_initialStateAndPermissionHandling() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CameraViewModel(app)

        val initial = viewModel.uiState.value
        assertFalse(initial.isPermissionGranted)
        assertEquals(FocusMode.CONTINUOUS_VIDEO, initial.focusMode)

        // Permission denied
        viewModel.onPermissionResult(false)
        assertEquals(CameraSessionStatus.PermissionRequired, viewModel.uiState.value.sessionStatus)

        // Permission granted
        viewModel.onPermissionResult(true)
        assertTrue(viewModel.uiState.value.isPermissionGranted)
    }

    @Test
    fun cameraViewModel_lensToggleSwitchesFacing() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CameraViewModel(app)

        assertEquals(LensFacing.BACK, viewModel.uiState.value.activeLens)

        viewModel.toggleCameraLens()
        assertEquals(LensFacing.FRONT, viewModel.uiState.value.activeLens)

        viewModel.toggleCameraLens()
        assertEquals(LensFacing.BACK, viewModel.uiState.value.activeLens)
    }

    @Test
    fun cameraViewModel_focusModeCycleTransitions() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CameraViewModel(app)

        assertEquals(FocusMode.CONTINUOUS_VIDEO, viewModel.uiState.value.focusMode)

        viewModel.cycleFocusMode()
        assertEquals(FocusMode.AUTO, viewModel.uiState.value.focusMode)

        viewModel.cycleFocusMode()
        assertEquals(FocusMode.LOCKED, viewModel.uiState.value.focusMode)

        viewModel.cycleFocusMode()
        assertEquals(FocusMode.CONTINUOUS_VIDEO, viewModel.uiState.value.focusMode)
    }

    @Test
    fun cameraViewModel_sheetToggles() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CameraViewModel(app)

        assertFalse(viewModel.uiState.value.isResolutionSheetOpen)
        viewModel.toggleResolutionSheet(true)
        assertTrue(viewModel.uiState.value.isResolutionSheetOpen)

        assertFalse(viewModel.uiState.value.isFpsSheetOpen)
        viewModel.toggleFpsSheet(true)
        assertTrue(viewModel.uiState.value.isFpsSheetOpen)

        assertFalse(viewModel.uiState.value.isZoomControlVisible)
        viewModel.toggleZoomControl()
        assertTrue(viewModel.uiState.value.isZoomControlVisible)
    }
}
