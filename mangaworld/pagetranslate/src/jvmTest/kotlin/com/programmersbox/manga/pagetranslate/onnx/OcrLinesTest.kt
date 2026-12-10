/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: cases from LemonMTL's domain/OcrLinesTest, plus the
 * per-block join that LemonMTL's ai/PaddleOcr.kt does inline.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import kotlin.test.Test
import kotlin.test.assertEquals

class OcrLinesTest {

    private fun box(l: Float, t: Float, r: Float, b: Float) = Box(l, t, r, b)

    @Test
    fun ocrLines_lineCentredInBlockBelongsToIt() {
        val block = box(0f, 0f, 100f, 100f)
        val line = box(10f, 10f, 40f, 20f)
        assertEquals(listOf(line), OcrLines.inside(block, listOf(line)))
    }

    @Test
    fun ocrLines_lineThatOnlyTouchesBlockDoesNot() {
        val block = box(0f, 0f, 100f, 100f)
        val line = box(90f, 10f, 200f, 20f)
        assertEquals(emptyList(), OcrLines.inside(block, listOf(line)))
    }

    @Test
    fun ocrLines_lineStraddlingEdgeButMostlyInsideBelongsToIt() {
        val block = box(0f, 0f, 100f, 100f)
        val line = box(-2f, 10f, 90f, 20f)
        assertEquals(listOf(line), OcrLines.inside(block, listOf(line)))
    }

    @Test
    fun ocrLines_rowsReadTopToBottomLeftToRight() {
        val topLeft = box(0f, 0f, 40f, 20f)
        val topRight = box(60f, 0f, 100f, 20f)
        val bottom = box(0f, 40f, 100f, 60f)
        assertEquals(listOf(topLeft, topRight, bottom), OcrLines.order(listOf(bottom, topRight, topLeft)))
    }

    @Test
    fun ocrLines_columnsReadRightToLeft() {
        val right = box(60f, 0f, 90f, 200f)
        val middle = box(30f, 0f, 60f, 200f)
        val left = box(0f, 0f, 30f, 200f)
        assertEquals(listOf(right, middle, left), OcrLines.order(listOf(left, right, middle)))
    }

    @Test
    fun ocrLines_singleLineLeftAsItIs() {
        val line = box(0f, 0f, 10f, 10f)
        assertEquals(listOf(line), OcrLines.order(listOf(line)))
    }

    @Test
    fun ocrLines_joinsVerticalColumnsRightToLeft() {
        val block = box(0f, 0f, 100f, 220f)
        val left = box(10f, 10f, 40f, 210f)
        val right = box(60f, 10f, 90f, 210f)
        val outside = box(300f, 10f, 330f, 210f)
        val read = mapOf(left to " つける ", right to "決着を", outside to "ignored")

        val text = OcrLines.join(block, listOf(left, outside, right)) { read.getValue(it) }

        assertEquals("決着を\nつける", text)
    }

    @Test
    fun ocrLines_joinDropsBlankLines() {
        val block = box(0f, 0f, 100f, 100f)
        val first = box(0f, 0f, 100f, 20f)
        val blank = box(0f, 30f, 100f, 50f)
        val last = box(0f, 60f, 100f, 80f)
        val read = mapOf(first to "Hola,", blank to "  ", last to "¿qué tal?")

        assertEquals("Hola,\n¿qué tal?", OcrLines.join(block, listOf(last, blank, first)) { read.getValue(it) })
    }

    @Test
    fun ocrLines_blockWithNoLinesIsReadWhole() {
        val block = box(0f, 0f, 100f, 100f)
        assertEquals("whole", OcrLines.join(block, emptyList()) { if (it == block) " whole " else "line" })
    }
}
