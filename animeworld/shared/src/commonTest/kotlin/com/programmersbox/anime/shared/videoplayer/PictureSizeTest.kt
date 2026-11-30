package com.programmersbox.anime.shared.videoplayer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val screen = Size(3440f, 1440f) // 21:9
private val video = Size(1920f, 1080f)

class PictureSizeTest {
    @Test
    fun fitLetterboxesAndCenters() {
        val t = pictureTransform(screen, video, PictureSize.Default, Offset.Zero)
        assertEquals(2560f, t.width, 0.5f)
        assertEquals(1440f, t.height, 0.5f)
        assertEquals(440f, t.left, 0.5f)
        assertEquals(0f, t.top, 0.5f)
    }

    @Test
    fun fillCoversScreen() {
        val t = pictureTransform(screen, video, PictureSize(PicturePreset.Fill), Offset.Zero)
        assertEquals(3440f, t.width, 0.5f)
        assertTrue(t.height > 1440f)
    }

    @Test
    fun stretchMatchesScreenIgnoringZoom() {
        val t = pictureTransform(screen, video, PictureSize(PicturePreset.Stretch, zoom = 2f), Offset.Zero)
        assertEquals(3440f, t.width, 0.5f)
        assertEquals(1440f, t.height, 0.5f)
    }

    @Test
    fun originalIsOnePixelPerPixel() {
        val t = pictureTransform(screen, video, PictureSize(PicturePreset.Original), Offset.Zero)
        assertEquals(1920f, t.width, 0.5f)
        assertEquals(1080f, t.height, 0.5f)
    }

    @Test
    fun zoomOutShrinksBelowFit() {
        val t = pictureTransform(screen, video, PictureSize(zoom = 0.5f), Offset.Zero)
        assertEquals(1280f, t.width, 0.5f)
    }

    @Test
    fun panIsClampedToOverflow() {
        val t = pictureTransform(screen, video, PictureSize(zoom = 2f), Offset(10_000f, -10_000f))
        assertEquals(0f, t.left, 0.5f) // right-most pan shows the left edge
        assertEquals(1440f - t.height, t.top, 0.5f)
    }

    @Test
    fun noPanWhenPictureFits() {
        assertEquals(Offset.Zero, clampPan(screen, Size(2560f, 1440f), Offset(300f, 40f)))
    }

    @Test
    fun clampsPanAfterVideoShrinks() { // quality switch / resize
        // 1.2x Fit of a 16:9 video on 21:9 is 3072x1728, so x has no room to pan.
        val t = pictureTransform(screen, Size(640f, 360f), PictureSize(zoom = 1.2f), Offset(2000f, 2000f))
        assertEquals(184f, t.left, 0.5f) // (3440 - 3072) / 2, centered
        assertEquals(0f, t.top, 0.5f) // y clamped to the 288 px overflow: top edge shows
    }

    @Test
    fun zoomSnapsToFitAndFill() {
        val fill = fillZoom(screen, video) // 1.34375
        assertEquals(PictureSize(PicturePreset.Fit), zoomTo(PictureSize(zoom = 1.2f), 1.03f, fill))
        assertEquals(PictureSize(PicturePreset.Fill), zoomTo(PictureSize(zoom = 1.2f), fill * 0.97f, fill))
        assertEquals(PictureSize(PicturePreset.Fit, 1.2f), zoomTo(PictureSize.Default, 1.2f, fill))
    }

    @Test
    fun zoomClampsToRange() {
        assertEquals(0.5f, zoomTo(PictureSize.Default, 0.1f, 1.3f).zoom)
        assertEquals(3f, zoomTo(PictureSize.Default, 9f, 1.3f).zoom)
    }

    @Test
    fun settleSnapsWithinEightPercent() {
        assertEquals(PictureSize(PicturePreset.Fit), settle(PictureSize(zoom = 1.07f), 1.34f))
        assertEquals(PictureSize(PicturePreset.Fit, 1.15f), settle(PictureSize(zoom = 1.15f), 1.34f))
    }

    @Test
    fun nextPresetCyclesAndResetsZoom() {
        val desktop = PicturePreset.entries
        assertEquals(PictureSize(PicturePreset.Fill), PictureSize(PicturePreset.Fit, 2f).nextPreset(desktop))
        assertEquals(PictureSize(PicturePreset.Fit), PictureSize(PicturePreset.Original).nextPreset(desktop))
        val android = listOf(PicturePreset.Fit, PicturePreset.Fill, PicturePreset.Stretch)
        assertEquals(PictureSize(PicturePreset.Fit), PictureSize(PicturePreset.Stretch).nextPreset(android))
    }

    @Test
    fun nextPresetFromMissingPresetReturnsFirst() {
        val android = listOf(PicturePreset.Fit, PicturePreset.Fill, PicturePreset.Stretch)
        assertEquals(PictureSize(PicturePreset.Fit), PictureSize(PicturePreset.Original).nextPreset(android))
    }

    @Test
    fun anchoredZoomKeepsPointStill() {
        assertEquals(Offset(-100f, 0f), zoomAnchoredPan(Offset.Zero, Offset(100f, 0f), 2f))
    }

    @Test
    fun fitRelativeMapsPresets() {
        assertEquals(1.2f, fitRelative(PictureSize(zoom = 1.2f), 1.5f), 0.0001f)
        assertEquals(3f, fitRelative(PictureSize(PicturePreset.Fill, 2f), 1.5f), 0.0001f)
        assertEquals(1f, fitRelative(PictureSize(PicturePreset.Stretch), 1.5f))
        assertEquals(1f, fitRelative(PictureSize(PicturePreset.Original), 1.5f))
    }
}
