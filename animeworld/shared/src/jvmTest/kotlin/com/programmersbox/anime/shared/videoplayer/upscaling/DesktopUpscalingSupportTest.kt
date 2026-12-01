package com.programmersbox.anime.shared.videoplayer.upscaling

import org.jetbrains.skiko.GraphicsApi
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopUpscalingSupportTest {
    @Test
    fun softwareRenderIsUnsupported() {
        assertEquals(UpscalingSupport.None, desktopUpscalingSupport(GraphicsApi.SOFTWARE_FAST))
        assertEquals(UpscalingSupport.None, desktopUpscalingSupport(GraphicsApi.SOFTWARE_COMPAT))
        assertEquals(UpscalingSupport.None, desktopUpscalingSupport(null))
        assertEquals(UpscalingSupport.Full, desktopUpscalingSupport(GraphicsApi.METAL))
    }
}
