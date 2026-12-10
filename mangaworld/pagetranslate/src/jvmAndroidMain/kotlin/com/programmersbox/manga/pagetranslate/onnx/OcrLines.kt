/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's domain/OcrLines.kt. [OcrLines.join]
 * is the per-block step that LemonMTL's ai/PaddleOcr.kt does inline.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import kotlin.math.abs

/**
 * Which detected lines belong to a text block, and in what order to read them.
 *
 * A line-level reader (PaddleOCR) finds lines on the page; the app's detector
 * finds blocks. The two must be reconciled: a line belongs to the block whose
 * box holds it, and inside a block the lines are read the way their own shape
 * says — a row of Japanese runs top to bottom, a set of columns right to left.
 */
internal object OcrLines {

    /** A line this much taller than wide is a column, not a row. */
    private const val TALL_RATIO = 1.15f

    /**
     * The lines that belong to [box]: a line whose centre is inside it, or one
     * whose area is at least half inside (a line can stick out of a block's box
     * by a pixel or two after the detector's unclip).
     */
    fun inside(box: Box, lines: List<Box>): List<Box> = lines.filter { line ->
        box.contains(line.centerX, line.centerY) || covered(line, box) >= 0.5f
    }

    private fun covered(line: Box, box: Box): Float {
        val w = minOf(line.right, box.right) - maxOf(line.left, box.left)
        val h = minOf(line.bottom, box.bottom) - maxOf(line.top, box.top)
        if (w <= 0f || h <= 0f) return 0f
        val area = line.width * line.height
        if (area <= 0f) return 0f
        return (w * h) / area
    }

    /**
     * Reading order for the lines of one block.
     *
     * Columns (most lines taller than wide) read right to left, which is the way
     * Japanese sets them; anything else reads top to bottom. Rows that share a
     * band of centre-y are read left to right, so a two-column caption is not
     * interleaved.
     */
    fun order(lines: List<Box>): List<Box> {
        if (lines.size <= 1) return lines
        val tall = lines.count { it.height > it.width * TALL_RATIO }
        if (tall * 2 >= lines.size) {
            return lines.sortedWith(compareByDescending<Box> { it.centerX }.thenBy { it.centerY })
        }
        val medianHeight = lines.map { it.height }.sorted()[lines.size / 2].coerceAtLeast(1f)
        val band = medianHeight * 0.6f
        // Rows are bands of centreY; a line joins the first band it overlaps.
        val rows = ArrayList<MutableList<Box>>()
        for (line in lines.sortedBy { it.centerY }) {
            val row = rows.firstOrNull { existing -> abs(existing.first().centerY - line.centerY) < band }
            if (row != null) row += line else rows += mutableListOf(line)
        }
        return rows.sortedBy { it.minOf { line -> line.centerY } }
            .flatMap { row -> row.sortedBy { it.left } }
    }

    /**
     * The text of [block]: its [lines] read in order and joined with newlines. A
     * line read as blank is dropped so it leaves no empty line in the middle; a
     * block the line detector missed is read whole, so nothing is left blank.
     */
    fun join(block: Box, lines: List<Box>, read: (Box) -> String): String {
        val inside = order(inside(block, lines))
        if (inside.isEmpty()) return read(block).trim()
        return inside.map { read(it).trim() }.filter { it.isNotBlank() }.joinToString("\n")
    }
}
