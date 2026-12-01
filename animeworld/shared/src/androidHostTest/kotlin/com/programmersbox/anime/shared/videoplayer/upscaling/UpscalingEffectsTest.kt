package com.programmersbox.anime.shared.videoplayer.upscaling

import kotlin.test.Test
import kotlin.test.assertEquals

class UpscalingEffectsTest {
    @Test
    fun oneStableEffectForEveryMode() {
        // One effect whose mode is read per frame, so a switch never swaps the effect list.
        assertEquals(1, upscalingEffects(UpscalingModeHolder(Upscaling.Off), 2400, 1080).size)
    }

    @Test
    fun passesPerMode() {
        assertEquals(listOf(UpscalePass.Scale), upscalePasses(Upscaling.Off))
        assertEquals(listOf(UpscalePass.Easu, UpscalePass.Rcas), upscalePasses(Upscaling.Fsr))
        assertEquals(5, upscalePasses(Upscaling.Anime4k).size)
        assertEquals(UpscalePass.Scale, upscalePasses(Upscaling.Anime4k).first())
    }

    @Test
    fun everyModeEndsAtTheSameSize() {
        // The chain's output size is fixed in configure, so a mode switch must not change it.
        Upscaling.entries.forEach { mode ->
            val size = upscalePasses(mode).fold(640 to 360) { (w, h), pass -> passOutputSize(pass, w, h, 2400, 1080) }
            assertEquals(1280 to 720, size, "$mode")
        }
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
