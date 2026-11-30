package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CropMathTest {
    private val img = IntSize(800, 1200)

    @Test
    fun centered_square_crop() = assertEquals(Rect(0f, 200f, 800f, 1000f), centeredCrop(img, 1f))

    @Test
    fun centered_wide_crop() = assertEquals(Rect(0f, 375f, 800f, 825f), centeredCrop(img, 16f / 9f))

    @Test
    fun null_ratio_is_full() = assertEquals(Rect(0f, 0f, 800f, 1200f), centeredCrop(img, null))

    @Test
    fun move_is_clamped() = assertEquals(
        Rect(400f, 800f, 800f, 1200f),
        moveCrop(Rect(100f, 100f, 500f, 500f), Offset(1000f, 1000f), img)
    )

    @Test
    fun corner_drag_respects_min_size() {
        val r = dragCropCorner(Rect(100f, 100f, 500f, 500f), CropCorner.BottomRight, Offset(110f, 110f), img, null)
        assertEquals(80f, r.width)
        assertEquals(80f, r.height)
        assertEquals(Offset(100f, 100f), r.topLeft)
    }

    @Test
    fun corner_drag_locks_ratio() {
        val r = dragCropCorner(Rect(0f, 0f, 400f, 400f), CropCorner.BottomRight, Offset(600f, 300f), img, 1f)
        assertEquals(600f, r.width)
        assertEquals(600f, r.height)
    }

    @Test
    fun ratio_drag_respects_min_side() {
        val r = dragCropCorner(
            Rect(100f, 100f, 500f, 500f), CropCorner.BottomRight, Offset(105f, 105f), img, 16f / 9f
        )
        assertEquals(80f, r.height, 0.001f)
        assertEquals(142.22f, r.width, 0.01f)
    }

    @Test
    fun ratio_drag_top_left_respects_min_side() {
        val r = dragCropCorner(
            Rect(100f, 100f, 500f, 500f), CropCorner.TopLeft, Offset(490f, 490f), img, 16f / 9f
        )
        assertEquals(80f, r.height, 0.001f)
        assertEquals(142.22f, r.width, 0.01f)
        assertEquals(500f, r.right, 0.001f)
        assertEquals(500f, r.bottom, 0.001f)
    }

    @Test
    fun top_left_drag_anchors_bottom_right() {
        val r = dragCropCorner(Rect(100f, 100f, 500f, 500f), CropCorner.TopLeft, Offset(-50f, 200f), img, null)
        assertEquals(Rect(0f, 200f, 500f, 500f), r)
    }

    @Test
    fun corner_hit_picks_nearest_in_range() {
        // A small crop puts several corners within range; the closest one wins
        val view = Rect(100f, 100f, 130f, 130f)
        assertEquals(CropCorner.BottomRight, nearestCropCorner(view, Offset(125f, 126f), range = 48f))
        assertEquals(CropCorner.TopLeft, nearestCropCorner(view, Offset(104f, 103f), range = 48f))
        assertEquals(CropCorner.TopRight, nearestCropCorner(view, Offset(128f, 101f), range = 48f))
    }

    @Test
    fun corner_hit_out_of_range_is_null() {
        val view = Rect(100f, 100f, 500f, 500f)
        assertNull(nearestCropCorner(view, Offset(300f, 300f), range = 24f))
    }
}
