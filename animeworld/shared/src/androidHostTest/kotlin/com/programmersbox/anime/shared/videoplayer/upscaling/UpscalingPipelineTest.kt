package com.programmersbox.anime.shared.videoplayer.upscaling

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpscalingPipelineTest {
    @Test
    fun offNeverNeedsPipeline() {
        UpscalingSupport.entries.forEach { support ->
            assertFalse(needsPipeline(Upscaling.Off, support, hdr = false))
        }
    }

    @Test
    fun upscaledModesNeedPipelineUnlessUnsupportedOrHdr() {
        assertTrue(needsPipeline(Upscaling.Fsr, UpscalingSupport.FsrOnly, hdr = false))
        assertTrue(needsPipeline(Upscaling.Anime4k, UpscalingSupport.Full, hdr = false))
        assertFalse(needsPipeline(Upscaling.Fsr, UpscalingSupport.None, hdr = false))
        assertFalse(needsPipeline(Upscaling.Fsr, UpscalingSupport.Full, hdr = true))
    }

    @Test
    fun playerWithPipelineSwitchesLive() {
        Upscaling.entries.forEach { to ->
            assertEquals(UpscalingSwitch.Live, upscalingSwitch(hasPipeline = true, to, UpscalingSupport.Full, hdr = false))
        }
    }

    @Test
    fun turningOnFromOffRebuilds() {
        assertEquals(UpscalingSwitch.Rebuild, upscalingSwitch(hasPipeline = false, Upscaling.Fsr, UpscalingSupport.Full, hdr = false))
        assertEquals(UpscalingSwitch.Rebuild, upscalingSwitch(hasPipeline = false, Upscaling.Anime4k, UpscalingSupport.Full, hdr = false))
    }

    @Test
    fun noPipelineAndNoneNeededSnaps() {
        assertEquals(UpscalingSwitch.Snap, upscalingSwitch(hasPipeline = false, Upscaling.Off, UpscalingSupport.Full, hdr = false))
        assertEquals(UpscalingSwitch.Snap, upscalingSwitch(hasPipeline = false, Upscaling.Fsr, UpscalingSupport.Full, hdr = true))
        assertEquals(UpscalingSwitch.Snap, upscalingSwitch(hasPipeline = false, Upscaling.Fsr, UpscalingSupport.None, hdr = false))
    }
}
