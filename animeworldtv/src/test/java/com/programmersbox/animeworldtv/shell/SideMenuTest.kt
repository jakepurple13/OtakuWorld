package com.programmersbox.animeworldtv.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.kmpuiviews.presentation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SideMenuTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val shell by lazy { TvShellFixture(compose) }

    @Test
    fun left_from_the_first_column_opens_the_menu_on_the_current_destination() {
        shell.show()
        shell.assertFocused("home 0")
        assertFalse(shell.menuIsOpen)

        compose.press(Key.DirectionLeft)

        assertTrue(shell.menuIsOpen)
        shell.menuItem(TvDestination.Home).assertIsFocused()
    }

    @Test
    fun the_menu_opens_on_the_destination_that_is_showing() {
        shell.actions.homeScreenNavigate(TvDestination.Settings.key)
        shell.show()

        compose.press(Key.DirectionLeft)

        shell.menuItem(TvDestination.Settings).assertIsFocused()
    }

    @Test
    fun left_moves_inside_the_page_before_it_opens_the_menu() {
        shell.show()
        compose.press(Key.DirectionRight, times = 2)

        compose.press(Key.DirectionLeft)

        shell.assertFocused("home 1")
        assertFalse(shell.menuIsOpen)
    }

    @Test
    fun left_prefers_anything_on_the_page_over_the_menu() {
        shell.actions.navigate(Screen.HistoryScreen)
        shell.show()
        shell.assertFocused("history 0")

        compose.press(Key.DirectionLeft)

        shell.assertFocused("aside")
        assertFalse(shell.menuIsOpen)
    }

    @Test
    fun up_and_down_never_open_the_menu() {
        shell.show()

        compose.press(Key.DirectionUp)
        shell.assertFocused("home 0")

        compose.press(Key.DirectionDown)
        shell.assertFocused("home 0")
        assertFalse(shell.menuIsOpen)
    }

    @Test
    fun right_closes_the_menu_and_focus_returns_to_the_item_it_left() {
        shell.show()
        compose.press(Key.DirectionRight, times = 2)
        // Opened with Back, because Left would only get here from the first item
        compose.pressBack()
        assertTrue(shell.menuIsOpen)
        compose.press(Key.DirectionDown, times = 6)
        shell.menuItem(TvDestination.Settings).assertIsFocused()

        compose.press(Key.DirectionRight)

        assertFalse(shell.menuIsOpen)
        shell.assertFocused("home 2")
    }

    @Test
    fun up_and_down_stay_in_the_open_menu() {
        shell.show()
        compose.press(Key.DirectionLeft)

        compose.press(Key.DirectionDown, times = 7)
        shell.menuItem(TvDestination.Settings).assertIsFocused()

        compose.press(Key.DirectionUp, times = 7)
        shell.menuItem(TvDestination.Home).assertIsFocused()
        assertTrue(shell.menuIsOpen)
    }

    @Test
    fun ok_opens_a_destination_and_closes_the_menu() {
        shell.show()
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown, times = 6)

        compose.press(Key.DirectionCenter)

        assertEquals(TvDestination.Settings.key, shell.actions.backStack.last())
        assertFalse(shell.menuIsOpen)
        shell.assertFocused("settings 0")
    }

    @Test
    fun the_menu_goes_there_and_back_again() {
        shell.show()
        repeat(2) {
            compose.press(Key.DirectionLeft)
            compose.press(Key.DirectionDown, times = 6)
            compose.press(Key.DirectionCenter)
            shell.assertFocused("settings 0")

            compose.press(Key.DirectionLeft)
            compose.press(Key.DirectionUp, times = 6)
            compose.press(Key.DirectionCenter)
            shell.assertFocused("home 0")
        }
    }

    @Test
    fun ok_on_the_current_destination_only_closes_the_menu() {
        shell.show()
        compose.press(Key.DirectionLeft)

        compose.press(Key.DirectionCenter)

        assertEquals(listOf(TvHome), shell.actions.backStack.toList())
        assertFalse(shell.menuIsOpen)
        shell.assertFocused("home 0")
    }

    @Test
    fun ok_on_the_destination_below_the_current_page_returns_to_it() {
        shell.actions.navigate(Screen.Settings)
        shell.actions.navigate(Screen.HistoryScreen)
        shell.show()
        compose.press(Key.DirectionLeft, times = 2)
        shell.menuItem(TvDestination.Settings).assertIsFocused()

        compose.press(Key.DirectionCenter)

        assertEquals(listOf(TvHome, Screen.Settings), shell.actions.backStack.toList())
        shell.assertFocused("settings 0")
    }

    @Test
    fun the_menu_has_settings() {
        shell.show()
        assertEquals("Settings", TvDestination.entries.last().label)
        assertFalse(TvDestination.entries.any { it.key == Screen.ExtensionListScreen })

        // As the stack was while the menu had Extensions
        compose.runOnIdle { shell.actions.homeScreenNavigate(Screen.ExtensionListScreen) }
        shell.assertFocused("extensions 0")
        compose.pressBack()
        shell.assertFocused("home 0")
        assertEquals(listOf(TvHome), shell.actions.backStack.toList())
    }

    @Test
    fun a_page_that_settings_opened_belongs_to_settings() {
        shell.actions.homeScreenNavigate(Screen.Settings)
        shell.actions.goToExtensions()
        shell.show()

        compose.press(Key.DirectionLeft)
        shell.menuItem(TvDestination.Settings).assertIsFocused()

        compose.press(Key.DirectionCenter)
        shell.assertFocused("settings 0")
        assertEquals(listOf(TvHome, Screen.Settings), shell.actions.backStack.toList())
    }

    @Test
    fun opening_the_menu_does_not_move_the_page() {
        shell.show()
        val page = compose.onNodeWithTag("home").getBoundsInRoot()
        val cover = compose.onNodeWithTag("home 0").getBoundsInRoot()

        compose.press(Key.DirectionLeft)

        assertTrue(shell.menuIsOpen)
        assertEquals(page, compose.onNodeWithTag("home").getBoundsInRoot())
        assertEquals(cover, compose.onNodeWithTag("home 0").getBoundsInRoot())
    }

    @Test
    fun the_menu_stays_inside_the_safe_area_at_the_top() {
        shell.show()
        shell.menuItem(TvDestination.Home).assertTopPositionInRootIsEqualTo(TvSizes.SafeY)
    }

    @Test
    fun a_page_that_loads_behind_the_open_menu_waits_for_it() {
        shell.covers["home"] = 0
        shell.show()
        compose.pressBack()
        shell.menuItem(TvDestination.Home).assertIsFocused()

        shell.covers["home"] = 3
        compose.waitForIdle()
        shell.menuItem(TvDestination.Home).assertIsFocused()
        assertTrue(shell.menuIsOpen)

        compose.press(Key.DirectionRight)
        shell.assertFocused("home 0")
        assertFalse(shell.menuIsOpen)
    }

    @Test
    fun a_page_cannot_take_focus_from_the_open_menu() {
        shell.show()
        compose.press(Key.DirectionLeft)

        compose.runOnIdle { shell.pageFocus.requestFocus() }

        shell.menuItem(TvDestination.Home).assertIsFocused()
        assertTrue(shell.menuIsOpen)
    }

    @Test
    fun left_opens_the_menu_when_the_app_starts_on_a_loading_page() {
        shell.covers["home"] = 0
        shell.show()
        compose.press(Key.DirectionDown)
        assertFalse(shell.menuIsOpen)

        compose.press(Key.DirectionLeft)

        assertTrue(shell.menuIsOpen)
        shell.menuItem(TvDestination.Home).assertIsFocused()
    }

    @Test
    fun a_page_that_reloads_behind_the_open_menu_waits_for_it() {
        shell.show()
        compose.press(Key.DirectionRight, times = 2)
        compose.pressBack()
        shell.covers["home"] = 0
        compose.waitForIdle()

        shell.covers["home"] = 3
        compose.waitForIdle()
        shell.menuItem(TvDestination.Home).assertIsFocused()

        compose.press(Key.DirectionRight)
        shell.assertFocused("home 2")
    }

    @Test
    fun a_loading_destination_takes_focus_once_it_has_something_to_focus() {
        shell.covers["settings"] = 0
        shell.show()
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown, times = 6)
        compose.press(Key.DirectionCenter)
        // Something always has focus
        shell.menuItem(TvDestination.Settings).assertIsFocused()
        assertFalse(shell.menuIsOpen)

        shell.covers["settings"] = 3
        compose.waitForIdle()

        shell.assertFocused("settings 0")
    }

    @Test
    fun up_and_down_reopen_the_menu_while_the_page_loads() {
        shell.covers["settings"] = 0
        shell.show()
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown, times = 6)
        compose.press(Key.DirectionCenter)

        compose.press(Key.DirectionUp)
        assertTrue(shell.menuIsOpen)
        shell.covers["settings"] = 3
        compose.waitForIdle()
        shell.menuItem(TvDestination.Downloads).assertIsFocused()

        compose.press(Key.DirectionRight)
        shell.assertFocused("settings 0")
    }

    @Test
    fun a_full_screen_page_has_no_menu() {
        shell.show()
        compose.press(Key.DirectionCenter)
        shell.assertFocused("details 0")

        shell.menuItem(TvDestination.Home).assertDoesNotExist()
        compose.press(Key.DirectionLeft)
        shell.assertFocused("details 0")
    }

    @Test
    fun the_menu_cannot_open_while_it_fades_out() {
        shell.show()
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(100)
        shell.menuItem(TvDestination.Home).assertExists()

        compose.press(Key.DirectionLeft)
        compose.mainClock.autoAdvance = true

        shell.assertFocused("details 0")
    }

    @Test
    fun a_page_that_opens_by_itself_takes_focus_from_the_menu() {
        shell.show()
        compose.press(Key.DirectionLeft)

        compose.runOnIdle { shell.actions.navigate(TvShellFixture.Details) }

        shell.assertFocused("details 0")
    }

    @Test
    fun a_banner_never_takes_focus() {
        shell.covers["home"] = 3
        shell.show()
        compose.runOnIdle { shell.notifier.info("Banner", action = "Undo", durationMillis = 600_000) }
        compose.onNodeWithText("Banner").assertExists()

        listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionUp)
            .forEach { compose.press(it) }

        compose.onNode(isFocused()).assertTextContains("home 2")

        // In touch mode, where tests start, the button could not take focus anyway
        compose.runOnIdle { assertTrue(shell.inputMode.requestInputMode(InputMode.Keyboard)) }
        compose.onNodeWithText("Undo").requestFocus()
        shell.assertFocused("home 2")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun an_open_panel_dims_the_menu_with_the_page() {
        shell.show()
        val before = brightestInMenu()

        compose.hold(Key.DirectionCenter)
        assertTrue(shell.panelOpen)
        assertEquals(before * .4f, brightestInMenu(), .03f)

        compose.pressBack()
        assertEquals(before, brightestInMenu(), .01f)
    }

    private fun brightestInMenu(): Float {
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val width = with(compose.density) { TvSizes.RailClosed.roundToPx() }
        return (0 until width).maxOf { x -> (0 until pixels.height).maxOf { y -> pixels[x, y].red } }
    }
}
