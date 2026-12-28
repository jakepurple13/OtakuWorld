package com.programmersbox.animeworldtv.setup

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.ui.TvTheme
import org.junit.Assert.assertEquals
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
class WelcomeScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var isUnderWay by mutableStateOf(false)

    private fun show() = compose.setContent {
        TvTheme { WelcomeScreen(isUnderWay, onPhone = { calls += "phone" }, onRemote = { calls += "remote" }) }
    }

    private fun assertFocused(text: String) = compose.onNode(hasText(text) and hasClickAction()).assertIsFocused()

    @Test
    fun offers_two_ways_and_starts_with_the_phone() {
        show()
        compose.onNodeWithText("AnimeWorld,\non the big screen").assertIsDisplayed()
        compose.onNodeWithText("Bring your extensions, favorites and watch history over from your phone, or start fresh here.")
            .assertIsDisplayed()
        assertFocused("Set up with phone")
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        assertFocused("Set up with remote")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("phone", "remote"), calls)
    }

    @Test
    fun a_setup_that_runs_can_be_continued() {
        show()
        isUnderWay = true
        compose.waitForIdle()
        assertFocused("Continue setup")
        isUnderWay = false
        compose.waitForIdle()
        assertFocused("Set up with phone")
    }
}
