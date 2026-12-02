package com.programmersbox.kmpuiviews.blurkind

import com.programmersbox.kmpuiviews.presentation.components.blurkind.FadeCurve
import com.programmersbox.kmpuiviews.presentation.components.blurkind.fadeStops
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HazeProgressiveTest {
    @Test
    fun fadeStopsAreMonotonicAndClamped() {
        for (curve in FadeCurve.entries) for (len in listOf(0f, 0.1f, 0.5f, 1f, 2f)) {
            val s = fadeStops(curve, len)
            assertEquals(0f to 1f, s.first())
            assertTrue(s.zipWithNext().all { (a, b) -> b.first >= a.first && b.second <= a.second })
            assertTrue(s.all { it.first in 0f..1f && it.second in 0f..1f })
            assertEquals(0f, s.last().second)
        }
    }

    @Test
    fun easeKeepsMoreBlurMidway() {
        val lin = fadeStops(FadeCurve.Linear, 1f)
        val ease = fadeStops(FadeCurve.Ease, 1f)
        assertTrue(ease[ease.size / 2].second > lin[lin.size / 2].second)
    }
}
