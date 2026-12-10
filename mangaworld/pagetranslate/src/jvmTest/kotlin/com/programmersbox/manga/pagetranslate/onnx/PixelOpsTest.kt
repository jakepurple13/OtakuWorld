package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.PixelImage
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PixelOpsTest {

    // 3 x 2:  1 2 3
    //         4 5 6
    private val image = PixelImage(3, 2, intArrayOf(1, 2, 3, 4, 5, 6))

    @Test
    fun crop_clipsToImage() {
        val crop = image.crop(Box(1f, -5f, 10f, 10f), minSide = 1)!!
        assertEquals(2, crop.width)
        assertEquals(2, crop.height)
        assertContentEquals(intArrayOf(2, 3, 5, 6), crop.argb)
    }

    @Test
    fun crop_tooSmallIsNull() {
        assertNull(image.crop(Box(0f, 0f, 3f, 1f), minSide = 2))
    }

    @Test
    fun rotatedCounterClockwise_topRightBecomesTopLeft() {
        val turned = image.rotatedCounterClockwise()
        // 3 6
        // 2 5
        // 1 4
        assertEquals(2, turned.width)
        assertEquals(3, turned.height)
        assertContentEquals(intArrayOf(3, 6, 2, 5, 1, 4), turned.argb)
    }

    @Test
    fun resized_sameSizeKeepsPixelsAndHalfBlends() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val strip = PixelImage(2, 1, intArrayOf(black, white))
        assertContentEquals(strip.argb, strip.resized(2, 1).argb)
        // One output pixel samples the midpoint: a mid grey.
        assertEquals(0xFF808080.toInt(), strip.resized(1, 1).argb.single())
    }
}
