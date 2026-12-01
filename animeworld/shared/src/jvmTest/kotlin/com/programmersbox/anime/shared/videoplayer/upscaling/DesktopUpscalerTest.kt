package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopUpscalerTest {
    @Test
    fun allEffectsCompile() {
        // touching each lazy RuntimeEffect must not throw
        DesktopUpscaler.warmUp()
    }

    @Test
    fun flatImageStaysFlat() {
        val flat = solid(64, 36, 0xFF3366AA.toInt())
        for (m in Upscaling.entries) {
            val out = DesktopUpscaler.render(m, flat, 192, 108)
            assertTrue(maxChannelDelta(out, 0xFF3366AA.toInt()) <= 2, "$m changed a flat image")
        }
    }

    @Test
    fun fsrAndAnime4kSharpenEdges() {
        val edge = blackLineOnWhite(64, 36) // 1 px vertical black line at x = 32
        val off = edgeContrast(DesktopUpscaler.render(Upscaling.Off, edge, 192, 108))
        assertTrue(edgeContrast(DesktopUpscaler.render(Upscaling.Fsr, edge, 192, 108)) > off)
        assertTrue(edgeContrast(DesktopUpscaler.render(Upscaling.Anime4k, edge, 192, 108)) > off)
    }

    @Test
    fun easuHandlesSourceSizeChange() {
        val a = DesktopUpscaler.render(Upscaling.Fsr, blackLineOnWhite(64, 36), 192, 108)
        val b = DesktopUpscaler.render(Upscaling.Fsr, blackLineOnWhite(128, 72), 192, 108)
        assertEquals(192, a.width)
        assertEquals(192, b.width)
        // line stays centered for both source sizes
        assertEquals(darkestColumn(a), darkestColumn(b), absoluteTolerance = 2f)
    }

    @Test
    fun easuFollowsLetterboxedDst() {
        val src = blackLineOnWhite(64, 36)
        val unboxed = darkestColumn(DesktopUpscaler.render(Upscaling.Fsr, src, 192, 108))
        // Same 192x108 picture drawn at (40, 20) inside a bigger, letterboxed surface.
        val surface = Surface.makeRasterN32Premul(272, 148)
        surface.canvas.clear(Color.WHITE)
        val dst = Rect.makeXYWH(40f, 20f, 192f, 108f)
        Paint().use { paint ->
            paint.shader = DesktopUpscaler.baseShader(Upscaling.Fsr, src, dst)
            surface.canvas.drawRect(dst, paint)
        }
        val boxed = surface.makeImageSnapshot()
        val y = 20 + 54
        val bitmap = pixels(boxed)
        val darkest = (0 until boxed.width).minBy { luma(bitmap.getColor(it, y)) }
        assertEquals(unboxed + 40f, darkest.toFloat(), absoluteTolerance = 1f)
    }

    private fun solid(w: Int, h: Int, color: Int): Image {
        val surface = Surface.makeRasterN32Premul(w, h)
        surface.canvas.clear(color)
        return surface.makeImageSnapshot()
    }

    private fun blackLineOnWhite(w: Int, h: Int): Image {
        val surface = Surface.makeRasterN32Premul(w, h)
        surface.canvas.clear(Color.WHITE)
        val x = w / 2f
        surface.canvas.drawRect(Rect.makeLTRB(x, 0f, x + 1f, h.toFloat()), Paint().apply { color = Color.BLACK })
        return surface.makeImageSnapshot()
    }

    private fun pixels(image: Image): Bitmap {
        val bitmap = Bitmap()
        bitmap.allocN32Pixels(image.width, image.height)
        check(image.readPixels(bitmap)) { "readPixels failed" }
        return bitmap
    }

    private fun maxChannelDelta(image: Image, expected: Int): Int {
        val bitmap = pixels(image)
        var max = 0
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val c = bitmap.getColor(x, y)
            max = maxOf(
                max,
                abs(Color.getA(c) - Color.getA(expected)),
                abs(Color.getR(c) - Color.getR(expected)),
                abs(Color.getG(c) - Color.getG(expected)),
                abs(Color.getB(c) - Color.getB(expected)),
            )
        }
        return max
    }

    private fun luma(c: Int): Float = 0.299f * Color.getR(c) + 0.587f * Color.getG(c) + 0.114f * Color.getB(c)

    /** Max luma difference between neighbouring pixels on the middle row. */
    private fun edgeContrast(image: Image): Float {
        val bitmap = pixels(image)
        val y = image.height / 2
        var max = 0f
        for (x in 1 until image.width) {
            max = maxOf(max, abs(luma(bitmap.getColor(x, y)) - luma(bitmap.getColor(x - 1, y))))
        }
        return max
    }

    private fun darkestColumn(image: Image): Float {
        val bitmap = pixels(image)
        val y = image.height / 2
        return (0 until image.width).minBy { luma(bitmap.getColor(it, y)) }.toFloat()
    }
}
