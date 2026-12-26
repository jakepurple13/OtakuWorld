package com.programmersbox.animeworldtv.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.kmpuiviews.presentation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvBackTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val shell by lazy { TvShellFixture(compose) }

    private fun hasLeft() = compose.activity.isFinishing || shadowOf(compose.activity).isTaskMovedToBack()

    @Test
    fun a_page_above_a_top_level_screen_pops() {
        assertEquals(TvBackAction.Pop, tvBackAction(stackSize = 2, atHome = true, menuOpen = false))
        assertEquals(TvBackAction.Pop, tvBackAction(stackSize = 3, atHome = false, menuOpen = false))
        assertEquals(TvBackAction.Pop, tvBackAction(stackSize = 2, atHome = true, menuOpen = true))
    }

    @Test
    fun a_top_level_screen_goes_home() {
        assertEquals(TvBackAction.GoHome, tvBackAction(stackSize = 1, atHome = false, menuOpen = false))
        assertEquals(TvBackAction.GoHome, tvBackAction(stackSize = 1, atHome = false, menuOpen = true))
    }

    @Test
    fun home_opens_the_menu_and_then_leaves() {
        assertEquals(TvBackAction.OpenMenu, tvBackAction(stackSize = 1, atHome = true, menuOpen = false))
        assertEquals(TvBackAction.LeaveApp, tvBackAction(stackSize = 1, atHome = true, menuOpen = true))
    }

    @Test
    fun back_on_home_opens_the_menu_and_back_again_leaves() {
        shell.show()

        compose.pressBack()
        assertTrue(shell.menuIsOpen)
        shell.menuItem(TvDestination.Home).assertIsFocused()
        assertFalse(hasLeft())

        compose.pressBack()
        assertTrue(hasLeft())
    }

    @Test
    fun back_from_a_page_returns_to_the_item_that_opened_it() {
        shell.show()
        compose.press(Key.DirectionRight, times = 9)
        shell.assertFocused("home 9")
        compose.press(Key.DirectionCenter)
        shell.assertFocused("details 0")

        compose.pressBack()

        shell.assertFocused("home 9")
        assertFalse(shell.menuIsOpen)
        assertEquals(listOf(TvHome), shell.actions.backStack.toList())
    }

    @Test
    fun back_closes_only_the_panel() {
        shell.show()
        compose.press(Key.DirectionRight)
        compose.hold(Key.DirectionCenter)
        assertTrue(shell.panelOpen)

        compose.pressBack()

        assertFalse(shell.panelOpen)
        assertFalse(shell.menuIsOpen)
        shell.assertFocused("home 1")
    }

    @Test
    fun back_closes_only_the_panel_on_a_page_above_another_and_after_the_app_was_in_the_background() {
        shell.actions.navigate(Screen.ExtensionListScreen)
        shell.show()
        compose.hold(Key.DirectionCenter)
        assertTrue(shell.panelOpen)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        compose.pressBack()

        assertFalse(shell.panelOpen)
        assertEquals(2, shell.actions.backStack.size)
    }

    @Test
    fun back_on_another_destination_goes_home_from_its_page_and_from_the_menu() {
        shell.show()
        compose.press(Key.DirectionRight)

        repeat(2) { round ->
            compose.runOnIdle { shell.actions.homeScreenNavigate(TvDestination.Extensions.key) }
            shell.assertFocused("extensions 0")
            if (round == 1) compose.press(Key.DirectionLeft)
            assertEquals(round == 1, shell.menuIsOpen)

            compose.pressBack()

            assertEquals(listOf(TvHome), shell.actions.backStack.toList())
            assertFalse(shell.menuIsOpen)
            shell.assertFocused("home 1")
        }
    }
}
