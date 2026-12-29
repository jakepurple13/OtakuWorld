package com.programmersbox.animeworldtv.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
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
class TvPanelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val covers = mutableStateListOf("cover 0", "cover 1", "cover 2")
    private var opens = 0
    private var open by mutableStateOf(false)
    private val clicked = mutableListOf<String>()

    private fun item(name: String, selected: Boolean = false, onClick: () -> Unit = {}) =
        TvPanelItem(key = name, title = name, selected = selected) {
            clicked += name
            onClick()
        }

    @Composable
    private fun Page(panel: @Composable () -> Unit) {
        TvTheme {
            Box {
                val memory = rememberTvFocusMemory()
                val shown = covers.toList()
                Row {
                    shown.forEach {
                        TvCoverCard(
                            title = it,
                            imageUrl = "",
                            headers = emptyMap(),
                            onClick = { opens++ },
                            onHold = { open = true },
                            modifier = Modifier.testTag(it).focusMemory(memory, it),
                        )
                    }
                }
                RestoreFocus(memory, shown, shown.firstOrNull())
                panel()
            }
        }
    }

    private fun show(vararg items: TvPanelItem) = compose.setContent {
        Page { TvPanel(open, "Menu", null, items.toList(), onDismiss = { open = false }) }
    }

    /** Opens the panel from the second cover, as a user does. */
    private fun openPanel() {
        compose.press(Key.DirectionRight)
        compose.onNodeWithTag("cover 1").assertIsFocused()
        compose.hold(Key.DirectionCenter)
        assertTrue(open)
    }

    private fun assertRowFocused(text: String) = compose.onNode(isFocused() and hasText(text)).assertExists()

    @Test
    fun panel_focuses_the_selected_row() {
        show(item("a"), item("b"), item("c", selected = true))
        openPanel()
        assertRowFocused("c")
    }

    @Test
    fun panel_focuses_the_first_row_when_none_is_selected() {
        show(item("a"), item("b"))
        openPanel()
        assertRowFocused("a")
    }

    @Test
    fun panel_focuses_a_selected_row_far_down_the_list() {
        show(*Array(60) { item("row $it", selected = it == 45) })
        openPanel()
        assertRowFocused("row 45")
    }

    @Test
    fun a_panel_opened_again_starts_on_its_first_row_even_while_it_slides_away() {
        show(*Array(30) { item("row $it") })
        openPanel()
        compose.press(Key.DirectionDown, times = 20)
        assertRowFocused("row 20")

        compose.mainClock.autoAdvance = false
        compose.pressBack()
        compose.passTime(100)
        compose.onNodeWithText("Menu").assertExists()
        compose.onNodeWithTag("cover 1").assertIsFocused()
        open = true
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertRowFocused("row 0")
    }

    @Test
    fun rows_that_go_as_the_panel_closes_stay_while_it_slides_away() {
        compose.setContent {
            Page { TvPanel(open, "Menu", null, if (open) listOf(item("a")) else emptyList(), onDismiss = { open = false }) }
        }
        openPanel()
        compose.mainClock.autoAdvance = false
        compose.pressBack()
        compose.passTime(100)
        compose.onNodeWithText("a").assertExists()
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    /** The first row can be the one that does something, and the user is about to press OK. */
    @Test
    fun a_row_that_goes_away_hands_focus_to_its_neighbor() {
        var names by mutableStateOf(listOf("a", "b", "c", "d"))
        compose.setContent { Page { TvPanel(open, "Panel", null, names.map { item(it) }, onDismiss = { open = false }) } }
        openPanel()
        compose.press(Key.DirectionDown, times = 2)
        assertRowFocused("c")

        names = names - "c"
        compose.waitForIdle()
        assertRowFocused("d")
        names = names - "d"
        compose.waitForIdle()
        assertRowFocused("b")
    }

    @Test
    fun panel_keeps_focus_inside() {
        show(item("a"), item("b"))
        openPanel()
        compose.press(Key.DirectionLeft)
        assertRowFocused("a")
        compose.press(Key.DirectionUp)
        assertRowFocused("a")
        compose.press(Key.DirectionDown)
        assertRowFocused("b")
        compose.press(Key.DirectionDown)
        assertRowFocused("b")
        compose.press(Key.DirectionLeft)
        assertRowFocused("b")
    }

    @Test
    fun letting_go_of_hold_does_not_press_the_panel() {
        show(item("a"), item("b"))
        openPanel()
        assertEquals(emptyList<String>(), clicked)
        assertTrue(open)
        assertEquals(0, opens)

        compose.press(Key.DirectionCenter)
        assertEquals(listOf("a"), clicked)
        assertFalse(open)
    }

    @Test
    fun a_cover_can_be_held_and_pressed_again_after_its_panel_closes() {
        show(item("a"))
        openPanel()
        compose.pressBack()

        compose.press(Key.DirectionCenter)
        assertEquals(1, opens)
        compose.hold(Key.DirectionCenter)
        assertTrue(open)
        assertEquals(emptyList<String>(), clicked)
        assertEquals(1, opens)
    }

    @Test
    fun back_closes_the_panel_and_restores_focus() {
        show(item("a"), item("b"))
        openPanel()
        compose.press(Key.DirectionDown)

        compose.pressBack()
        assertFalse(open)
        compose.onNodeWithTag("cover 1").assertIsFocused()
        compose.onNodeWithText("Menu").assertDoesNotExist()
    }

    @Test
    fun choosing_a_row_restores_focus() {
        show(item("a"))
        openPanel()
        compose.press(Key.DirectionCenter)
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    @Test
    fun focus_recovers_when_the_choice_removes_the_opener() {
        show(item("Remove") { covers -= "cover 1" })
        openPanel()
        compose.press(Key.DirectionCenter)
        compose.onNodeWithTag("cover 0").assertIsFocused()
    }

    @Test
    fun focus_is_restored_when_the_panel_is_removed_instead_of_hidden() {
        compose.setContent {
            Page { if (open) TvPanel(true, "Menu", null, listOf(item("a")), onDismiss = { open = false }) }
        }
        openPanel()
        assertRowFocused("a")
        compose.pressBack()
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    @Test
    fun a_panel_opened_from_a_panel_goes_back_to_the_page() {
        var second by mutableStateOf(false)
        compose.setContent {
            Page {
                TvPanel(open, "Menu", null, listOf(item("More") { second = true }), onDismiss = { open = false })
                TvPanel(second, "More", null, listOf(item("b")), onDismiss = { second = false })
            }
        }
        openPanel()
        compose.press(Key.DirectionCenter)
        assertRowFocused("b")
        compose.pressBack()
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    @Test
    fun a_panel_over_a_panel_goes_back_one_level() {
        var speed by mutableStateOf(false)
        val rows = listOf(item("Size"), TvPanelItem("Speed", "Speed", closes = false) { speed = true })
        compose.setContent {
            Page {
                TvPanel(open, "Picture", null, rows, onDismiss = { open = false })
                TvPanel(speed, "Speed", null, listOf(item("1x")), onDismiss = { speed = false })
            }
        }
        openPanel()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertRowFocused("1x")
        compose.pressBack()
        assertTrue(open)
        assertRowFocused("Speed")
        compose.pressBack()
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    @Test
    fun focus_returns_to_an_opener_without_a_focus_memory() {
        compose.setContent {
            TvTheme {
                Box {
                    Row {
                        TvButton("One", onClick = {})
                        TvButton("Two", onClick = { open = true })
                    }
                    TvPanel(open, "Menu", null, listOf(item("a")), onDismiss = { open = false })
                }
            }
        }
        compose.press(Key.DirectionRight, times = 2)
        assertRowFocused("Two")
        compose.press(Key.DirectionCenter)
        assertRowFocused("a")
        compose.pressBack()
        assertRowFocused("Two")
    }

    @Test
    fun a_panel_of_plain_text_still_holds_focus() {
        compose.setContent {
            Page { TvPanelFrame(open, "About", null, onDismiss = { open = false }) { Text("Long text") } }
        }
        openPanel()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionLeft)
        assertEquals(0, opens)
        assertRowFocused("About")
        compose.pressBack()
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    @Test
    fun focus_comes_back_when_the_page_was_empty_as_the_panel_closed() {
        show(item("a"))
        openPanel()
        covers.clear()
        compose.waitForIdle()
        compose.pressBack()

        covers += listOf("cover 5", "cover 6")
        compose.onNodeWithTag("cover 5").assertIsFocused()
    }

    @Test
    fun focus_comes_back_after_a_choice_that_empties_a_lazy_page() {
        compose.setContent {
            TvTheme {
                Box {
                    val memory = rememberTvFocusMemory()
                    val shown = covers.toList()
                    LazyRow {
                        items(shown, key = { it }) {
                            TvCoverCard(
                                title = it,
                                imageUrl = "",
                                headers = emptyMap(),
                                onClick = { opens++ },
                                onHold = { open = true },
                                modifier = Modifier.testTag(it).focusMemory(memory, it),
                            )
                        }
                    }
                    RestoreFocus(memory, shown, shown.firstOrNull())
                    TvPanel(open, "Menu", null, listOf(item("Reload") { covers.clear() }), onDismiss = { open = false })
                }
            }
        }
        openPanel()
        compose.press(Key.DirectionCenter)
        assertFalse(open)

        covers += listOf("cover 5", "cover 1")
        // The remembered cover is back, so it wins over the first one
        compose.onNodeWithTag("cover 1").assertIsFocused()
    }

    @Test
    fun panel_content_stays_inside_the_safe_area() {
        show(item("a"), item("b"))
        openPanel()
        // The panel is the right 340 dp of 960. The focused row is a little larger, so measure the other one.
        compose.onNodeWithText("b").assertLeftPositionInRootIsEqualTo(644.dp)
        assertEquals(912.dp, compose.onNodeWithText("b").getBoundsInRoot().right)
    }

    @Test
    fun panel_frame_content_stays_inside_the_safe_area() {
        compose.setContent {
            Page {
                TvPanelFrame(open, "About", null, onDismiss = { open = false }) {
                    Box(Modifier.fillMaxWidth().height(10.dp).testTag("content"))
                }
            }
        }
        openPanel()
        compose.onNodeWithTag("content").assertLeftPositionInRootIsEqualTo(644.dp)
        assertEquals(912.dp, compose.onNodeWithTag("content").getBoundsInRoot().right)
    }
}
