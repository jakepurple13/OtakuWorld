package com.programmersbox.kmpuiviews.downloads

import kotlin.test.Test
import kotlin.test.assertEquals

class WatchProgressTrackerTest {
    @Test fun `tracker fires once at 90 percent`() {
        var calls = 0
        val tracker = WatchProgressTracker { calls++ }
        tracker.onProgress(899, 1000)
        assertEquals(0, calls)
        tracker.onProgress(900, 1000)
        assertEquals(1, calls)
        tracker.onProgress(950, 1000)
        tracker.onProgress(1000, 1000)
        assertEquals(1, calls)
    }

    @Test fun `tracker ignores unknown duration`() {
        var calls = 0
        val tracker = WatchProgressTracker { calls++ }
        tracker.onProgress(5000, 0)
        tracker.onProgress(5000, -1)
        assertEquals(0, calls)
    }

    @Test fun `tracker fires once after seeking back`() {
        var calls = 0
        val tracker = WatchProgressTracker { calls++ }
        tracker.onProgress(950, 1000)
        tracker.onProgress(100, 1000)
        tracker.onProgress(960, 1000)
        assertEquals(1, calls)
    }
}
