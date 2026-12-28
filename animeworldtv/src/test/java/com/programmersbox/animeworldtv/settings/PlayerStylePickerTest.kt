package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import org.junit.Assert.assertEquals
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
class PlayerStylePickerTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var selected by mutableStateOf(PlayerStyle.Floating)
    private val chosen = mutableListOf<PlayerStyle>()
    private var starts = 0

    private fun show(firstRun: Boolean = false, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TvTheme {
                PlayerStylePicker(selected, onSelect = { chosen += it }, onStart = if (firstRun) ({ starts++ }) else null)
            }
        }
    }

    private fun card(name: String) = compose.onNode(hasClickAction() and hasText(name, substring = true))
    private fun assertMarked(name: String) = listOf("Classic", "Floating", "Cinematic").forEach {
        card(it).assert(hasText(if (it == name) "$it (selected)" else it))
    }

    @Test
    fun ok_chooses_and_moving_does_not() {
        show()
        card("Floating").assertIsFocused()
        assertMarked("Floating")
        compose.onNodeWithText("Player style").assertExists()
        compose.onNodeWithText("Start watching").assertDoesNotExist()
        compose.press(Key.DirectionRight)
        card("Cinematic").assertIsFocused()
        assertMarked("Floating")
        assertEquals(emptyList<PlayerStyle>(), chosen)

        compose.press(Key.DirectionCenter)
        assertEquals(listOf(PlayerStyle.Theater), chosen)
        // Until it is stored
        assertMarked("Floating")
    }

    @Test
    fun each_says_what_it_is() {
        show()
        card("Classic").assert(hasText("Full-width bars that slide in"))
        card("Floating").assert(hasText("Rounded pills and a dock"))
        card("Cinematic").assert(hasText("No boxes, soft fade at the edges"))
    }

    @Test
    fun another_style_from_sync_only_moves_the_mark() {
        show()
        selected = PlayerStyle.Classic
        compose.waitForIdle()
        assertMarked("Classic")
        card("Floating").assertIsFocused()
        card("Classic").assertIsNotFocused()
    }

    @Test
    fun a_focused_card_grows_as_every_card_and_stays_on_the_screen() {
        show()
        val pictures = compose.onAllNodesWithTag(PREVIEW_TAG, useUnmergedTree = true)
        fun width(index: Int) = pictures[index].getBoundsInRoot().run { right - left }
        val usual = width(0)
        compose.press(Key.DirectionLeft)
        assertEquals(usual.value * 1.08f, width(0).value, .5f)
        assertTrue(pictures[0].getBoundsInRoot().left > TvSizes.RailClosed)
        assertTrue(pictures[0].getBoundsInRoot().right < pictures[1].getBoundsInRoot().left)
        compose.press(Key.DirectionRight, times = 2)
        assertEquals(usual.value * 1.08f, width(2).value, .5f)
        assertTrue(pictures[2].getBoundsInRoot().right < 940.dp)
        assertTrue(pictures[2].getBoundsInRoot().left > pictures[1].getBoundsInRoot().right)
    }

    @Test
    fun the_first_run_goes_on_from_any_card() {
        show(firstRun = true, fontScale = 1.3f)
        compose.onNodeWithText("Pick a player style").assertExists()
        compose.onNodeWithText("You can change it later in Settings.").assertExists()
        listOf("Floating", "Cinematic", "Classic").forEach { name ->
            repeat(2) { compose.press(Key.DirectionLeft) }
            if (name != "Classic") compose.press(Key.DirectionRight, times = if (name == "Floating") 1 else 2)
            card(name).assertIsFocused()
            val bounds = card(name).getBoundsInRoot()
            assertTrue("$bounds", bounds.left >= TvSizes.SafeX && bounds.right <= 960.dp - TvSizes.SafeX)
            compose.press(Key.DirectionDown)
            card("Start watching").assertIsFocused()
            compose.press(Key.DirectionUp)
        }
        compose.press(Key.DirectionDown)
        assertTrue(card("Start watching").getBoundsInRoot().bottom <= 540.dp - TvSizes.SafeY)
        compose.press(Key.DirectionCenter)
        assertEquals(1, starts)
        assertEquals(emptyList<PlayerStyle>(), chosen)
    }
}
