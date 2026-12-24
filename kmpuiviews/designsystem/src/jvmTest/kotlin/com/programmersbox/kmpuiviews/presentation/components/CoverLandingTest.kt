package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CoverLandingTest {

    @Test
    fun `covers after the twelfth land with it`() {
        val landing = CoverLanding()
        assertEquals((0..11).toList() + listOf(11, 11), List(14) { landing.nextSlot() })
    }

    @Test
    fun `covers land one after the other and all finish`() = runComposeUiTest {
        mainClock.autoAdvance = false
        val landing = CoverLanding()
        var finished = false
        setContent {
            LaunchedEffect(Unit) {
                landing.run()
                finished = true
            }
        }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, landing.progress(0))

        mainClock.advanceTimeBy(300)
        assertTrue(landing.progress(0) > landing.progress(1))
        assertEquals(0f, landing.progress(11))

        mainClock.advanceTimeBy(1000)
        assertTrue(finished)
        assertEquals(1f, landing.progress(11))
    }
}
