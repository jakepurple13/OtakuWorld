package com.programmersbox.animeworldtv.settings

import android.app.Application
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandlerObject
import com.programmersbox.datastore.ProtoStoreHandler
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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

    // region Things beside each other

    private var start by mutableStateOf("two")

    private fun showItems() {
        compose.setContent {
            TvTheme {
                CompositionLocalProvider(LocalIsTopPage provides { isTop }) {
                    Box(Modifier.fillMaxSize()) {
                        SettingsRows(
                            listOf(
                                open("Above"),
                                ItemsRow("items", "Numbers", start) { items ->
                                    Row {
                                        listOf("one", "two", "three").forEach {
                                            TvChip(it, selected = it == start, onClick = { items.press(it); calls += it }, items.place(it))
                                        }
                                    }
                                },
                                open("Below"),
                            )
                        )
                    }
                }
                // Another page
                if (!isTop) {
                    val memory = rememberTvFocusMemory()
                    TvChip("Other", selected = false, onClick = {}, Modifier.focusMemory(memory, "other"))
                    RestoreFocus(memory, listOf("other"), "other")
                }
            }
        }
    }

    private var isTop by mutableStateOf(true)

    @Test
    fun coming_to_things_beside_each_other_leads_to_the_chosen_one() {
        showItems()
        row("Above").assertIsFocused()
        compose.press(Key.DirectionDown)
        row("two").assertIsFocused()
        compose.press(Key.DirectionRight, times = 2)
        row("three").assertIsFocused()
        compose.press(Key.DirectionDown)
        row("Below").assertIsFocused()
        compose.press(Key.DirectionUp)
        row("two").assertIsFocused()
        compose.press(Key.DirectionLeft)
        row("one").assertIsFocused()
        ok()
        row("one").assertIsFocused()
        assertEquals(listOf("one"), calls)
        compose.press(Key.DirectionUp)
        row("Above").assertIsFocused()
        // Another one is chosen, also by something else
        start = "three"
        compose.press(Key.DirectionDown)
        row("three").assertIsFocused()
    }

    @Test
    fun the_page_comes_back_to_the_chosen_thing() {
        showItems()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        row("three").assertIsFocused()
        isTop = false
        compose.waitForIdle()
        row("Other").assertIsFocused()
        isTop = true
        compose.waitForIdle()
        row("two").assertIsFocused()
    }

    // endregion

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

    @Test
    fun three_fast_presses_while_the_first_shows_for_a_moment() {
        showSwitch()
        compose.press(Key.DirectionCenter, times = 2)
        stored = true
        compose.waitForIdle()
        ok()
        assertEquals(listOf(true, false, true), writes)
        stored = false
        compose.waitForIdle()
        stored = true
        compose.waitForIdle()
        ok()
        assertEquals(listOf(true, false, true, false), writes)
    }

    @Test
    fun a_press_long_after_the_last_one_was_stored_counts_from_what_is_shown() {
        showSwitch()
        compose.press(Key.DirectionCenter, times = 2)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        stored = true
        compose.waitForIdle()
        ok()
        assertEquals(listOf(true, false, false), writes)
    }

    // The three kinds of stores that settings are in
    @Test
    fun every_kind_of_store_can_be_followed() = runBlocking {
        otakuDataStore = TestPreferences()
        val plain = DataStoreHandler(stringPreferencesKey("plain"), "a")
        val mapped = DataStoreHandlerObject(stringPreferencesKey("mapped"), 1, { it.toInt() }, { "$it" })
        val messages = object : DataStore<Boolean> {
            override val data = MutableStateFlow(false)
            override suspend fun updateData(transform: suspend (Boolean) -> Boolean) = transform(data.value).also { data.value = it }
        }
        val proto = ProtoStoreHandler<Boolean, DataStore<Boolean>, Boolean>(messages, { it }, { it }, false)
        compose.setContent {
            val values = listOf(plain.stored { asFlow() }, mapped.stored { asFlow() }, proto.stored { asFlow() })
            TvTheme { Text(values.joinToString()) }
        }
        compose.runUntil { compose.onAllNodes(hasText("a, 1, false")).fetchSemanticsNodes().isNotEmpty() }
        plain.set("b")
        mapped.set(2)
        proto.set(true)
        compose.runUntil { compose.onAllNodes(hasText("b, 2, true")).fetchSemanticsNodes().isNotEmpty() }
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

    // region What is drawn

    /** The pixels of the row, from [start] to [end]. */
    private fun colors(text: String, start: Dp, end: Dp): List<Color> {
        compose.mainClock.advanceTimeBy(1_000)
        val pixels = row(text).captureToImage().toPixelMap()
        val columns = with(compose.density) { start.roundToPx()..<end.roundToPx() }
        return columns.flatMap { x -> (0 until pixels.height).map { y -> pixels[x, y] } }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + .05f) / (dark + .05f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_step_row_shows_an_arrow_on_both_sides_of_its_value() {
        showStep()
        // Its colors don't let the window show through while it has focus
        compose.press(Key.DirectionDown)
        val bounds = row("Check every").getBoundsInRoot()
        val value = compose.onNode(hasText("5 hours"), useUnmergedTree = true).getBoundsInRoot()
        val left = value.left - bounds.left
        val right = value.right - bounds.left
        listOf(left - 24.dp to left, right to right + 24.dp).forEach { (start, end) ->
            val shown = colors("Check every", start, end)
            assertTrue("$start to $end", shown.any { contrast(it, shown.first()) > 4.5f })
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_ring_of_a_busy_row_can_be_seen_while_it_has_focus() {
        show(open("Sync now", busy = true))
        row("Sync now").assertIsFocused()
        val width = row("Sync now").getBoundsInRoot().width
        val shown = colors("Sync now", width - 40.dp, width - 16.dp)
        assertTrue("${shown.maxOf { contrast(it, shown.first()) }}", shown.any { contrast(it, shown.first()) > 4.5f })
    }

    @Test
    fun only_the_rows_on_screen_are_made() {
        show(*Array(100) { open("Row $it") })
        assertTrue(compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size < 30)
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
