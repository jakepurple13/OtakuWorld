package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import kotlin.test.Test
import kotlin.test.assertEquals

class StageMergeTest {
    @Test
    fun boxOutsideEveryBalloon_isSfx_insideIsNot() {
        val balloon = Box(0f, 0f, 200f, 200f)
        val inside = Box(40f, 40f, 160f, 80f)
        val outside = Box(300f, 300f, 400f, 340f)
        val bubbles = StageMerge.bubbles(listOf(inside, outside), listOf(balloon))
        assertEquals(listOf(false, true), bubbles.map { it.isSfx })
    }
}
