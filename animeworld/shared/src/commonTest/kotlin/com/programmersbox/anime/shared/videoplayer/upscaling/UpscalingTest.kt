package com.programmersbox.anime.shared.videoplayer.upscaling

import kotlin.test.Test
import kotlin.test.assertEquals

class UpscalingTest {
    @Test
    fun effectiveCoercesToSupport() {
        assertEquals(Upscaling.Fsr, Upscaling.Anime4k.effective(UpscalingSupport.FsrOnly))
        assertEquals(Upscaling.Off, Upscaling.Fsr.effective(UpscalingSupport.None))
        assertEquals(Upscaling.Anime4k, Upscaling.Anime4k.effective(UpscalingSupport.Full))
    }

    @Test
    fun allowedPerSupport() {
        assertEquals(listOf(Upscaling.Off, Upscaling.Fsr), allowedUpscaling(UpscalingSupport.FsrOnly))
        assertEquals(listOf(Upscaling.Off), allowedUpscaling(UpscalingSupport.None))
    }

    @Test
    fun nextCyclesAndWraps() {
        assertEquals(Upscaling.Fsr, Upscaling.Off.next(UpscalingSupport.Full))
        assertEquals(Upscaling.Off, Upscaling.Anime4k.next(UpscalingSupport.Full))
        assertEquals(Upscaling.Off, Upscaling.Fsr.next(UpscalingSupport.FsrOnly))
        assertEquals(Upscaling.Off, Upscaling.Anime4k.next(UpscalingSupport.FsrOnly)) // effective Fsr -> Off
    }

    @Test
    fun directionFollowsOptionOrder() {
        assertEquals(WipeDirection.Forward, wipeDirection(Upscaling.Fsr, Upscaling.Anime4k))
        assertEquals(WipeDirection.Backward, wipeDirection(Upscaling.Anime4k, Upscaling.Fsr))
        assertEquals(WipeDirection.Backward, wipeDirection(Upscaling.Anime4k, Upscaling.Off))
    }

    @Test
    fun wipeSplitForward() {
        assertEquals(WipeSplit(0f, 0.25f, 0.25f), wipeSplit(0.25f, WipeDirection.Forward))
    }

    @Test
    fun wipeSplitBackward() {
        assertEquals(WipeSplit(0.75f, 1f, 0.75f), wipeSplit(0.25f, WipeDirection.Backward))
    }

    @Test
    fun targetCapsAtTwiceSource() {
        assertEquals(1280 to 720, upscaleTarget(640, 360, 2400, 1080))
    }

    @Test
    fun targetFitsView() {
        assertEquals(1920 to 1080, upscaleTarget(1280, 720, 2400, 1080))
    }

    @Test
    fun targetNeverShrinksSource() {
        assertEquals(1920 to 1080, upscaleTarget(1920, 1080, 1600, 720))
    }

    @Test
    fun targetHandlesZeroSize() {
        assertEquals(0 to 0, upscaleTarget(0, 0, 2400, 1080))
        assertEquals(1280 to 720, upscaleTarget(1280, 720, 0, 0))
        assertEquals(0 to 0, upscaleTarget(0, 0, 0, 0))
        assertEquals(0 to 360, upscaleTarget(0, 360, 2400, 1080))
    }
}
