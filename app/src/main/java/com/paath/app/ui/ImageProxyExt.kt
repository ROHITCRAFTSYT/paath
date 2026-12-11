package com.paath.app.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import kotlin.math.max

/** Longest side kept for OCR: plenty for printed text, and far less memory than a 50 MP photo. */
private const val MAX_SIDE_PX = 2000

/** Converts a captured frame to an upright bitmap, scaled down to at most [MAX_SIDE_PX]. */
fun ImageProxy.toUprightBitmap(): Bitmap {
    val raw = toBitmap()
    val scale = (MAX_SIDE_PX.toFloat() / max(raw.width, raw.height)).coerceAtMost(1f)
    val matrix = Matrix().apply {
        postRotate(imageInfo.rotationDegrees.toFloat())
        postScale(scale, scale)
    }
    val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (upright !== raw) raw.recycle()
    return upright
}
