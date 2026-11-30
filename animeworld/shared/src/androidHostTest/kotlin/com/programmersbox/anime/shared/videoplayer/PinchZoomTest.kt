package com.programmersbox.anime.shared.videoplayer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PinchZoomTest {
    // A 20:9 phone in landscape playing 16:9 video: Fit is 1920x1080, Fill is 2400x1350.
    private val container = Size(2400f, 1080f)
    private val video = Size(1920f, 1080f)
    private val fit = Size(1920f, 1080f)
    private val center = Offset(1200f, 540f)

    private fun state() = PinchZoomState(showUrl = "show").apply {
        container = this@PinchZoomTest.container
        video = this@PinchZoomTest.video
    }

    private fun values(size: PictureSize, pan: Offset = Offset.Zero) =
        surfaceTransformValues(pictureTransform(container, video, size, pan), fit, container)

    @Test
    fun fitLeavesTheSurfaceAlone() {
        assertEquals(SurfaceTransformValues(1f, 1f, 0f, 0f), values(PictureSize.Default))
    }

    @Test
    fun fillScalesUniformlyAroundTheCenter() {
        assertEquals(SurfaceTransformValues(1.25f, 1.25f, 0f, 0f), values(PictureSize(PicturePreset.Fill)))
    }

    @Test
    fun pannedDoubleZoomTranslatesByThePan() {
        assertEquals(
            SurfaceTransformValues(2f, 2f, 500f, 100f),
            values(PictureSize(PicturePreset.Fit, 2f), Offset(500f, 100f)),
        )
    }

    @Test
    fun stretchScalesEachAxisToTheContainer() {
        assertEquals(SurfaceTransformValues(1.25f, 1f, 0f, 0f), values(PictureSize(PicturePreset.Stretch)))
    }

    @Test
    fun unknownVideoSizeGivesIdentity() {
        val zoom = PinchZoomState(showUrl = null).apply { container = this@PinchZoomTest.container }
        assertEquals(SurfaceTransformValues.Identity, zoom.surfaceValues())
        assertFalse(zoom.pinch(center, 2f, Offset.Zero))
        assertEquals(PictureSize.Default, zoom.size)
    }

    @Test
    fun smallPinchStepsAccumulatePastTheFitSnap() {
        val zoom = state()
        // Per-frame ratios are tiny; each alone stays inside the ±4% snap zone around Fit.
        repeat(10) { zoom.pinch(center, 1.01f, Offset.Zero) }
        assertEquals(PicturePreset.Fit, zoom.size.preset)
        assertEquals(1.01f.pow10(), zoom.size.zoom, 0.001f)
    }

    @Test
    fun pinchSnapsToFillOnceAndReportsTheTick() {
        val zoom = state()
        val ticks = listOf(1.15f, 1.06f, 1.005f, 1.005f).map { zoom.pinch(center, it, Offset.Zero) }
        // 1.15 is unsnapped, 1.219 lands within 4% of Fill (1.25) and ticks, further steps stay on Fill.
        assertEquals(listOf(false, true, false, false), ticks)
        assertEquals(PictureSize(PicturePreset.Fill), zoom.size)
    }

    @Test
    fun fingersRestingOnStretchKeepStretch() {
        val zoom = state()
        zoom.change(PictureSize(PicturePreset.Stretch))
        // The landing step reports no zoom; a small wobble stays inside the 4% hold.
        assertFalse(zoom.pinch(center, 1f, Offset.Zero))
        assertFalse(zoom.pinch(center, 1.02f, Offset.Zero))
        assertEquals(PictureSize(PicturePreset.Stretch), zoom.size)
        assertFalse(zoom.pinch(center, 1.03f, Offset.Zero))
        assertEquals(PicturePreset.Fit, zoom.size.preset)
        assertEquals(1.0506f, zoom.size.zoom, 0.001f)
    }

    @Test
    fun zoomIsClampedTo50To300Percent() {
        val zoom = state()
        zoom.pinch(center, 10f, Offset.Zero)
        assertEquals(PictureSize(PicturePreset.Fit, 3f), zoom.size)
        zoom.endPinch()
        zoom.pinch(center, 0.01f, Offset.Zero)
        assertEquals(PictureSize(PicturePreset.Fit, 0.5f), zoom.size)
    }

    @Test
    fun releaseWithin8PercentSettles() {
        val zoom = state()
        zoom.pinch(center, 1.07f, Offset.Zero)
        assertEquals(PictureSize(PicturePreset.Fit, 1.07f), zoom.size)
        zoom.endPinch()
        assertEquals(PictureSize.Default, zoom.size)
        assertFalse(zoom.pinching)
    }

    @Test
    fun endingAPinchCancelledByAnUnknownVideoSizeClearsPinching() {
        val zoom = state()
        zoom.pinch(center, 2f, Offset.Zero)
        assertTrue(zoom.pinching)
        // The video size drops to unknown, which disables the gesture and runs its end mid-pinch.
        zoom.video = Size.Zero
        zoom.endPinch()
        assertFalse(zoom.pinching)
        assertEquals(PictureSize(PicturePreset.Fit, 2f), zoom.size)
    }

    @Test
    fun twoFingerPanOnlyMovesAnOverflowingPicture() {
        val zoom = state()
        zoom.pinch(center, 1f, Offset(300f, 300f))
        assertEquals(Offset.Zero, zoom.pan)
        zoom.pinch(center, 2f, Offset.Zero)
        zoom.pinch(center, 1f, Offset(300f, 300f))
        assertEquals(Offset(300f, 300f), zoom.pan)
        zoom.pinch(center, 1f, Offset(10_000f, 0f))
        assertEquals(Offset(720f, 300f), zoom.pan)
    }

    @Test
    fun pinchKeepsThePointUnderTheFingersStill() {
        val zoom = state()
        zoom.pinch(Offset(1700f, 540f), 2f, Offset.Zero)
        // The anchor is 500 px right of center; doubling moves the picture 500 px left to hold it.
        assertEquals(Offset(-500f, 0f), zoom.pan)
    }

    @Test
    fun popoverPresetChangeResetsPan() {
        val zoom = state()
        zoom.pinch(center, 2f, Offset(300f, 0f))
        zoom.change(PictureSize(PicturePreset.Fill))
        assertEquals(PictureSize(PicturePreset.Fill), zoom.size)
        assertEquals(Offset.Zero, zoom.pan)
    }

    @Test
    fun popoverZoomScalesPanAroundTheCenter() {
        val zoom = state()
        zoom.pinch(center, 2f, Offset(300f, 0f))
        zoom.endPinch()
        zoom.change(PictureSize(PicturePreset.Fit, 3f))
        assertEquals(Offset(450f, 0f), zoom.pan)
    }

    @Test
    fun rememberIsOnByDefault() {
        assertTrue(state().rememberSize)
    }

    private fun Float.pow10(): Float {
        var r = 1f
        repeat(10) { r *= this }
        return r
    }
}
