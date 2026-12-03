package com.example.pocketcam.core.camera

import android.content.Context
import android.util.AttributeSet
import android.view.TextureView

class AutoFitTextureView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : TextureView(context, attrs, defStyle) {

    private var ratioWidth = 0
    private var ratioHeight = 0

    fun setAspectRatio(width: Int, height: Int) {
        if (width < 0 || height < 0) {
            throw IllegalArgumentException("Size cannot be negative.")
        }
        if (ratioWidth != width || ratioHeight != height) {
            ratioWidth = width
            ratioHeight = height
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)

        if (ratioWidth == 0 || ratioHeight == 0) {
            setMeasuredDimension(width, height)
        } else {
            // Fit aspect ratio within available bounds (Letterbox)
            val viewAspectRatio = width.toFloat() / height.toFloat()
            val targetAspectRatio = ratioWidth.toFloat() / ratioHeight.toFloat()

            if (viewAspectRatio > targetAspectRatio) {
                // View is wider than target ratio: constrain width to fit height
                val calculatedWidth = (height * targetAspectRatio).toInt()
                setMeasuredDimension(calculatedWidth, height)
            } else {
                // View is taller than target ratio: constrain height to fit width
                val calculatedHeight = (width / targetAspectRatio).toInt()
                setMeasuredDimension(width, calculatedHeight)
            }
        }
    }
}
