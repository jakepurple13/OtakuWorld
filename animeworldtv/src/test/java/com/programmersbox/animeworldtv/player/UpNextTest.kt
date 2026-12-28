package com.programmersbox.animeworldtv.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.C
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class UpNextTest {

    /** The user has turned animations off. */
    private object NoAnimations : MotionDurationScale {
        override val scaleFactor = 0f
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(ComposeUiTestConfig(effectContext = NoAnimations))

    @Test
    fun the_window_is_30_seconds_or_a_tenth_of_a_short_video() {
        assertEquals(30_000, upNextWindowMs(24 * 60_000))
        assertEquals(30_000, upNextWindowMs(300_000))
        assertEquals(12_000, upNextWindowMs(120_000))
    }

    @Test
    fun the_next_episode_is_up_in_the_window_of_a_known_length() {
        assertTrue(isUpNext(570_000, 600_000))
        assertFalse(isUpNext(569_999, 600_000))
        assertFalse(isUpNext(50_000, 0))
        assertFalse(isUpNext(50_000, C.TIME_UNSET))
    }

    @Test
    fun the_countdown_takes_10_seconds_without_animations_too() {
        // Otherwise the test would wait for the countdown, like for every other animation
        compose.mainClock.autoAdvance = false
        var running by mutableStateOf(true)
        var plays = 0
        compose.setContent {
            TvTheme {
                Box(Modifier.fillMaxSize()) {
                    UpNextCard("Part 2", running, rememberTvFocusMemory(), onPlay = { plays++ }, onStay = {})
                }
            }
        }
        compose.passTime(100)
        compose.onNodeWithText("10").assertExists()
        compose.passTime(4_500)
        compose.onNodeWithText("6").assertExists()

        running = false
        compose.passTime(60_000)
        compose.onNodeWithText("6").assertExists()

        running = true
        compose.passTime(5_000)
        assertEquals(0, plays)
        compose.passTime(1_000)
        assertEquals(1, plays)
    }
}
