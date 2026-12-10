/*
 * Copyright 2026 finnuen (LemonMTL), Apache-2.0.
 * Modified for OtakuWorld: cases from LemonMTL's domain/TextBoxesTest, plus the
 * bubble linking and reading-order rules of the detection merge.
 */
package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoxMathTest {

    @Test
    fun boxMath_mergeOverlapping() {
        // A box that is the union of two sentences is dropped.
        val first = Box(0f, 0f, 100f, 50f)
        val second = Box(0f, 50f, 100f, 100f)
        val union = Box(0f, 0f, 100f, 100f)
        assertEquals(setOf(2), unionBoxIndices(listOf(first, second, union)))

        // A piece that sits a few pixels outside the union still counts (18.jpg).
        val left = Box(126f, 888f, 213f, 1074f)
        val right = Box(241f, 884f, 397f, 1044f)
        val around = Box(129f, 885f, 396f, 1069f)
        assertEquals(setOf(2), unionBoxIndices(listOf(left, right, around)))

        // A bubble box drawn around one text box is the duplicate (07.jpg).
        val text = Box(139.1f, 566.2f, 250.2f, 730.2f)
        val bubble = Box(72.6f, 496.3f, 311.9f, 794.8f)
        assertEquals(setOf(1), singleContainerIndices(listOf(text, bubble)))
        assertEquals(setOf(0), singleContainerIndices(listOf(bubble, text)))
    }

    @Test
    fun containerHoldingTwoPieces_isLeftToTheUnionRule() {
        val left = Box(914.6f, 1178.7f, 998.4f, 1281.4f)
        val right = Box(820.1f, 1238.3f, 906.3f, 1315.1f)
        val around = Box(818.2f, 1178.0f, 1000.7f, 1318.0f)
        val boxes = listOf(around, left, right)
        assertEquals(setOf(0), unionBoxIndices(boxes))
        assertEquals(emptySet(), singleContainerIndices(boxes, unionBoxIndices(boxes)))
    }

    @Test
    fun boxesThatMerelyOverlapOrSitInCorners_areKept() {
        assertEquals(emptySet(), singleContainerIndices(listOf(Box(0f, 0f, 100f, 100f), Box(80f, 80f, 160f, 160f))))
        val corners = listOf(Box(10f, 10f, 30f, 30f), Box(70f, 70f, 90f, 90f), Box(0f, 0f, 100f, 100f))
        assertEquals(emptySet(), unionBoxIndices(corners))
        assertEquals(emptySet(), unionBoxIndices(listOf(Box(0f, 0f, 100f, 50f), Box(0f, 50f, 100f, 100f))))
    }

    @Test
    fun iou_matchesOverlapShare() {
        assertEquals(1f, Polygons.iou(Box(0f, 0f, 10f, 10f), Box(0f, 0f, 10f, 10f)))
        assertEquals(0f, Polygons.iou(Box(0f, 0f, 10f, 10f), Box(20f, 20f, 30f, 30f)))
        assertEquals(50f / 150f, Polygons.iou(Box(0f, 0f, 10f, 10f), Box(5f, 0f, 15f, 10f)), 1e-6f)
    }

    @Test
    fun merge_linksSmallestBalloon_neverGuessesSfx_andOrdersTopThenRightToLeft() {
        val bigBalloon = Box(0f, 0f, 400f, 400f)
        val smallBalloon = Box(200f, 20f, 380f, 300f)
        val inSmall = Box(260f, 60f, 300f, 200f) // tall: vertical
        val inBig = Box(40f, 60f, 160f, 100f) // same top band, further left
        val outside = Box(500f, 500f, 600f, 540f) // no balloon
        val bubbles = StageMerge.bubbles(listOf(outside, inBig, inSmall), listOf(bigBalloon, smallBalloon))

        assertEquals(listOf(0, 1, 2), bubbles.map { it.id })
        // Equal tops read right to left.
        assertEquals(listOf(inSmall, inBig, outside), bubbles.map { it.text })
        assertEquals(smallBalloon, bubbles[0].balloon)
        assertEquals(bigBalloon, bubbles[1].balloon)
        assertNull(bubbles[2].balloon)
        assertTrue(bubbles[0].vertical)
        assertFalse(bubbles[1].vertical)
        assertTrue(bubbles.none { it.isSfx })
    }

    @Test
    fun merge_verticalAtLemonRatio() {
        val exact = StageMerge.bubbles(listOf(Box(0f, 0f, 100f, 115f)), emptyList()).single()
        val under = StageMerge.bubbles(listOf(Box(0f, 0f, 100f, 114f)), emptyList()).single()
        assertTrue(exact.vertical)
        assertFalse(under.vertical)
    }
}
