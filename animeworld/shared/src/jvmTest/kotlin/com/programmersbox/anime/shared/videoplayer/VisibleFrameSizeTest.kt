package com.programmersbox.anime.shared.videoplayer

import java.awt.Dimension
import kotlin.test.Test
import kotlin.test.assertEquals

class VisibleFrameSizeTest {

    @Test
    fun cropsDecoderPadding() {
        assertEquals(Dimension(1920, 1080), visibleFrameSize(1920, 1088, Dimension(1920, 1080)))
        assertEquals(Dimension(640, 360), visibleFrameSize(640, 368, Dimension(640, 360)))
    }

    @Test
    fun unknownSizeShowsWholeBuffer() {
        assertEquals(Dimension(1920, 1088), visibleFrameSize(1920, 1088, null))
        assertEquals(Dimension(1920, 1088), visibleFrameSize(1920, 1088, Dimension(0, 0)))
        assertEquals(Dimension(48, 32), visibleFrameSize(48, 32, Dimension(0, 0)))
    }

    @Test
    fun sizeLargerThanBufferShowsWholeBuffer() {
        assertEquals(Dimension(1280, 720), visibleFrameSize(1280, 720, Dimension(1920, 1080)))
    }

    /** A stale size after a quality switch (360p reported, 720p decoded) must not crop to the top-left quadrant. */
    @Test
    fun staleSmallerSizeShowsWholeBuffer() {
        assertEquals(Dimension(1280, 720), visibleFrameSize(1280, 720, Dimension(640, 360)))
        assertEquals(Dimension(1920, 1088), visibleFrameSize(1920, 1088, Dimension(1280, 720)))
    }

    @Test
    fun onlyOneAxisPaddedStillCrops() {
        assertEquals(Dimension(1280, 720), visibleFrameSize(1280, 736, Dimension(1280, 720)))
    }
}
