package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.PixelImage
import kotlin.math.min

/*
 * PixelImage stand-ins for the android.graphics.Bitmap calls the LemonMTL readers
 * use: createBitmap (crop), createScaledBitmap with filtering (bilinear resize)
 * and a -90 degree Matrix rotation.
 */

/** [box] clipped to the image, or null when a side is under [minSide] pixels. */
internal fun PixelImage.crop(box: Box, minSide: Int): PixelImage? {
    val left = box.left.toInt().coerceIn(0, width - 1)
    val top = box.top.toInt().coerceIn(0, height - 1)
    val right = box.right.toInt().coerceIn(left + 1, width)
    val bottom = box.bottom.toInt().coerceIn(top + 1, height)
    val w = right - left
    val h = bottom - top
    if (w < minSide || h < minSide) return null
    val out = IntArray(w * h)
    for (y in 0 until h) System.arraycopy(argb, (top + y) * width + left, out, y * w, w)
    return PixelImage(w, h, out)
}

/** Bilinear resize to [newWidth] x [newHeight], sampling at pixel centres. */
internal fun PixelImage.resized(newWidth: Int, newHeight: Int): PixelImage {
    if (newWidth == width && newHeight == height) return this
    val out = IntArray(newWidth * newHeight)
    val scaleX = width.toFloat() / newWidth
    val scaleY = height.toFloat() / newHeight
    val maxX = width - 1
    val maxY = height - 1
    for (dy in 0 until newHeight) {
        val sy = ((dy + 0.5f) * scaleY - 0.5f).coerceIn(0f, maxY.toFloat())
        val y0 = sy.toInt()
        val y1 = min(y0 + 1, maxY)
        val fy = sy - y0
        for (dx in 0 until newWidth) {
            val sx = ((dx + 0.5f) * scaleX - 0.5f).coerceIn(0f, maxX.toFloat())
            val x0 = sx.toInt()
            val x1 = min(x0 + 1, maxX)
            val fx = sx - x0
            val p00 = argb[y0 * width + x0]
            val p10 = argb[y0 * width + x1]
            val p01 = argb[y1 * width + x0]
            val p11 = argb[y1 * width + x1]
            var color = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) {
                val top = ((p00 shr shift) and 0xFF) * (1 - fx) + ((p10 shr shift) and 0xFF) * fx
                val bottom = ((p01 shr shift) and 0xFF) * (1 - fx) + ((p11 shr shift) and 0xFF) * fx
                val value = (top * (1 - fy) + bottom * fy + 0.5f).toInt().coerceIn(0, 255)
                color = color or (value shl shift)
            }
            out[dy * newWidth + dx] = color
        }
    }
    return PixelImage(newWidth, newHeight, out)
}

/** Turned 90 degrees counter-clockwise: the top-right corner becomes the top-left. */
internal fun PixelImage.rotatedCounterClockwise(): PixelImage {
    val out = IntArray(width * height)
    // New size is height x width; new (x, y) comes from old (width - 1 - y, x).
    for (y in 0 until width) {
        for (x in 0 until height) {
            out[y * height + x] = argb[x * width + (width - 1 - y)]
        }
    }
    return PixelImage(height, width, out)
}
