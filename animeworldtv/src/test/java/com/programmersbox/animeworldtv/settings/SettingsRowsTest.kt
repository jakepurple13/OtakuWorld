package com.programmersbox.animeworldtv.settings

import android.app.Application
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.TvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SettingsRowsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var rows by mutableStateOf(emptyList<SettingsRow>())
    private val calls = mutableListOf<String>()

    private fun show(vararg rows: SettingsRow) {
        this.rows = rows.asList()
        compose.setContent { TvTheme { Box(Modifier.fillMaxSize()) { SettingsRows(this@SettingsRowsTest.rows) } } }
    }

    private fun open(name: String, enabled: Boolean = true, busy: Boolean = false) =
        OpenRow(name, name, enabled = enabled, busy = busy) { calls += name }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    /** For a choice in the panel, whose row has the same text. */
    private fun assertFocused(text: String) = compose.onNode(isFocused()).assertTextEquals(text)
    private fun ok() = compose.press(Key.DirectionCenter)

    @Test
    fun an_open_row() {
        show(OpenRow("a", "Theme", detail = "Colors of the app", value = "Crimson") { calls += "a" })
        row("Theme").assertIsFocused().assert(hasText("Crimson")).assert(hasText("Colors of the app"))
        ok()
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun a_disabled_row_has_focus_and_does_nothing() {
        show(open("Off", enabled = false), open("Next"))
        row("Off").assertIsFocused().assertIsNotEnabled()
        ok()
        compose.press(Key.DirectionDown)
        ok()
        assertEquals(listOf("Next"), calls)
    }

    @Test
    fun a_busy_row_does_nothing_until_it_is_done() {
        show(open("Sync now", busy = true))
        val isTurning = hasAnyDescendant(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)) or
            hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)
        row("Sync now").assertIsFocused().assert(isTurning)
        ok()
        assertEquals(emptyList<String>(), calls)

        rows = listOf(open("Sync now"))
        compose.waitForIdle()
        row("Sync now").assertIsFocused()
        ok()
        assertEquals(listOf("Sync now"), calls)
    }

    @Test
    fun an_info_row_has_focus_and_does_nothing() {
        show(InfoRow("a", "Version", "34.0.0"), open("Next"))
        row("Version").assertIsFocused()
        ok()
        assertEquals(emptyList<String>(), calls)
    }

    // region Switches

    private var stored by mutableStateOf(false)
    private val writes = mutableListOf<Boolean>()

    private fun showSwitch() {
        compose.setContent {
            TvTheme {
                Box(Modifier.fillMaxSize()) { SettingsRows(listOf(SwitchRow("a", "Autoplay", on = stored) { writes += it })) }
            }
        }
    }

    @Test
    fun a_switch_shows_what_is_stored() {
        showSwitch()
        ok()
        assertEquals(listOf(true), writes)
        row("Autoplay").assertIsOff()
        stored = true
        row("Autoplay").assertIsOn()
        ok()
        assertEquals(listOf(true, false), writes)
    }

    @Test
    fun two_quick_presses_end_where_they_began() {
        showSwitch()
        compose.press(Key.DirectionCenter, times = 2)
        assertEquals(listOf(true, false), writes)
        ok()
        assertEquals(listOf(true, false, true), writes)
    }

    @Test
    fun a_press_that_was_not_stored_can_be_made_again() {
        showSwitch()
        ok()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        ok()
        assertEquals(listOf(true, true), writes)
    }

    @Test
    fun a_press_after_sync_changed_it_back_counts_from_what_is_shown() {
        showSwitch()
        ok()
        stored = true
        compose.waitForIdle()
        ok()
        stored = false
        compose.waitForIdle()
        ok()
        assertEquals(listOf(true, false, true), writes)
    }

    // endregion

    // region Choices

    private var size by mutableStateOf("Normal")

    private fun showChoice() = compose.setContent {
        TvTheme {
            Box(Modifier.fillMaxSize()) {
                val choice = ChoiceRow(
                    key = "size",
                    title = "Card size",
                    options = listOf("Small", "Normal", "Large"),
                    selected = size,
                    label = { "$it cards" },
                ) { size = it }
                SettingsRows(listOf(open("First"), choice))
            }
        }
    }

    @Test
    fun a_choice_opens_a_panel_on_the_current_one() {
        showChoice()
        compose.press(Key.DirectionDown)
        row("Card size").assertIsFocused().assert(hasText("Normal cards"))
        ok()
        assertFocused("Normal cards")
        compose.press(Key.DirectionDown)
        ok()
        assertEquals("Large", size)
        row("Card size").assertIsFocused().assert(hasText("Large cards"))

        ok()
        assertFocused("Large cards")
        compose.pressBack()
        row("Card size").assertIsFocused()
        assertEquals("Large", size)
    }

    // endregion

    // region Steps

    private var step by mutableIntStateOf(5)

    private fun showStep(enabled: Boolean = true) = compose.setContent {
        TvTheme {
            Box(Modifier.fillMaxSize()) {
                val steps = StepRow("step", "Check every", value = "$step hours", enabled = enabled) { up -> step += if (up) 1 else -1 }
                SettingsRows(listOf(open("Above"), steps, open("Below")))
            }
        }
    }

    @Test
    fun left_and_right_step() {
        showStep()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 2)
        row("Check every").assertIsFocused().assert(hasText("7 hours"))
        compose.press(Key.DirectionLeft)
        assertEquals(6, step)
        ok()
        assertEquals(6, step)
        compose.press(Key.DirectionDown)
        row("Below").assertIsFocused()
        compose.press(Key.DirectionUp, times = 2)
        row("Above").assertIsFocused()
        assertEquals(6, step)
    }

    @Test
    fun a_held_key_steps_at_a_rate_one_can_follow() {
        showStep()
        compose.press(Key.DirectionDown)
        val holdMillis = ViewConfiguration.getLongPressTimeout() * 2
        compose.hold(Key.DirectionRight)
        val steps = step - 5
        // The repeats of a remote come every 50 ms, after a pause
        assertTrue("$steps steps in $holdMillis ms", steps in 3..holdMillis / 100)
    }

    @Test
    fun a_disabled_step_row_keeps_its_value() {
        showStep(enabled = false)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        assertEquals(5, step)
        row("Check every").assertIsFocused()
    }

    // endregion

    // region Rows that come and go

    @Test
    fun a_row_that_goes_away() {
        var on by mutableStateOf(true)
        compose.setContent {
            TvTheme {
                Box(Modifier.fillMaxSize()) {
                    SettingsRows(
                        listOfNotNull(SwitchRow("check", "Check", on = on) { on = it }, open("Interval").takeIf { on }, open("Errors"))
                    )
                }
            }
        }
        row("Check").assertIsFocused()
        ok()
        row("Interval").assertDoesNotExist()
        row("Check").assertIsFocused().assertIsOff()
        compose.press(Key.DirectionDown)
        row("Errors").assertIsFocused()
    }

    @Test
    fun the_focused_row_goes_away() {
        show(open("a"), open("b"), open("c"))
        compose.press(Key.DirectionDown)
        rows = listOf(open("a"), open("c"))
        compose.waitForIdle()
        row("c").assertIsFocused()
        rows = listOf(open("a"))
        compose.waitForIdle()
        row("a").assertIsFocused()
    }

    @Test
    fun a_choice_that_goes_away_closes_its_panel() {
        val choice = ChoiceRow("size", "Card size", options = listOf("Small", "Large"), selected = "Large", label = { it }) {}
        show(open("a"), choice, open("c"))
        compose.press(Key.DirectionDown)
        ok()
        assertFocused("Large")
        rows = listOf(open("a"), open("c"))
        compose.waitForIdle()
        row("c").assertIsFocused()
        row("Large").assertDoesNotExist()
    }

    @Test
    fun rows_that_are_read_later_get_focus() {
        show()
        rows = List(20) { open("Row $it") }
        compose.waitForIdle()
        row("Row 0").assertIsFocused()
        compose.press(Key.DirectionDown, times = 19)
        row("Row 19").assertIsFocused().assertIsDisplayed()
    }

    // endregion

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_long_title_in_big_letters_does_not_cut_off_the_value() {
        val title = "Check every one of your favorites for new episodes"
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                TvTheme {
                    Box(Modifier.fillMaxSize()) {
                        SettingsRows(
                            listOf(
                                OpenRow("a", title, value = "Every 6 hours") {},
                                StepRow("b", title, value = "Every 12 hours") {},
                                SwitchRow("c", title, detail = "Also while the TV is asleep", on = true) {},
                            ),
                            Modifier.width(534.dp),
                        )
                    }
                }
            }
        }
        listOf(title, "Every 6 hours", "Every 12 hours", "Also while the TV is asleep").forEach { text ->
            val nodes = compose.onAllNodes(hasText(text), useUnmergedTree = true)
            repeat(nodes.fetchSemanticsNodes().size) { index ->
                val results = mutableListOf<TextLayoutResult>()
                nodes[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results); Unit }
                assertFalse("$text is cut off", results.single().hasVisualOverflow)
            }
        }
        compose.onNode(hasText("Every 6 hours"), useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("Every 12 hours"), useUnmergedTree = true).assertIsDisplayed()
    }
}
