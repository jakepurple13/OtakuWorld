package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.PixelImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pure parts of the cleaner: the detector ink mask, the box trim and the tile plan. */
class InpaintMaskTest {

    private fun bits(width: Int, height: Int, vararg rects: IntArray): BooleanArray {
        val out = BooleanArray(width * height)
        for ((l, t, r, b) in rects) for (y in t until b) for (x in l until r) out[y * width + x] = true
        return out
    }

    @Test
    fun labelAll_eightConnectedComponentsInRasterOrder() {
        val mask = bits(20, 10, intArrayOf(1, 1, 4, 3), intArrayOf(10, 5, 12, 9))
        // A diagonal neighbour joins the first component.
        mask[3 * 20 + 4] = true
        val labels = labelAll(mask, 20, 10)
        assertEquals(2, labels.components.size)
        assertEquals(Component(1, 1, 1, 5, 4, 7), labels.components[0])
        assertEquals(Component(2, 10, 5, 12, 9, 8), labels.components[1])
        assertEquals(1, labels.labels[3 * 20 + 4])
        assertEquals(0, labels.labels[0])
    }

    @Test
    fun planTiles_groupsComponentsThatFitOneModelSide() {
        val components = listOf(
            Component(1, 0, 0, 100, 100, 1),
            Component(2, 300, 300, 400, 400, 1),
            Component(3, 900, 900, 1000, 1000, 1),
        )
        val tiles = planTiles(components, 512)
        assertEquals(2, tiles.size)
        assertEquals(Tile(0, 0, 400, 400, mutableListOf(1, 2)), tiles[0])
        assertEquals(listOf(3), tiles[1].labels)
    }

    @Test
    fun planTiles_componentLargerThanModelKeepsItsOwnTile() {
        val tiles = planTiles(
            listOf(Component(1, 0, 0, 600, 50, 1), Component(2, 10, 60, 40, 90, 1)),
            512,
        )
        assertEquals(2, tiles.size)
        assertEquals(listOf(1), tiles[0].labels)
        assertEquals(listOf(2), tiles[1].labels)
    }

    @Test
    fun keepInside_dropsCellsNoPaddedBoxClaims() {
        val mask = bits(20, 20, intArrayOf(0, 0, 20, 20))
        val dropped = MaskTrim.keepInside(mask, 20, 20, listOf(Box(5f, 5f, 10f, 10f)), pad = 2)
        // 3..11 in both axes survives: 9 x 9.
        assertEquals(400 - 81, dropped)
        assertTrue(mask[3 * 20 + 3])
        assertTrue(mask[11 * 20 + 11])
        assertFalse(mask[2 * 20 + 3])
        assertFalse(mask[12 * 20 + 12])
    }

    private fun page(width: Int, height: Int, ink: IntArray?): PixelImage {
        val argb = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        if (ink != null) {
            val (l, t, r, b) = ink
            for (y in t until b) for (x in l until r) argb[y * width + x] = 0xFF000000.toInt()
        }
        return PixelImage(width, height, argb)
    }

    @Test
    fun textMask_masksTheInkInsideADetectedBoxAndStaysNearIt() {
        // A 6 px stroke column; the box hugs it with a 10 px margin.
        val image = page(200, 200, intArrayOf(97, 60, 103, 140))
        val mask = assertNotNull(TextMask.build(image, listOf(Box(87f, 50f, 113f, 150f))))
        assertEquals(100, mask.width)
        assertEquals(100, mask.height)
        // The stroke is masked...
        assertTrue(mask.bits[50 * 100 + 50])
        // ...the paper beside it is not (the close reaches 3 cells, 6 page px)...
        assertFalse(mask.bits[50 * 100 + 44])
        // ...and nothing away from the box is.
        assertFalse(mask.bits[10 * 100 + 10])
        assertFalse(mask.bits[50 * 100 + 70])
    }

    @Test
    fun textMask_blankBoxGivesNoMask() {
        assertNull(TextMask.build(page(200, 200, null), listOf(Box(50f, 50f, 150f, 150f))))
    }

    @Test
    fun textMask_noBoxesGivesNoMask() {
        assertNull(TextMask.build(page(200, 200, intArrayOf(97, 60, 103, 140)), emptyList()))
    }
}
