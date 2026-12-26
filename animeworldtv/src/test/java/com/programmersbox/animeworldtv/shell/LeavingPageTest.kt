package com.programmersbox.animeworldtv.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.kmpuiviews.presentation.Screen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A page stays composed while the next one fades in. It must not take focus or react to the remote anymore. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class LeavingPageTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val shell by lazy { TvShellFixture(compose) }

    /** Presses OK and stops while the page called [leaving] is still fading out. */
    private fun pressOkAndStopHalfway(leaving: String) {
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        advance()
        compose.onNodeWithTag(leaving).assertExists()
    }

    /** Two frames. The old page is gone after 120 ms, and one key press takes 50. */
    private fun advance() = compose.mainClock.advanceTimeBy(32)

    private fun finish() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun chooseLoadingExtensions() {
        shell.covers["extensions"] = 0
        compose.press(Key.DirectionDown)
        pressOkAndStopHalfway(leaving = "browse")
        assertExtensionsIconFocused()
    }

    private fun assertExtensionsIconFocused() = shell.menuItem(TvDestination.Extensions).assertIsFocused()

    private fun assertFocusStaysOnTheIconUntilThePageLoads() {
        advance()
        assertExtensionsIconFocused()
        finish()
        compose.onNodeWithTag("browse").assertDoesNotExist()
        assertExtensionsIconFocused()

        shell.covers["extensions"] = 3
        compose.waitForIdle()
        shell.assertFocused("extensions 0")
    }

    @Test
    fun a_second_ok_in_the_menu_does_not_focus_the_leaving_page() {
        shell.show()
        compose.press(Key.DirectionLeft)
        chooseLoadingExtensions()

        compose.press(Key.DirectionCenter)

        assertFocusStaysOnTheIconUntilThePageLoads()
    }

    @Test
    fun right_does_not_focus_the_leaving_page() {
        shell.show()
        compose.press(Key.DirectionLeft)
        chooseLoadingExtensions()

        compose.press(Key.DirectionRight)

        assertFocusStaysOnTheIconUntilThePageLoads()
    }

    @Test
    fun a_page_that_loaded_behind_the_menu_does_not_take_focus_while_it_leaves() {
        shell.covers["browse"] = 0
        shell.show()
        compose.pressBack()
        shell.covers["browse"] = 3
        compose.waitForIdle()

        chooseLoadingExtensions()

        assertFocusStaysOnTheIconUntilThePageLoads()
    }

    @Test
    fun a_second_ok_on_a_cover_opens_its_page_once() {
        shell.covers["details"] = 0
        shell.show()
        compose.press(Key.DirectionRight)
        pressOkAndStopHalfway(leaving = "browse")

        compose.press(Key.DirectionCenter)
        finish()

        assertEquals(listOf(Screen.RecentScreen, TvShellFixture.Details), shell.actions.backStack.toList())
        shell.covers["details"] = 3
        compose.waitForIdle()
        shell.assertFocused("details 0")

        compose.pressBack()
        shell.assertFocused("browse 1")
    }

    @Test
    fun a_move_on_the_leaving_page_does_not_change_what_back_returns_to() {
        shell.covers["details"] = 0
        shell.show()
        compose.press(Key.DirectionRight)
        pressOkAndStopHalfway(leaving = "browse")

        compose.press(Key.DirectionRight)
        finish()
        shell.covers["details"] = 3
        compose.waitForIdle()
        compose.pressBack()

        shell.assertFocused("browse 1")
    }

    @Test
    fun back_during_the_transition_restores_focus() {
        shell.show()
        compose.press(Key.DirectionRight, times = 2)
        pressOkAndStopHalfway(leaving = "browse")
        shell.assertFocused("details 0")

        compose.pressBack()
        finish()

        shell.assertFocused("browse 2")
    }

    @Test
    fun back_during_the_transition_restores_focus_to_a_page_that_loaded_behind_the_menu() {
        shell.covers["browse"] = 0
        shell.show()
        compose.pressBack()
        shell.covers["browse"] = 3
        compose.waitForIdle()
        chooseLoadingExtensions()

        compose.pressBack()
        finish()

        shell.assertFocused("browse 0")
    }
}
