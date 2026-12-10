/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: ported from LemonMTL's render/TextLayoutEngine.kt
 * (the font-size search and line breaking) and the text drawing of
 * render/PageRenderer.kt (inset, centred block, outline then fill) and
 * render/TextFit.kt's scaleAboutCentre for the balloon frame, drawn with
 * Compose's TextMeasurer onto an ImageBitmap instead of android.graphics.
 * Dropped: vertical columns, rotated Latin, per-layer typography/colour/angle/
 * opacity, the size-override slack, hit areas, overflow reporting, font
 * stacks and the frame-sizing helpers of render/TextFit.kt.
 */
package com.programmersbox.manga.pagetranslate.letter

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.lettering
import com.programmersbox.manga.pagetranslate.model.toImageBitmap
import com.programmersbox.manga.pagetranslate.model.toPixelImage
import com.programmersbox.manga.pagetranslate.stage.Letterer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Letters each bubble's [lettering] (the reader's edit, else the
 * translation) into its balloon (shrunk by 12%) or, with no balloon, its
 * text box: uppercase, centred, black with a white outline, at
 * [Letterer.letter]'s `sizeFraction` of the largest size that fits. The
 * paragraph direction follows the text, so Arabic and Hebrew lay out RTL.
 */
class ComposeLetterer(
    private val resolver: FontFamily.Resolver,
    private val density: Density,
) : Letterer {

    override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float): PixelImage =
        withContext(Dispatchers.Default) {
            val measurer = newMeasurer()
            val layouts = bubbles.mapNotNull { layoutFor(it, sizeFraction, measurer) }
            val out = clean.argb.copyOf()
            if (layouts.isEmpty()) return@withContext PixelImage(clean.width, clean.height, out)

            val bitmap = ImageBitmap(clean.width, clean.height)
            CanvasDrawScope().draw(
                density,
                LayoutDirection.Ltr,
                Canvas(bitmap),
                Size(clean.width.toFloat(), clean.height.toFloat()),
            ) {
                drawImage(clean.toImageBitmap())
                for (layout in layouts) {
                    // Fill is explicit: on Android a null drawStyle keeps the previous pass's Stroke on the shared paint.
                    drawText(layout.result, Color.White, layout.topLeft, drawStyle = outline)
                    drawText(layout.result, Color.Black, layout.topLeft, drawStyle = Fill)
                }
            }
            // Only the target boxes are copied back, so nothing outside a
            // balloon changes even when the text overflows at the size floor.
            val drawn = bitmap.toPixelImage().argb
            for (layout in layouts) {
                val x0 = floor(layout.target.left).toInt().coerceIn(0, clean.width)
                val x1 = ceil(layout.target.right).toInt().coerceIn(0, clean.width)
                val y0 = floor(layout.target.top).toInt().coerceIn(0, clean.height)
                val y1 = ceil(layout.target.bottom).toInt().coerceIn(0, clean.height)
                for (y in y0 until y1) {
                    val row = y * clean.width
                    drawn.copyInto(out, row + x0, row + x0, row + x1)
                }
            }
            PixelImage(clean.width, clean.height, out)
        }

    /** The layout [letter] draws for [bubble], or null when it has nothing to draw. */
    internal fun layoutFor(
        bubble: Bubble,
        sizeFraction: Float,
        measurer: TextMeasurer = newMeasurer(),
    ): BubbleLayout? {
        if (bubble.keepOriginal) return null
        val text = bubble.lettering.trim().uppercase()
        if (text.isEmpty()) return null
        val target = bubble.balloon?.let { scaleAboutCentre(it, BALLOON_SCALE) } ?: bubble.text
        val inner = innerFrame(target)
        if (inner.width <= 2f || inner.height <= 2f) return null

        val fitted = fitSize(measurer, text, inner)
        val size = fitted * sizeFraction
        val lines = breakLines(measurer, text, size, inner, allowCharBreak = false)
            .let { if (it.overflow) breakLines(measurer, text, size, inner, allowCharBreak = true) else it }
            .lines

        val result = measurer.measure(lines.joinToString("\n"), blockStyle(size), softWrap = false)
        val topLeft = Offset(
            inner.centerX - result.size.width / 2f,
            inner.centerY - result.size.height / 2f,
        )
        return BubbleLayout(target, size, lines, result, topLeft)
    }

    private fun newMeasurer() = TextMeasurer(resolver, density, LayoutDirection.Ltr)

    private fun lineStyle(sizePx: Float) = TextStyle(
        fontSize = with(density) { sizePx.toSp() },
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        textDirection = TextDirection.Content,
    )

    private fun blockStyle(sizePx: Float) = lineStyle(sizePx).copy(
        textAlign = TextAlign.Center,
        lineHeight = LINE_HEIGHT.em,
    )

    private fun widthOf(measurer: TextMeasurer, text: String, sizePx: Float): Float =
        measurer.measure(text, lineStyle(sizePx), softWrap = false, maxLines = 1).size.width.toFloat()

    /**
     * LemonMTL's `TextLayoutEngine.layout` auto-fit search: binary search
     * between the readable floor and the frame width for the largest size whose
     * words fit without breaking. A text that does not fit even at the floor
     * gets the floor.
     */
    private fun fitSize(measurer: TextMeasurer, text: String, frame: Box): Float {
        var low = MIN_FONT_SIZE
        var high = frame.width.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        var best = MIN_FONT_SIZE
        repeat(FITTING_ITERATIONS) {
            if (high - low > 0.01f) {
                val mid = (low + high) / 2f
                if (!breakLines(measurer, text, mid, frame, allowCharBreak = false).overflow) {
                    best = mid
                    low = mid
                } else {
                    high = mid
                }
            }
        }
        return best
    }

    private class Lines(val lines: List<String>, val overflow: Boolean)

    /** LemonMTL's `layoutHorizontal`: greedy word wrap, hyphenated char break as the last resort. */
    private fun breakLines(
        measurer: TextMeasurer,
        text: String,
        size: Float,
        frame: Box,
        allowCharBreak: Boolean,
    ): Lines {
        val maxWidth = frame.width
        val lines = ArrayList<String>()
        var brokeWord = false
        for (paragraph in text.split('\n')) {
            var current = StringBuilder()
            var currentWidth = 0f
            for (token in tokenize(paragraph)) {
                val tokenWidth = widthOf(measurer, token, size)
                if (current.isNotEmpty() && currentWidth + tokenWidth > maxWidth) {
                    lines += current.toString().trimEnd()
                    current = StringBuilder()
                    currentWidth = 0f
                }
                if (tokenWidth > maxWidth && current.isEmpty()) {
                    if (!allowCharBreak) {
                        brokeWord = true
                        lines += token.trim()
                        continue
                    }
                    val limit = maxWidth - widthOf(measurer, "-", size)
                    for (char in token) {
                        val charWidth = widthOf(measurer, char.toString(), size)
                        if (currentWidth + charWidth > limit && current.isNotEmpty()) {
                            lines += "$current-"
                            current = StringBuilder()
                            currentWidth = 0f
                        }
                        current.append(char)
                        currentWidth += charWidth
                    }
                    continue
                }
                current.append(token)
                currentWidth += tokenWidth
            }
            if (current.isNotEmpty()) lines += current.toString().trimEnd()
        }
        val trimmed = lines.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
        val widest = trimmed.maxOf { widthOf(measurer, it, size) }
        val totalHeight = trimmed.size * size * LINE_HEIGHT
        return Lines(
            trimmed,
            brokeWord || widest > maxWidth + 0.5f || totalHeight > frame.height + 0.5f,
        )
    }

    /** Splits Latin text on spaces, CJK text on every character. */
    private fun tokenize(text: String): List<String> {
        val tokens = ArrayList<String>()
        var buffer = StringBuilder()
        for (char in text) {
            if (char == ' ') {
                if (buffer.isNotEmpty()) {
                    tokens += buffer.toString()
                    buffer = StringBuilder()
                }
                tokens += " "
            } else if (isCjkChar(char)) {
                if (buffer.isNotEmpty()) {
                    tokens += buffer.toString()
                    buffer = StringBuilder()
                }
                tokens += char.toString()
            } else {
                buffer.append(char)
            }
        }
        if (buffer.isNotEmpty()) tokens += buffer.toString()
        return tokens
    }

    private fun isCjkChar(char: Char): Boolean =
        char.code in 0x3040..0x30FF || char.code in 0x4E00..0x9FFF ||
            char.code in 0x3400..0x4DBF || char.code in 0xAC00..0xD7AF ||
            char.code in 0x3000..0x303F

    private companion object {
        const val MIN_FONT_SIZE = 9f
        const val MAX_FONT_SIZE = 300f
        const val FITTING_ITERATIONS = 18
        const val LINE_HEIGHT = 1.2f
        const val BALLOON_SCALE = 0.88f
        const val OUTLINE_PX = 2f

        /** Drawn twice as wide so [OUTLINE_PX] shows outside the glyph, as in LemonMTL. */
        val outline = Stroke(width = OUTLINE_PX * 2f, join = StrokeJoin.Round)

        /** LemonMTL's `PageRenderer.innerFrame`: the outline plus 2% of the short side. */
        fun innerFrame(frame: Box): Box {
            val edge = OUTLINE_PX + minOf(frame.width, frame.height).coerceAtLeast(0f) * 0.02f
            return if (frame.width > edge * 2f && frame.height > edge * 2f) {
                Box(frame.left + edge, frame.top + edge, frame.right - edge, frame.bottom - edge)
            } else {
                frame
            }
        }

        fun scaleAboutCentre(box: Box, scale: Float): Box {
            val halfWidth = box.width * scale / 2f
            val halfHeight = box.height * scale / 2f
            return Box(
                box.centerX - halfWidth,
                box.centerY - halfHeight,
                box.centerX + halfWidth,
                box.centerY + halfHeight,
            )
        }
    }
}

private val Box.width: Float get() = right - left
private val Box.height: Float get() = bottom - top
private val Box.centerX: Float get() = (left + right) / 2f
private val Box.centerY: Float get() = (top + bottom) / 2f

internal class BubbleLayout(
    val target: Box,
    val fontSizePx: Float,
    val lines: List<String>,
    val result: TextLayoutResult,
    val topLeft: Offset,
)
