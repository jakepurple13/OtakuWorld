package com.programmersbox.manga.shared.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrackpadZoomTest {
    @Test
    fun pinchMultipliesAndClamps() {
        assertEquals(2.2f, pinchTargetScale(2f, 1.1f, 5f), 1e-4f)
        assertEquals(1f, pinchTargetScale(1f, 0.5f, 5f))
        assertEquals(5f, pinchTargetScale(4.9f, 1.5f, 5f))
    }

    @Test
    fun panUpZoomsInDownZoomsOut() {
        assertTrue(panZoomFactor(-20f) > 1f)
        assertTrue(panZoomFactor(20f) < 1f)
        assertEquals(1f, panZoomFactor(0f))
    }

    @Test
    fun panFactorIsBounded() {
        assertEquals(1.1f, panZoomFactor(-10_000f))
        assertEquals(0.9f, panZoomFactor(10_000f))
    }
}
