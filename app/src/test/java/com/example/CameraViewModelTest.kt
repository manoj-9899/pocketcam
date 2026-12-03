package com.example

import android.app.Application
import android.graphics.Matrix
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.pocketcam.core.camera.AutoFitTextureView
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

    @Test
    fun cameraViewModel_defaultsTo1080pAnd30Fps() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CameraViewModel(app)

        assertEquals(CameraResolution(1920, 1080), viewModel.uiState.value.currentResolution)
        assertEquals(FpsRange(30, 30), viewModel.uiState.value.currentFpsRange)
    }

    @Test
    fun autoFitTextureView_fillsContainerWithCenterCropTransform() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val view = AutoFitTextureView(app)
        view.setAspectRatio(1920, 1080, sensorOrientation = 90)

        val widthSpec = View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY)
        view.measure(widthSpec, heightSpec)

        assertEquals(1200, view.measuredWidth)
        assertEquals(2200, view.measuredHeight)

        view.layout(0, 0, 1200, 2200)
        view.configureTransform(1200, 2200)

        val matrix = view.getTransform(null)
        val values = FloatArray(9)
        matrix.getValues(values)
        // Portrait screen (1200x2200) vs 9:16 source (1080x1920):
        // scale = max(1200/1080, 2200/1920) = 2200/1920 (~1.1458)
        // Expected scaleX = (1080 * 2200 / 1920) / 1200 = 1.03125, scaleY = 1.0
        assertEquals(1.03125f, values[Matrix.MSCALE_X], 0.005f)
        assertEquals(1.0f, values[Matrix.MSCALE_Y], 0.005f)
    }
}
