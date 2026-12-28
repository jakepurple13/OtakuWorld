package com.programmersbox.animeworldtv.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.press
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
class TvFocusTest {

    @get:Rule
    val compose = createComposeRule()

    private val keys = mutableStateListOf<String>()

    private fun items(count: Int) = List(count) { "item $it" }

    /** About six rows fit, so longer lists scroll. */
    @Composable
    private fun Screen(
        first: String? = keys.firstOrNull(),
        state: LazyListState = rememberLazyListState(),
    ) {
        val memory = rememberTvFocusMemory()
        val shown = keys.toList()
        LazyColumn(Modifier.height(300.dp), state = state) {
            items(shown, key = { it }) { key ->
                TvRow(key, onClick = {}, modifier = Modifier.animateItem().testTag(key).focusMemory(memory, key))
            }
        }
        RestoreFocus(memory, shown, first)
    }

    private fun assertFocused(key: String) = compose.onNodeWithTag(key).assertIsFocused()

    @Test
    fun first_item_is_focused_on_entry() {
        keys += items(5)
        compose.setContent { TvTheme { Screen(first = "item 1") } }
        assertFocused("item 1")
    }

    @Test
    fun first_item_is_focused_once_a_slow_list_loads() {
        compose.setContent { TvTheme { Screen() } }
        compose.waitForIdle()
        keys += items(5)
        assertFocused("item 0")
    }

    @Test
    fun focus_returns_to_the_item_that_opened_a_screen() {
        keys += items(30)
        var showing by mutableStateOf(true)
        compose.setContent {
            TvTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) holder.SaveableStateProvider("list") { Screen() } else TvButton("Other", onClick = {})
            }
        }
        // Far enough down that the list has scrolled
        compose.press(Key.DirectionDown, times = 12)
        assertFocused("item 12")

        showing = false
        compose.waitForIdle()
        showing = true
        assertFocused("item 12")
    }

    @Test
    fun focus_returns_even_when_the_list_loads_after_the_screen() {
        keys += items(5)
        var showing by mutableStateOf(true)
        compose.setContent {
            TvTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) holder.SaveableStateProvider("list") { Screen() } else TvButton("Other", onClick = {})
            }
        }
        compose.press(Key.DirectionDown, times = 3)

        showing = false
        compose.waitForIdle()
        keys.clear()
        keys += "loading"
        showing = true
        assertFocused("loading")

        keys += items(5)
        assertFocused("item 3")
    }

    @Test
    fun focus_returns_into_a_lazy_list_that_is_below_plain_buttons() {
        var showing by mutableStateOf(true)
        compose.setContent {
            TvTheme {
                val holder = rememberSaveableStateHolder()
                if (showing) {
                    holder.SaveableStateProvider("list") {
                        val memory = rememberTvFocusMemory()
                        val rows = items(30)
                        Column {
                            TvButton("Source", onClick = {}, modifier = Modifier.testTag("source").focusMemory(memory, "source"))
                            LazyColumn(Modifier.height(300.dp)) {
                                items(rows, key = { it }) {
                                    TvRow(it, onClick = {}, modifier = Modifier.testTag(it).focusMemory(memory, it))
                                }
                            }
                        }
                        RestoreFocus(memory, listOf("source") + rows, "source")
                    }
                }
            }
        }
        assertFocused("source")
        compose.press(Key.DirectionDown, times = 10)
        assertFocused("item 9")

        showing = false
        compose.waitForIdle()
        showing = true
        assertFocused("item 9")
    }

    @Test
    fun late_items_do_not_move_focus_the_user_already_moved() {
        keys += listOf("source", "chip")
        var first by mutableStateOf("source")
        compose.setContent { TvTheme { Screen(first = first) } }
        assertFocused("source")
        compose.press(Key.DirectionDown)

        first = "item 0"
        keys += items(3)
        assertFocused("chip")
    }

    @Test
    fun focus_follows_the_first_item_until_the_user_moves() {
        keys += "source"
        var first by mutableStateOf("source")
        compose.setContent { TvTheme { Screen(first = first) } }
        assertFocused("source")

        first = "item 0"
        keys += items(3)
        assertFocused("item 0")
    }

    @Test
    fun focus_moves_on_when_the_focused_item_disappears() {
        keys += items(5)
        compose.setContent { TvTheme { Screen() } }
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("item 3")

        keys -= "item 3"
        assertFocused("item 0")

        // Focus really works from there
        compose.press(Key.DirectionDown)
        assertFocused("item 1")
    }

    @Test
    fun focus_comes_back_when_the_list_empties_and_loads_again() {
        keys += items(5)
        compose.setContent { TvTheme { Screen() } }
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("item 3")

        keys.clear()
        compose.waitForIdle()
        keys += items(5)
        assertFocused("item 3")
    }

    @Test
    fun focus_goes_to_the_nearest_item_when_the_first_is_scrolled_off() {
        keys += items(30)
        compose.setContent { TvTheme { Screen() } }
        compose.press(Key.DirectionDown, times = 20)
        assertFocused("item 20")

        keys -= "item 20"
        compose.waitForIdle()
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.TestTag]
        assertTrue(focused, focused == "item 19" || focused == "item 21")
    }

    @Test
    fun a_focused_item_scrolled_off_screen_keeps_focus() {
        keys += items(30)
        lateinit var state: LazyListState
        compose.setContent {
            state = rememberLazyListState()
            TvTheme { Screen(state = state) }
        }
        compose.press(Key.DirectionDown)

        compose.runOnIdle { state.requestScrollToItem(20) }
        compose.waitForIdle()
        assertFocused("item 1")
    }

    @Test
    fun plain_columns_recover_too() {
        keys += items(4)
        compose.setContent {
            TvTheme {
                val memory = rememberTvFocusMemory()
                val shown = keys.toList()
                Column {
                    shown.forEach { TvButton(it, onClick = {}, modifier = Modifier.testTag(it).focusMemory(memory, it)) }
                }
                RestoreFocus(memory, shown, shown.firstOrNull())
            }
        }
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("item 2")

        keys -= "item 2"
        assertFocused("item 0")
    }
}
