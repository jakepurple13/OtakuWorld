/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: the "From the detector" mask of LemonMTL's
 * ai/LayoutDetector.kt (object TextMask), as ai/AnimeTextDetector.kt builds it:
 * no instance planes, the ink inside each upright text box. Instance planes,
 * balloon clipping, turned boxes, the user-drawn-box path, the bitmap round trip
 * and the log lines are dropped; the mask stays a BooleanArray.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.PixelImage
import kotlin.math.abs
import kotlin.math.roundToInt

/** A page mask at [TextMask.SCALE]: true where lettering is. */
internal class PageMask(val width: Int, val height: Int, val bits: BooleanArray)

internal object TextMask {
    const val SCALE = 0.5f

    /** Ink is a cell whose 3x3 average luma is this far from the box background. */
    private const val INK_DELTA = 26
    /** Strokes were found and written into the mask. */
    private const val INK_STAMPED = 1
    /** The box has no strokes of its own. */
    private const val INK_NONE = 0
    /** The ink test cannot separate the lettering from its background. */
    private const val INK_INDISTINCT = 2
    /** How far the local paper search looks, in half-scale cells (16 page px). */
    private const val INK_WINDOW = 8
    /** A cell this dark can be part of a drawn line. */
    private const val LINE_LUMA = 160
    /**
     * A dark run this long along one axis, no thicker than [LINE_THICK] across,
     * is a drawn line. A panel rule or a frame border runs for hundreds of
     * pixels, while a kanji stroke is 40-60 px.
     */
    private const val LINE_RUN = 64
    private const val LINE_THICK = 4
    /**
     * The most of a box that may count as ink. It rejects a blank patch of tone;
     * 0.7 rather than 0.5 so a box with dense glyphs still counts.
     */
    private const val INK_MAX_FRACTION = 0.7
    /** Components smaller than this are screentone dots, not strokes. */
    private const val MIN_STROKE_CELLS = 4
    private const val MIN_STROKE_SPAN = 2

    /**
     * The ink inside every detected box, at half page scale, lightly closed, with
     * drawn lines kept out. Null when no box holds strokes.
     *
     * A detected box hugs its lettering, so its own border is ink and the ring
     * just outside it is the page's background.
     */
    fun build(source: PixelImage, inkBoxes: List<Box>): PageMask? {
        if (inkBoxes.isEmpty()) return null
        val width = (source.width * SCALE).roundToInt().coerceAtLeast(1)
        val height = (source.height * SCALE).roundToInt().coerceAtLeast(1)
        val bits = BooleanArray(width * height)
        val pagePixels = source.argb
        var stamped = false
        for (box in inkBoxes) {
            val inked = stampBoxInk(pagePixels, source.width, source.height, box, bits, width, height)
            if (inked == INK_STAMPED) stamped = true
        }
        if (!stamped) return null

        // A light close only: four page pixels closes the gaps between strokes
        // and stops short of the balloon line.
        var current = morph(bits, width, height, 3, dilate = true)
        // Dilation can bridge lettering into a panel border or a frame the text
        // touches; clearing the drawn line's cells leaves the line standing.
        current = withoutThinLines(current, pagePixels, source.width, source.height, width, height)
        return PageMask(width, height, current)
    }

    /**
     * Cells that belong to a drawn line, cleared from the mask. A line is dark,
     * long along one axis and thin across it, measured at page resolution: a
     * border is 3-4 px thick, a glyph stroke 6-10 px.
     */
    private fun withoutThinLines(
        bits: BooleanArray,
        pagePixels: IntArray,
        sourceWidth: Int,
        sourceHeight: Int,
        width: Int,
        height: Int,
    ): BooleanArray {
        val pageSize = sourceWidth * sourceHeight
        val dark = BooleanArray(pageSize)
        for (index in 0 until pageSize) {
            if (luma(pagePixels[index]) <= LINE_LUMA) dark[index] = true
        }
        val horizontal = IntArray(pageSize)
        val vertical = IntArray(pageSize)
        for (y in 0 until sourceHeight) {
            var run = 0
            for (x in 0 until sourceWidth) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                horizontal[index] = run
            }
            run = 0
            for (x in sourceWidth - 1 downTo 0) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                horizontal[index] += run - 1
            }
        }
        for (x in 0 until sourceWidth) {
            var run = 0
            for (y in 0 until sourceHeight) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                vertical[index] = run
            }
            run = 0
            for (y in sourceHeight - 1 downTo 0) {
                val index = y * sourceWidth + x
                run = if (dark[index]) run + 1 else 0
                vertical[index] += run - 1
            }
        }
        for (y in 0 until height) {
            for (x in 0 until width) {
                val cell = y * width + x
                if (!bits[cell]) continue
                val px = ((x + 0.5f) / SCALE).toInt().coerceIn(0, sourceWidth - 1)
                val py = ((y + 0.5f) / SCALE).toInt().coerceIn(0, sourceHeight - 1)
                val index = py * sourceWidth + px
                if (!dark[index]) continue
                val across = horizontal[index]
                val down = vertical[index]
                val line = (across >= LINE_RUN && down <= LINE_THICK) ||
                    (down >= LINE_RUN && across <= LINE_THICK)
                if (line) bits[cell] = false
            }
        }
        return bits
    }

    /**
     * Stamps the ink inside one box into [bits]. A blank patch of tone lights up
     * all over, so a box whose "ink" covers most of its area is rejected, and
     * only stroke-sized components survive.
     */
    private fun stampBoxInk(
        pixels: IntArray,
        sourceWidth: Int,
        sourceHeight: Int,
        box: Box,
        bits: BooleanArray,
        width: Int,
        height: Int,
    ): Int {
        val left = (box.left * SCALE).roundToInt().coerceIn(0, width - 1)
        val top = (box.top * SCALE).roundToInt().coerceIn(0, height - 1)
        val right = (box.right * SCALE).roundToInt().coerceIn(left + 1, width)
        val bottom = (box.bottom * SCALE).roundToInt().coerceIn(top + 1, height)
        val boxWidth = right - left
        val boxHeight = bottom - top
        if (boxWidth < 4 || boxHeight < 4) return INK_NONE

        val luma = IntArray(boxWidth * boxHeight) { index ->
            val x = left + index % boxWidth
            val y = top + index / boxWidth
            averageLuma(pixels, sourceWidth, sourceHeight, x, y)
        }

        // Background: the ring just outside the box (the white inside the balloon).
        val border = ArrayList<Int>((boxWidth + boxHeight) * 2)
        val margin = 3
        for (y in (top - margin) until (bottom + margin)) {
            for (x in (left - margin) until (right + margin)) {
                val inside = x >= left && x < right && y >= top && y < bottom
                if (inside) continue
                if (x !in 0 until width || y !in 0 until height) continue
                border += averageLuma(pixels, sourceWidth, sourceHeight, x, y)
            }
        }
        if (border.size < 8) return INK_NONE
        border.sort()
        val background = border[border.size / 2]

        var ink = inkAgainst(luma, background)
        var fraction = share(ink)
        // One background cannot serve a box whose lettering straddles two of
        // them (screentone above, paper below): read the paper per cell instead
        // and keep what is darker than it.
        if (fraction > INK_MAX_FRACTION) {
            val retry = inkAgainstPaper(luma, localPaper(luma, boxWidth, boxHeight))
            val retryFraction = share(retry)
            if (retryFraction < fraction) {
                ink = retry
                fraction = retryFraction
            }
        }
        if (fraction < 0.005 || fraction > INK_MAX_FRACTION) return INK_INDISTINCT

        // Dots are noise, strokes are large: keep only big components. Long
        // components stay: a column of vertical lettering is that shape, and
        // drawn lines are kept out by withoutThinLines.
        val keep = BooleanArray(ink.size)
        val visited = BooleanArray(ink.size)
        val stack = IntArray(ink.size)
        for (start in ink.indices) {
            if (!ink[start] || visited[start]) continue
            var stackTop = 0
            stack[stackTop++] = start
            visited[start] = true
            val members = ArrayList<Int>()
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var maxY = Int.MIN_VALUE
            while (stackTop > 0) {
                val index = stack[--stackTop]
                members += index
                val x = index % boxWidth
                val y = index / boxWidth
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until boxHeight) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until boxWidth) continue
                        val next = ny * boxWidth + nx
                        if (ink[next] && !visited[next]) {
                            visited[next] = true
                            stack[stackTop++] = next
                        }
                    }
                }
            }
            val span = maxOf(maxX - minX + 1, maxY - minY + 1)
            if (members.size < MIN_STROKE_CELLS || span < MIN_STROKE_SPAN) continue
            for (index in members) keep[index] = true
        }

        var stamped = false
        for (y in 0 until boxHeight) {
            for (x in 0 until boxWidth) {
                if (!keep[y * boxWidth + x]) continue
                bits[(top + y) * width + left + x] = true
                stamped = true
            }
        }
        return if (stamped) INK_STAMPED else INK_NONE
    }

    /** Anything far enough from [background] either way, so white lettering on dark art is ink too. */
    private fun inkAgainst(luma: IntArray, background: Int): BooleanArray {
        val ink = BooleanArray(luma.size)
        for (index in luma.indices) {
            if (abs(luma[index] - background) > INK_DELTA) ink[index] = true
        }
        return ink
    }

    /** What is darker than the paper around it, from a per-cell paper estimate. */
    private fun inkAgainstPaper(luma: IntArray, paper: IntArray): BooleanArray {
        val ink = BooleanArray(luma.size)
        for (index in luma.indices) {
            if (paper[index] - luma[index] > INK_DELTA) ink[index] = true
        }
        return ink
    }

    /** The share of cells [ink] lights up. */
    private fun share(ink: BooleanArray): Double {
        if (ink.isEmpty()) return 0.0
        var hit = 0
        for (bit in ink) if (bit) hit++
        return hit.toDouble() / ink.size
    }

    /**
     * The brightest luma within [INK_WINDOW] cells of each cell: the paper under
     * a glyph. A separable max pass.
     */
    private fun localPaper(luma: IntArray, width: Int, height: Int): IntArray {
        val horizontal = IntArray(luma.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var best = 0
                val from = (x - INK_WINDOW).coerceAtLeast(0)
                val to = (x + INK_WINDOW).coerceAtMost(width - 1)
                for (nx in from..to) {
                    val value = luma[row + nx]
                    if (value > best) best = value
                }
                horizontal[row + x] = best
            }
        }
        val paper = IntArray(luma.size)
        for (y in 0 until height) {
            val from = (y - INK_WINDOW).coerceAtLeast(0)
            val to = (y + INK_WINDOW).coerceAtMost(height - 1)
            for (x in 0 until width) {
                var best = 0
                for (ny in from..to) {
                    val value = horizontal[ny * width + x]
                    if (value > best) best = value
                }
                paper[y * width + x] = best
            }
        }
        return paper
    }

    private fun luma(color: Int): Int =
        (((color shr 16) and 0xFF) * 54 + ((color shr 8) and 0xFF) * 183 + (color and 0xFF) * 19) shr 8

    /** 3x3 average luma at a half-scale cell, from the full-resolution page. */
    private fun averageLuma(pixels: IntArray, width: Int, height: Int, x: Int, y: Int): Int {
        val cx = ((x + 0.5f) / SCALE).toInt().coerceIn(0, width - 1)
        val cy = ((y + 0.5f) / SCALE).toInt().coerceIn(0, height - 1)
        var sum = 0
        for (dy in -1..1) {
            val py = (cy + dy).coerceIn(0, height - 1)
            for (dx in -1..1) {
                val px = (cx + dx).coerceIn(0, width - 1)
                sum += luma(pixels[py * width + px])
            }
        }
        return sum / 9
    }

    /** Separable square morphology; fast enough for a half-scale page. */
    private fun morph(
        source: BooleanArray,
        width: Int,
        height: Int,
        radius: Int,
        dilate: Boolean,
    ): BooleanArray {
        val horizontal = BooleanArray(source.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var value = !dilate
                var offset = x - radius
                while (offset <= x + radius) {
                    val ix = offset.coerceIn(0, width - 1)
                    val hit = source[row + ix]
                    if (dilate && hit) {
                        value = true
                        break
                    }
                    if (!dilate && !hit) {
                        value = false
                        break
                    }
                    offset++
                }
                horizontal[row + x] = value
            }
        }
        val vertical = BooleanArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var value = !dilate
                var offset = y - radius
                while (offset <= y + radius) {
                    val iy = offset.coerceIn(0, height - 1)
                    val hit = horizontal[iy * width + x]
                    if (dilate && hit) {
                        value = true
                        break
                    }
                    if (!dilate && !hit) {
                        value = false
                        break
                    }
                    offset++
                }
                vertical[y * width + x] = value
            }
        }
        return vertical
    }
}
