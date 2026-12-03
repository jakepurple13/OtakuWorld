package com.programmersbox.kmpuiviews.theme.peel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PeelGeometryTest {
    private val size = Size(400f, 800f)

    @Test
    fun progressZeroKeepsWholeRect() {
        val shapes = peelShapes(size, 0f, rtl = false)
        assertEquals(4, shapes.remaining.size)
        assertEquals(
            setOf(Offset(0f, 0f), Offset(400f, 0f), Offset(400f, 800f), Offset(0f, 800f)),
            shapes.remaining.toSet()
        )
        assertTrue(shapes.flap.isEmpty())
    }

    @Test
    fun progressOneRemovesAll() {
        assertTrue(peelShapes(size, 1f, rtl = false).remaining.isEmpty())
        assertTrue(peelShapes(size, 1f, rtl = true).remaining.isEmpty())
    }

    @Test
    fun halfwayFlapMirrorsAcrossFold() {
        val progress = 0.5f
        val shapes = peelShapes(size, progress, rtl = false)
        assertTrue(shapes.flap.isNotEmpty())
        val diagonal = hypot(size.width, size.height)
        val ux = -size.width / diagonal
        val uy = size.height / diagonal
        val d = progress * 1.05f * diagonal
        shapes.flap.forEach { p ->
            val s = (p.x - size.width) * ux + p.y * uy - d
            assertTrue(s >= -0.01f, "flap point $p is on the near side ($s)")
        }

        // The top-end corner is on the near side at distance d, so it reflects to corner + 2d*u.
        val reflectedCorner = Offset(size.width + 2 * d * ux, 2 * d * uy)
        assertTrue(
            shapes.flap.any { near(it, reflectedCorner) },
            "flap lacks reflected corner $reflectedCorner: ${shapes.flap}"
        )

        // Points on the fold line are fixed under reflection, so they appear in both shapes.
        val onFold = shapes.remaining.filter { abs((it.x - size.width) * ux + it.y * uy - d) < 0.01f }
        assertEquals(2, onFold.size)
        onFold.forEach { p ->
            assertTrue(shapes.flap.any { near(it, p) }, "fold point $p missing from flap")
        }
    }

    private fun near(a: Offset, b: Offset) = abs(a.x - b.x) < 0.01f && abs(a.y - b.y) < 0.01f

    @Test
    fun rtlMirrorsCorner() {
        val shapes = peelShapes(size, 0.1f, rtl = true)
        assertFalse(shapes.remaining.contains(Offset(0f, 0f)))
        assertTrue(shapes.remaining.contains(Offset(size.width, 0f)))
    }
}
