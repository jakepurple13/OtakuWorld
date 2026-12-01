package com.programmersbox.anime.shared.videoplayer.upscaling

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UpscalingEffectsTest {
    @Test
    fun effectCounts() {
        assertTrue(upscalingEffects(Upscaling.Off, 2400, 1080).isEmpty())
        assertEquals(2, upscalingEffects(Upscaling.Fsr, 2400, 1080).size)
        assertEquals(5, upscalingEffects(Upscaling.Anime4k, 2400, 1080).size)
    }

    @Test
    fun scalingPassesUseTarget() {
        assertEquals(1280 to 720, passOutputSize(UpscalePass.Easu, 640, 360, 2400, 1080))
        assertEquals(1280 to 720, passOutputSize(UpscalePass.Rcas, 1280, 720, 2400, 1080))
    }

    @Test
    fun targetFollowsNewSourceSize() {
        assertEquals(1920 to 1080, passOutputSize(UpscalePass.Scale, 1280, 720, 2400, 1080))
    }

    @Test
    fun zeroSizeConfigureDoesNotThrow() {
        assertEquals(0 to 0, passOutputSize(UpscalePass.Easu, 0, 0, 2400, 1080))
    }

    @Test
    fun supportFromGlVersion() {
        assertEquals(UpscalingSupport.Full, upscalingSupportFor("OpenGL ES 3.2 V@0502.0", lowRam = false))
        assertEquals(UpscalingSupport.FsrOnly, upscalingSupportFor("OpenGL ES 3.0 build 1.2", lowRam = false))
        assertEquals(UpscalingSupport.FsrOnly, upscalingSupportFor("OpenGL ES 3.2", lowRam = true))
        assertEquals(UpscalingSupport.None, upscalingSupportFor("OpenGL ES 2.0", lowRam = false))
        assertEquals(UpscalingSupport.None, upscalingSupportFor(null, lowRam = false))
    }

    @Test
    fun anime4kCompileFailureKeepsFsr() {
        assertEquals(UpscalingSupport.FsrOnly, upscalingSupportFor("OpenGL ES 3.2", lowRam = false, anime4kCompiled = false))
        assertEquals(UpscalingSupport.None, upscalingSupportFor("OpenGL ES 2.0", lowRam = false, anime4kCompiled = false))
    }
}
