package com.example.pocketcam.feature.connection

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pocketcam.core.camera.AutoFitTextureView
import com.example.pocketcam.core.streaming.PocketCamQrPayload
import com.example.pocketcam.core.streaming.QrConnectionEndpoint
import com.example.ui.theme.PocketCamTheme
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScannerDialog(
    onEndpointScanned: (QrConnectionEndpoint) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = PocketCamTheme.colors
    val context = LocalContext.current

    var statusHint by remember {
        mutableStateOf("Point camera at the QR code in PocketCam Studio on your laptop")
    }
    var isErrorHint by remember { mutableStateOf(false) }
    var previewWidth by remember { mutableIntStateOf(1280) }
    var previewHeight by remember { mutableIntStateOf(720) }
    var sensorOrientation by remember { mutableIntStateOf(90) }
    var activeSurfaceTexture by remember { mutableStateOf<SurfaceTexture?>(null) }

    val qrReader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("qr_scanner_dialog")
        ) {
            val st = activeSurfaceTexture
            DisposableEffect(st) {
                if (st == null) {
                    return@DisposableEffect onDispose { }
                }

                val controller = QrCameraSessionController(
                    context = context,
                    surfaceTexture = st,
                    reader = qrReader,
                    onSizeResolved = { w, h, orient ->
                        previewWidth = w
                        previewHeight = h
                        sensorOrientation = orient
                    },
                    onDecodedText = { raw, releaseThenContinue ->
                        PocketCamQrPayload.parse(raw).fold(
                            onSuccess = { endpoint ->
                                releaseThenContinue {
                                    onEndpointScanned(endpoint)
                                }
                            },
                            onFailure = { err ->
                                isErrorHint = true
                                statusHint = err.message ?: "Not a PocketCam QR code"
                            }
                        )
                    },
                    onError = { msg ->
                        isErrorHint = true
                        statusHint = msg
                    }
                )
                controller.start()

                onDispose {
                    controller.stop()
                }
            }

            AndroidView(
                factory = { ctx ->
                    AutoFitTextureView(ctx).apply {
                        setAspectRatio(previewWidth, previewHeight, sensorOrientation)
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
                                configureTransform(w, h)
                                activeSurfaceTexture = texture
                            }

                            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) {
                                configureTransform(w, h)
                            }

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                activeSurfaceTexture = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
                        }
                    }
                },
                update = { view ->
                    view.setAspectRatio(previewWidth, previewHeight, sensorOrientation)
                    if (view.width > 0 && view.height > 0) {
                        view.configureTransform(view.width, view.height)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Center scanner reticle
            ScannerReticleOverlay(
                accentColor = colors.accent,
                modifier = Modifier.fillMaxSize()
            )

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "  SCAN LAPTOP QR",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable(onClick = onDismiss)
                        .testTag("qr_scanner_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close scanner",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Bottom hint card
            Surface(
                color = colors.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 22.dp)
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (isErrorHint) colors.errorBorder else colors.border,
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = statusHint,
                        color = if (isErrorHint) colors.errorText else colors.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun ScannerReticleOverlay(
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val boxSize = minOf(size.width, size.height) * 0.62f
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f
        val right = left + boxSize
        val bottom = top + boxSize
        val cornerLen = boxSize * 0.14f
        val strokePx = 4.dp.toPx()

        // Dim outside bands
        val scrim = Color.Black.copy(alpha = 0.45f)
        drawRect(scrim, Offset(0f, 0f), androidx.compose.ui.geometry.Size(size.width, top))
        drawRect(scrim, Offset(0f, bottom), androidx.compose.ui.geometry.Size(size.width, size.height - bottom))
        drawRect(scrim, Offset(0f, top), androidx.compose.ui.geometry.Size(left, boxSize))
        drawRect(scrim, Offset(right, top), androidx.compose.ui.geometry.Size(size.width - right, boxSize))

        // Corner brackets
        val corners = listOf(
            Offset(left, top) to Pair(Offset(left + cornerLen, top), Offset(left, top + cornerLen)),
            Offset(right, top) to Pair(Offset(right - cornerLen, top), Offset(right, top + cornerLen)),
            Offset(left, bottom) to Pair(Offset(left + cornerLen, bottom), Offset(left, bottom - cornerLen)),
            Offset(right, bottom) to Pair(Offset(right - cornerLen, bottom), Offset(right, bottom - cornerLen))
        )
        for ((corner, legs) in corners) {
            drawLine(accentColor, corner, legs.first, strokeWidth = strokePx)
            drawLine(accentColor, corner, legs.second, strokeWidth = strokePx)
        }
    }
}

private class QrCameraSessionController(
    private val context: Context,
    private val surfaceTexture: SurfaceTexture,
    private val reader: MultiFormatReader,
    private val onSizeResolved: (Int, Int, Int) -> Unit,
    private val onDecodedText: (String, (() -> Unit) -> Unit) -> Unit,
    private val onError: (String) -> Unit
) {
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var previewSurface: Surface? = null
    private val stopped = AtomicBoolean(false)
    private val found = AtomicBoolean(false)
    private var lastDecodeAttemptMs = 0L

    @SuppressLint("MissingPermission")
    fun start() {
        val t = HandlerThread("PocketCamQrScanner").apply { start() }
        thread = t
        val h = Handler(t.looper)
        handler = h

        h.post {
            if (stopped.get()) return@post
            try {
                val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val cameraId = selectBackCameraId(manager) ?: run {
                    postMain { onError("No compatible camera available for QR scanning.") }
                    return@post
                }
                val chars = manager.getCameraCharacteristics(cameraId)
                val orient = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val chosenSize = selectScanSize(
                    map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
                )
                postMain { onSizeResolved(chosenSize.width, chosenSize.height, orient) }

                surfaceTexture.setDefaultBufferSize(chosenSize.width, chosenSize.height)
                val pSurface = Surface(surfaceTexture)
                previewSurface = pSurface

                val readerImg = ImageReader.newInstance(
                    chosenSize.width,
                    chosenSize.height,
                    ImageFormat.YUV_420_888,
                    2
                )
                imageReader = readerImg
                readerImg.setOnImageAvailableListener({ ir ->
                    val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        if (stopped.get() || found.get()) return@setOnImageAvailableListener
                        val now = System.currentTimeMillis()
                        if (now - lastDecodeAttemptMs < 110L) return@setOnImageAvailableListener
                        lastDecodeAttemptMs = now

                        val yPlane = image.planes[0]
                        val rowStride = yPlane.rowStride
                        val w = image.width
                        val hImg = image.height
                        val buf = yPlane.buffer
                        val yBytes = ByteArray(w * hImg)
                        if (rowStride == w) {
                            buf.get(yBytes)
                        } else {
                            val rowBuf = ByteArray(rowStride)
                            for (r in 0 until hImg) {
                                val remaining = buf.remaining()
                                if (remaining >= rowStride) {
                                    buf.get(rowBuf, 0, rowStride)
                                    System.arraycopy(rowBuf, 0, yBytes, r * w, w)
                                } else if (remaining >= w) {
                                    buf.get(yBytes, r * w, w)
                                }
                            }
                        }

                        val source = PlanarYUVLuminanceSource(yBytes, w, hImg, 0, 0, w, hImg, false)
                        val bitmap = BinaryBitmap(HybridBinarizer(source))
                        val decoded = try {
                            reader.decodeWithState(bitmap)?.text
                        } catch (_: Exception) {
                            null
                        } finally {
                            reader.reset()
                        }

                        if (!decoded.isNullOrBlank()) {
                            onDecodedText(decoded) { proceedOnMain ->
                                if (found.compareAndSet(false, true)) {
                                    releaseCameraResources()
                                    postMain(proceedOnMain)
                                }
                            }
                        }
                    } finally {
                        image.close()
                    }
                }, h)

                manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (stopped.get()) {
                            camera.close()
                            return
                        }
                        cameraDevice = camera
                        createSession(camera, pSurface, readerImg.surface, h)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        cameraDevice = null
                        postMain { onError("Camera error ($error) while opening QR scanner.") }
                    }
                }, h)
            } catch (e: SecurityException) {
                postMain { onError("Camera permission required to scan QR codes.") }
            } catch (e: Exception) {
                postMain { onError("Could not start QR scanner: ${e.message}") }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun createSession(
        camera: CameraDevice,
        pSurface: Surface,
        readerSurface: Surface,
        h: Handler
    ) {
        try {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(pSurface)
                addTarget(readerSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            camera.createCaptureSession(
                listOf(pSurface, readerSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (stopped.get()) {
                            session.close()
                            return
                        }
                        captureSession = session
                        try {
                            session.setRepeatingRequest(builder.build(), null, h)
                        } catch (_: Exception) {
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        postMain { onError("Failed to start QR camera session.") }
                    }
                },
                h
            )
        } catch (e: Exception) {
            postMain { onError("QR capture session failed: ${e.message}") }
        }
    }

    private fun releaseCameraResources() {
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
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
        try {
            previewSurface?.release()
        } catch (_: Exception) {
        }
        previewSurface = null
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        val h = handler
        val t = thread
        val cleanup = Runnable {
            releaseCameraResources()
            t?.quitSafely()
        }
        if (h != null) {
            h.post(cleanup)
        } else {
            cleanup.run()
        }
        handler = null
        thread = null
    }

    private fun postMain(block: () -> Unit) {
        Handler(context.mainLooper).post(block)
    }

    private fun selectBackCameraId(manager: CameraManager): String? {
        for (id in manager.cameraIdList) {
            val facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
            if (facing == CameraCharacteristics.LENS_FACING_BACK) return id
        }
        return manager.cameraIdList.firstOrNull()
    }

    private fun selectScanSize(sizes: List<Size>): Size {
        return sizes.firstOrNull { it.width == 1280 && it.height == 720 }
            ?: sizes.firstOrNull { it.width in 640..1280 && it.height in 480..720 }
            ?: sizes.firstOrNull()
            ?: Size(1280, 720)
    }
}
