package com.programmersbox.manga.pagetranslate.onnx

import kotlin.test.Test
import kotlin.test.assertEquals

class PaddleDecodeTest {
    /** One step per entry of [best]: that class scores highest. */
    private fun steps(classes: Int, vararg best: Int) = Array(best.size) { i -> FloatArray(classes).also { it[best[i]] = 1f } }

    @Test
    fun spaceClassFollowsTheDictionary() =
        assertEquals("a b", PaddleReader.decode(steps(4, 1, 3, 2), listOf("a", "b")))

    @Test
    fun dictionaryEndingInSpaceReadsItsOwnSpace() =
        assertEquals("a b", PaddleReader.decode(steps(4, 1, 3, 2), listOf("a", "b", " ")))

    @Test
    fun repeatsCollapseAndBlankSeparates() =
        assertEquals("aa", PaddleReader.decode(steps(3, 1, 1, 0, 1), listOf("a", "b")))
}
