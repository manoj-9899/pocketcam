package com.example.pocketcam.core.camera

import android.content.Context
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager

class AutoFitTextureView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : TextureView(context, attrs, defStyle) {

    private var ratioWidth = 0
    private var ratioHeight = 0
    private var sensorOrientation = 90
    private var lastDisplayRotation = -1

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (width > 0 && height > 0) {
                val rotation = currentDisplayRotation()
                if (rotation != lastDisplayRotation) {
                    configureTransform(width, height)
                }
            }
        }
    }

    fun setAspectRatio(width: Int, height: Int, sensorOrientation: Int = 90) {
        if (width < 0 || height < 0) {
            throw IllegalArgumentException("Size cannot be negative.")
        }
        val changed = ratioWidth != width ||
            ratioHeight != height ||
            this.sensorOrientation != sensorOrientation
        if (changed) {
            ratioWidth = width
            ratioHeight = height
            this.sensorOrientation = sensorOrientation
            if (this.width > 0 && this.height > 0) {
                configureTransform(this.width, this.height)
            }
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            configureTransform(w, h)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        dm?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        if (width > 0 && height > 0) {
            configureTransform(width, height)
        }
    }

    override fun onDetachedFromWindow() {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        dm?.unregisterDisplayListener(displayListener)
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        if (width > 0 && height > 0) {
            configureTransform(width, height)
        }
    }

    fun configureTransform(viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0 || ratioWidth <= 0 || ratioHeight <= 0) {
            return
        }

        val displayRotation = currentDisplayRotation()
        lastDisplayRotation = displayRotation
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val swapForNatural = (sensorOrientation % 180) != 0
        val naturalWidth = if (swapForNatural) ratioHeight.toFloat() else ratioWidth.toFloat()
        val naturalHeight = if (swapForNatural) ratioWidth.toFloat() else ratioHeight.toFloat()
        val bufferRect = RectF(0f, 0f, naturalWidth, naturalHeight)
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()

        bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
        matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)

        if (displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270) {
            val scale = maxOf(
                viewHeight.toFloat() / naturalWidth,
                viewWidth.toFloat() / naturalHeight
            )
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate((90 * (displayRotation - 2)).toFloat(), centerX, centerY)
        } else {
            val scale = maxOf(
                viewWidth.toFloat() / naturalWidth,
                viewHeight.toFloat() / naturalHeight
            )
            matrix.postScale(scale, scale, centerX, centerY)
            if (displayRotation == Surface.ROTATION_180) {
                matrix.postRotate(180f, centerX, centerY)
            }
        }

        setTransform(matrix)
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotation(): Int {
        return display?.rotation
            ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?.defaultDisplay?.rotation
            ?: Surface.ROTATION_0
    }
}
