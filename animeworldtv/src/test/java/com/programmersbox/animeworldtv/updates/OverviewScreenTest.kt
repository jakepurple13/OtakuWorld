package com.programmersbox.animeworldtv.updates

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.LibraryFixture
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.goToDailyOverview
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.contrast
import com.programmersbox.animeworldtv.ui.everyLook
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.telemetry.events.OpenedFrom
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class OverviewScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    // Once, because midnight may pass during a test
    private val today = LocalDate.now()

    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun ok() = compose.press(Key.DirectionCenter)

    private fun yesterdayAt(hour: Int, daysAgo: Long = 1) =
        today.minusDays(daysAgo).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Three parts of Ember and then one of Harbor. */
    private fun watchedFour() {
        library.startedYesterday = 4
        library.watched("Ember", yesterdayAt(20))
        library.watched("Harbor", yesterdayAt(22))
        library.finished("Ember", 1, yesterdayAt(19))
        library.finished("Ember", 2, yesterdayAt(20))
        library.finished("Ember", 3, yesterdayAt(20))
        library.finished("Harbor", 1, yesterdayAt(22))
    }

    /** Opens the page with the button on Updates. */
    private fun show(focused: String) {
        library.install(library.hoshi, library.kitsune)
        library.show(TvDestination.Updates)
        compose.press(Key.DirectionRight)
        assertFocused("Yesterday")
        ok()
        library.waitForFocus(focused)
    }

    /** Writes [text] once [gate] is open, or fails when that is null. */
    private class Engine(private val text: String?, private val gate: CompletableDeferred<Unit>) : SummaryEngine {
        override val id = SummaryEngineId.Local
        override val onDevice = true
        override suspend fun label() = "Model"
        override suspend fun status() = EngineStatus.Ready
        override fun generate(system: String, user: String) = error("unused")
        override fun summarize(facts: DailyFacts): Flow<String> = flow {
            gate.await()
            emit(checkNotNull(text))
        }
    }

    private fun colorBelow(count: SemanticsNodeInteraction): Color {
        val bounds = count.getBoundsInRoot()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val x = (bounds.left + bounds.right) / 2
        return with(compose.density) { pixels[x.roundToPx(), (bounds.bottom + 6.dp).roundToPx()] }
    }

    @Test
    fun the_hours_of_the_graph() {
        fun hours(vararg watched: Int) = hourRange(List(24) { hour -> watched.count { it == hour } })
        assertEquals(18..23, hours(19, 20, 20, 22))
        assertEquals(0..5, hours(0))
        assertEquals(0..23, hours(1, 23))
        assertEquals(18..23, hours(23))
        for (first in 0..23) for (last in first..23) {
            val range = hours(first, last)
            assertTrue("$first and $last give $range", range.count() >= 6 && range.first >= 0 && range.last <= 23)
            assertTrue("$first and $last give $range", first in range && last in range)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun yesterday() {
        watchedFour()
        library.summaryEngine = Engine("An evening with Ember.", CompletableDeferred(Unit))
        show("Keep going with Harbor")
        compose.onNodeWithText("Yesterday you watched 4 episodes").assertIsDisplayed()
        library.waitFor(hasText("An evening with Ember."))
        compose.onNodeWithContentDescription("1 episode at 7 PM, 2 episodes at 8 PM, 1 episode at 10 PM").assertIsDisplayed()

        listOf("6 PM", "7 PM", "8 PM", "9 PM", "10 PM", "11 PM").forEach {
            compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
        val accent = Color(0xFFFF6D80)
        assertEquals(accent, colorBelow(compose.onNodeWithText("2", useUnmergedTree = true)))
        val others = compose.onAllNodes(hasText("1"), useUnmergedTree = true)
        assertEquals(2, others.fetchSemanticsNodes().size)
        repeat(2) { assertNotEquals(accent, colorBelow(others[it])) }

        compose.pressBack()
        assertFocused("Yesterday")
    }

    @Test
    fun one_episode() {
        library.startedYesterday = 1
        library.watched("Ember", yesterdayAt(0))
        library.finished("Ember", 1, yesterdayAt(0))
        show("Keep going with Ember")
        compose.onNodeWithText("Yesterday you watched 1 episode").assertIsDisplayed()
        compose.onNodeWithContentDescription("1 episode at 12 AM").assertIsDisplayed()
    }

    @Test
    fun without_a_model_the_words_are_about_watching() {
        watchedFour()
        show("Keep going with Harbor")
        compose.onNodeWithText("You watched Ember and Harbor.").assertIsDisplayed()
        compose.onNode(hasText("read", substring = true, ignoreCase = true)).assertDoesNotExist()
    }

    @Test
    fun keep_going() {
        watchedFour()
        library.started("Ember")
        library.started("Harbor")
        show("Keep going with Harbor")
        ok()
        library.waitForPlayed()
        assertEquals(listOf("https://hoshi.example/Harbor/3"), library.played)
        assertEquals(emptyList<String>(), library.opened)
        compose.pressBack()
        library.waitForFocus("Keep going with Harbor")
    }

    @Test
    fun keep_going_opens_details_once() {
        watchedFour()
        library.started("Ember")
        // As if History opened it
        val harbor = KmpItemModel("Harbor", "", "https://hoshi.example/Harbor", "", library.hoshi)
        library.navigation.details(harbor, OpenedFrom.HISTORY)
        val details = library.navigation.backStack.last()
        show("Keep going with Harbor")
        ok()
        assertEquals(
            listOf(TvHome, TvDestination.Updates.key, Screen.DailyOverview(), details),
            library.navigation.backStack.toList(),
        )
        assertEquals(emptyList<String>(), library.played)
        compose.pressBack()
        assertFocused("Keep going with Harbor")
        compose.pressBack()
        assertFocused("Yesterday")
    }

    @Test
    fun it_opens_once() {
        show("Go back")
        compose.runOnIdle {
            library.navigation.details(KmpItemModel("Ember", "", "https://hoshi.example/Ember", "", library.hoshi), OpenedFrom.HISTORY)
            library.navigation.goToDailyOverview()
        }
        library.waitForFocus("Go back")
        assertEquals(1, library.navigation.backStack.count { it is Screen.DailyOverview })
        assertEquals(Screen.DailyOverview(), library.navigation.backStack.last())
    }

    @Test
    fun a_quiet_day() {
        library.updated("Ember", yesterdayAt(12))
        library.updated("Harbor", yesterdayAt(12, daysAgo = 2))
        show("Go back")
        compose.onNodeWithText("Nothing watched yesterday").assertIsDisplayed()
        compose.onNode(hasContentDescription("episode", substring = true)).assertDoesNotExist()
        library.control("Harbor").assertDoesNotExist()

        compose.press(Key.DirectionRight, times = 2)
        library.control("Ember").assertIsDisplayed()
        compose.onNode(hasText("1 new episode: Part 4")).assertIsDisplayed()
        assertFocused("Ember")
        ok()
        assertEquals(listOf("Ember from Hoshi Stream"), library.opened)
        compose.pressBack()
        assertFocused("Ember")
        compose.press(Key.DirectionLeft, times = 2)
        assertFocused("Go back")
        ok()
        assertFocused("Yesterday")
    }

    @Test
    fun nothing_at_all() {
        show("Go back")
        compose.onNodeWithText("Nothing watched yesterday").assertIsDisplayed()
        compose.onNodeWithText("New episodes").assertDoesNotExist()
        compose.pressBack()
        assertFocused("Yesterday")
    }

    // An episode counts when it starts, and is marked as watched near its end
    @Test
    fun an_episode_that_was_only_started() {
        library.startedYesterday = 1
        show("Go back")
        compose.onNodeWithText("Yesterday you watched 1 episode").assertIsDisplayed()
        compose.onNode(hasContentDescription("episode", substring = true)).assertDoesNotExist()
    }

    // Every opening of the player counts as a start
    @Test
    fun one_episode_that_was_started_three_times() {
        library.startedYesterday = 3
        library.watched("Ember", yesterdayAt(20))
        library.finished("Ember", 1, yesterdayAt(20))
        show("Keep going with Ember")
        compose.onNodeWithText("Yesterday you watched 1 episode").assertIsDisplayed()
        compose.onNodeWithContentDescription("1 episode at 8 PM").assertIsDisplayed()
    }

    @Test
    fun more_episodes_finished_than_started() {
        library.startedYesterday = 1
        library.watched("Ember", yesterdayAt(20))
        library.finished("Ember", 1, yesterdayAt(20))
        library.finished("Ember", 2, yesterdayAt(20))
        show("Keep going with Ember")
        compose.onNodeWithText("Yesterday you watched 2 episodes").assertIsDisplayed()
        compose.onNodeWithContentDescription("2 episodes at 8 PM").assertIsDisplayed()
    }

    // The two are stored and synced apart, so there can be episodes without a count
    @Test
    fun episodes_that_were_watched_elsewhere() {
        watchedFour()
        library.startedYesterday = 0
        show("Keep going with Harbor")
        compose.onNodeWithText("Yesterday you watched 4 episodes").assertIsDisplayed()
    }

    // Nothing is known of it but its URL
    @Test
    fun a_title_that_was_removed_from_the_history() {
        library.startedYesterday = 1
        library.finished("Ember", 1, yesterdayAt(20))
        show("Go back")
        compose.onNodeWithText("Yesterday you watched 1 episode").assertIsDisplayed()
        compose.onNode(hasText("hoshi", substring = true)).assertDoesNotExist()
    }

    @Test
    fun the_text_arrives_later() {
        watchedFour()
        library.updated("Lantern", yesterdayAt(12))
        val gate = CompletableDeferred<Unit>()
        library.summaryEngine = Engine("An evening with Ember.", gate)
        show("Keep going with Harbor")
        compose.onNodeWithText("Yesterday you watched 4 episodes").assertIsDisplayed()
        compose.onNodeWithText("You watched Ember and Harbor.").assertIsDisplayed()
        compose.onNodeWithContentDescription("2 episodes at 8 PM", substring = true).assertIsDisplayed()

        assertFocused("Keep going with Harbor")
        val place = library.control("Keep going with Harbor").getBoundsInRoot()
        gate.complete(Unit)
        library.waitFor(hasText("An evening with Ember."))
        // The button would move without it
        compose.onNodeWithText("You watched Ember and Harbor.").assertIsDisplayed()
        assertEquals(place, library.control("Keep going with Harbor").getBoundsInRoot())
        assertFocused("Keep going with Harbor")
    }

    @Test
    fun a_summary_that_fails() {
        watchedFour()
        val gate = CompletableDeferred<Unit>()
        library.summaryEngine = Engine(null, gate)
        show("Keep going with Harbor")
        gate.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("You watched Ember and Harbor.").assertIsDisplayed()
        assertFocused("Keep going with Harbor")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_busiest_hour_stands_out_in_every_theme() {
        var colors by mutableStateOf(TvColors)
        compose.setContent {
            TvTheme(colors) {
                Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                    HourGraph(List(24) { mapOf(20 to 2, 21 to 1)[it] ?: 0 }, Modifier.size(400.dp, 200.dp))
                }
            }
        }
        everyLook().forEach { (name, look) ->
            colors = look
            compose.waitForIdle()
            val (busiest, other) = listOf("2", "1").map { colorBelow(compose.onNodeWithText(it, useUnmergedTree = true)) }
            val contrast = contrast(busiest, other)
            assertTrue("$name: $contrast", busiest.luminance() > other.luminance() && contrast >= 2f)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_bars_grow_once() {
        var shown by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // As the pages have it
            val pages = rememberSaveableStateHolder()
            TvTheme {
                if (shown) pages.SaveableStateProvider("overview") {
                    HourGraph(List(24) { if (it == 20) 1 else 0 }, Modifier.size(400.dp, 200.dp))
                }
            }
        }
        val accent = Color(0xFFFF6D80)
        fun top() = colorBelow(compose.onNodeWithText("1", useUnmergedTree = true))
        compose.passTime(80)
        assertNotEquals(accent, top())
        compose.passTime(560)
        assertEquals(accent, top())

        shown = false
        compose.passTime(80)
        compose.onNodeWithText("1", useUnmergedTree = true).assertDoesNotExist()
        shown = true
        compose.passTime(80)
        assertEquals(accent, top())
    }

    @Test
    fun options_and_whether_there_is_an_overview() {
        watchedFour()
        show("Keep going with Harbor")
        compose.press(Key.DirectionRight)
        assertFocused("Options")
        ok()
        assertEquals(OverviewOptionsKey, library.navigation.backStack.last())
        library.waitForFocus("Use daily overview")
        ok()
        compose.pressBack()
        assertFocused("Options")
        compose.pressBack()
        // Nothing leads to it anymore
        library.waitForFocus("Check now")
        library.control("Yesterday").assertDoesNotExist()
    }

    @Test
    fun what_became_incognito_later_is_hidden() {
        watchedFour()
        library.hide("Ember")
        library.savedSummary = "An evening with Ember."
        library.summaryEngine = Engine("An evening with Harbor.", CompletableDeferred(Unit))
        show("Keep going with Harbor")
        compose.onNodeWithText("Yesterday you watched 1 episode").assertIsDisplayed()
        library.waitFor(hasText("An evening with Harbor."))
        compose.onNodeWithContentDescription("1 episode at 10 PM").assertIsDisplayed()
        compose.onNode(hasText("Ember", substring = true)).assertDoesNotExist()
    }

    @Test
    fun a_day_of_nothing_else_was_quiet() {
        library.startedYesterday = 1
        library.watched("Ember", yesterdayAt(20))
        library.hide("Ember")
        show("Go back")
        compose.onNodeWithText("Nothing watched yesterday").assertIsDisplayed()
    }

    @Test
    fun a_title_that_becomes_incognito_while_the_page_is_open() {
        watchedFour()
        show("Keep going with Harbor")
        library.hide("Harbor")
        library.waitForFocus("Keep going with Ember")
        compose.onNodeWithText("Yesterday you watched 3 episodes").assertIsDisplayed()
        compose.onNode(hasText("Harbor", substring = true)).assertDoesNotExist()
    }

    @Test
    fun a_saved_text_does_not_name_a_hidden_update() {
        watchedFour()
        library.updated("Orchard", yesterdayAt(12))
        library.savedSummary = "Orchard has a new episode."
        library.summaryEngine = Engine("Ember, then Harbor.", CompletableDeferred(Unit))
        show("Keep going with Harbor")
        library.waitFor(hasText("Orchard has a new episode."))
        compose.pressBack()

        library.hide("Orchard")
        compose.waitForIdle()
        ok()
        library.waitForFocus("Keep going with Harbor")
        compose.onNodeWithText("Yesterday you watched 4 episodes").assertIsDisplayed()
        library.waitFor(hasText("Ember, then Harbor."))
        compose.onNode(hasText("Orchard", substring = true)).assertDoesNotExist()
    }
}
