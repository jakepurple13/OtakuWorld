package com.programmersbox.manga.pagetranslate.onnx

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaddleUnclipTest {

    @Test
    fun unclipDistance_isAreaTimesRatioOverPerimeter() {
        // 400 x 40 line, ratio 1.4: 400 * 40 * 1.4 / 880.
        assertEquals(25.4545f, PaddleReader.unclipDistance(400, 40), 0.001f)
        assertEquals(35f, PaddleReader.unclipDistance(100, 100), 0.001f)
    }

    @Test
    fun unclipDistance_keepsLongLineCropShort() {
        // A 405 x 40 line must stay well under twice its height after the offset on both sides.
        val height = 40 + 2 * PaddleReader.unclipDistance(405, 40)
        assertTrue(height < 100f, "unclipped height $height")
    }
}
