package com.programmersbox.manga.pagetranslate.letter

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComposeLettererTest {

    init {
        // A desktop app registers this when its window starts; a bare JVM test has to.
        @OptIn(InternalComposeUiApi::class)
        registerSkikoComposeImplementation()
    }

    // Density 1 with font scale 1, so 1 sp == 1 px.
    private val letterer = ComposeLetterer(createFontFamilyResolver(), Density(1f))

    // A 120 x 80 balloon; shrunk by 12% about its centre it is 105.6 x 70.4.
    private val balloon = Box(100f, 100f, 220f, 180f)
    private val bubble = Bubble(
        id = 1,
        text = Box(130f, 120f, 190f, 160f),
        balloon = balloon,
        isSfx = false,
        vertical = false,
        translation = "Today we settle this.",
    )

    @Test
    fun letter_fitsInsideBalloon() {
        val layout = assertNotNull(letterer.layoutFor(bubble, 1f))
        val target = layout.target
        assertEquals(107.2f, target.left, 0.01f)
        assertEquals(212.8f, target.right, 0.01f)
        assertEquals(104.8f, target.top, 0.01f)
        assertEquals(175.2f, target.bottom, 0.01f)
        val left = layout.topLeft.x
        val top = layout.topLeft.y
        val right = left + layout.result.size.width
        val bottom = top + layout.result.size.height
        assertTrue(left >= target.left && right <= target.right, "x $left..$right outside $target")
        assertTrue(top >= target.top && bottom <= target.bottom, "y $top..$bottom outside $target")
        assertEquals("TODAY WE SETTLE THIS.", layout.lines.joinToString(" "))
        // The largest size that fits is well above the 9 px floor in a balloon this size.
        assertTrue(layout.fontSizePx > 12f, "fitted ${layout.fontSizePx}")
    }

    @Test
    fun letter_textBoxWhenNoBalloon() {
        val layout = assertNotNull(letterer.layoutFor(bubble.copy(balloon = null), 1f))
        assertEquals(bubble.text, layout.target)
    }

    @Test
    fun letter_blankTranslationSkipped() {
        assertNull(letterer.layoutFor(bubble.copy(translation = "  "), 1f))
    }

    @Test
    fun letter_sizeFractionScales() {
        val full = assertNotNull(letterer.layoutFor(bubble, 1f))
        val scaled = assertNotNull(letterer.layoutFor(bubble, 0.9f))
        val fullSp = full.result.layoutInput.style.fontSize.value
        val scaledSp = scaled.result.layoutInput.style.fontSize.value
        assertEquals(full.fontSizePx, fullSp, 0.01f)
        assertTrue(abs(scaledSp - 0.9f * fullSp) <= 0.5f, "0.9 x $fullSp != $scaledSp")
    }

    @Test
    fun letter_editedLongText_shrinksToFitTheBubble() {
        val machine = assertNotNull(letterer.layoutFor(bubble, 0.9f))
        val long = "Today, at long last, under this grey sky, we settle everything between us for good."
        val edited = assertNotNull(letterer.layoutFor(bubble.copy(edit = long), 0.9f))
        // The edit is lettered, not the translation, and starts smaller to fit.
        assertEquals(long.uppercase(), edited.lines.joinToString(" "))
        assertTrue(edited.fontSizePx < machine.fontSizePx, "${edited.fontSizePx} !< ${machine.fontSizePx}")
        val target = edited.target
        val right = edited.topLeft.x + edited.result.size.width
        val bottom = edited.topLeft.y + edited.result.size.height
        assertTrue(edited.topLeft.x >= target.left && right <= target.right, "x outside $target")
        assertTrue(edited.topLeft.y >= target.top && bottom <= target.bottom, "y outside $target")
    }

    @Test
    fun letter_rtlForArabic() {
        val layout = assertNotNull(letterer.layoutFor(bubble.copy(translation = "سنحسم هذا اليوم"), 1f))
        assertEquals(ResolvedTextDirection.Rtl, layout.result.getParagraphDirection(0))
        val latin = assertNotNull(letterer.layoutFor(bubble, 1f))
        assertEquals(ResolvedTextDirection.Ltr, latin.result.getParagraphDirection(0))
    }

    @Test
    fun letter_leavesOutsidePixelsUntouched() = runTest {
        val grey = 0xFF808080.toInt()
        val page = PixelImage(300, 300, IntArray(300 * 300) { grey })
        val blank = bubble.copy(
            id = 2,
            text = Box(20f, 20f, 80f, 60f),
            balloon = Box(10f, 10f, 90f, 70f),
            translation = "",
        )
        val out = letterer.letter(page, listOf(bubble, blank), 0.9f)

        assertTrue(page.argb.all { it == grey }, "input was mutated")
        assertEquals(page.width, out.width)
        assertEquals(page.height, out.height)
        val target = assertNotNull(letterer.layoutFor(bubble, 0.9f)).target
        val x0 = floor(target.left).toInt()
        val x1 = ceil(target.right).toInt()
        val y0 = floor(target.top).toInt()
        val y1 = ceil(target.bottom).toInt()
        var changedInside = 0
        for (y in 0 until out.height) for (x in 0 until out.width) {
            val p = out.argb[y * out.width + x]
            if (x in x0 until x1 && y in y0 until y1) {
                if (p != grey) changedInside++
            } else {
                assertEquals(grey, p, "pixel ($x, $y) outside $target changed")
            }
        }
        assertTrue(changedInside > 100, "only $changedInside pixels drawn")
        // Black fill and the white outline are both present.
        val inside = (y0 until y1).flatMap { y -> (x0 until x1).map { x -> out.argb[y * out.width + x] } }
        assertTrue(inside.any { it == 0xFF000000.toInt() }, "no black fill")
        assertTrue(inside.any { it == 0xFFFFFFFF.toInt() }, "no white outline")
    }

    @Test
    fun letter_outlineIsWhiteAroundBlackGlyphs() = runTest {
        val dark = 0xFF303030.toInt()
        val page = PixelImage(300, 300, IntArray(300 * 300) { dark })
        // A dark page, so only the outline ring can be white next to a glyph.
        val out = letterer.letter(page, listOf(bubble.copy(translation = "Hi")), 1f)

        fun lum(p: Int) = ((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3
        val w = out.width
        val black = BooleanArray(out.argb.size) { lum(out.argb[it]) < 24 }
        assertTrue(black.count { it } > 50, "no black glyph interior")
        // Pixels exactly 2 px (Chebyshev) from the nearest black pixel sit inside the 2 px outline.
        fun near(x: Int, y: Int, d: Int): Boolean {
            for (dy in -d..d) for (dx in -d..d) {
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until w && ny in 0 until out.height && black[ny * w + nx]) return true
            }
            return false
        }
        var ring = 0
        var white = 0
        for (y in 0 until out.height) for (x in 0 until w) {
            if (!near(x, y, 2) || near(x, y, 1)) continue
            ring++
            if (lum(out.argb[y * w + x]) >= 150) white++
        }
        assertTrue(ring > 50, "ring too small: $ring")
        assertTrue(white >= ring * 0.75, "outline not white: $white of $ring ring pixels")
    }

    @Test
    fun letter_keptBubble_drawsNothing_andLeavesItsPixels() = runTest {
        val grey = 0xFF808080.toInt()
        val page = PixelImage(300, 300, IntArray(300 * 300) { grey })
        val kept = bubble.copy(balloon = null, translation = "WFRO", keepOriginal = true)
        assertNull(letterer.layoutFor(kept, 1f))
        val out = letterer.letter(page, listOf(kept), 1f)
        assertContentEquals(page.argb, out.argb)
    }

    @Test
    fun letter_noTranslationsReturnsCopy() = runTest {
        val page = PixelImage(2, 1, intArrayOf(1, 2))
        val out = letterer.letter(page, listOf(bubble.copy(translation = "")), 1f)
        assertContentEquals(page.argb, out.argb)
        assertTrue(out.argb !== page.argb)
    }
}
