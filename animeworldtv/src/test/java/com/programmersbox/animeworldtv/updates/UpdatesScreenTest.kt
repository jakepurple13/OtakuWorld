package com.programmersbox.animeworldtv.updates

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.LibraryFixture
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.library.UNDO_MILLIS
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

private const val UNDO = "Removed. Press OK to undo"

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class UpdatesScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun ok() = compose.press(Key.DirectionCenter)

    // Not the button, which has the same text as the heading of a day
    private fun top(text: String) =
        compose.onNode(hasText(text) and !(hasText("Yesterday") and hasClickAction())).getBoundsInRoot().top

    private fun assertInOrder(vararg texts: String) = assertEquals(texts.toList(), texts.sortedBy { top(it) })
    private fun undoRow(title: String) = compose.onNode(hasText(UNDO) and hasText(title))

    private fun daysAgo(days: Long, hour: Int = 12) =
        LocalDate.now().minusDays(days).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun titles() = library.updates.value.map { it.notiTitle }.sorted()

    /** The rows are deleted on another thread. */
    private fun waitForTitles(vararg titles: String) {
        compose.waitUntil(5_000) { titles() == titles.toList() }
        compose.waitForIdle()
    }

    private fun show() {
        library.install(library.hoshi, library.kitsune)
        library.show(TvDestination.Updates)
    }

    /** Three updates of today, the newest first. */
    private fun showThree() {
        library.updated("Ember", daysAgo(0, hour = 3))
        library.updated("Harbor", daysAgo(0, hour = 2))
        library.updated("Lantern", daysAgo(0, hour = 1))
        show()
    }

    private fun goDownTo(text: String) {
        repeat(60) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        assertFocused(text)
    }

    /** Removes the row that has focus. */
    private fun remove() {
        compose.hold(Key.DirectionCenter)
        goDownTo("Remove this update")
        ok()
    }

    @Test
    fun check_now_has_focus() {
        showThree()
        assertFocused("Check now")

        ok()
        ok()
        compose.runUntil { library.work.checks.isNotEmpty() }
        assertNotSame(compose.activity.mainLooper.thread, library.work.checks.single())
        library.work.manualCheck.value = TestWork.info("RUNNING", 12, 42)
        compose.waitForIdle()
        assertFocused("Checking 12 of 42")
        ok()

        library.work.manualCheck.value = TestWork.info("SUCCEEDED")
        compose.waitForIdle()
        assertFocused("Check now")
        assertEquals(1, library.work.checks.size)
        ok()
        compose.runUntil { library.work.checks.size == 2 }
    }

    @Test
    fun a_check_from_elsewhere() {
        // It waits for its next time most of the day
        library.work.allWorkCheck.value = TestWork.info("ENQUEUED")
        showThree()
        assertFocused("Check now")
        library.work.allWorkCheck.value = TestWork.info("RUNNING", 1, 2)
        compose.waitForIdle()
        assertFocused("Checking 1 of 2")
        ok()
        library.work.allWorkCheck.value = TestWork.info("ENQUEUED")
        compose.waitForIdle()
        assertFocused("Check now")
        assertEquals(0, library.work.checks.size)

        library.work.manualCheck.value = TestWork.info("ENQUEUED")
        compose.waitForIdle()
        assertFocused("Waiting to start")
        library.work.manualCheck.value = TestWork.info("RUNNING")
        compose.waitForIdle()
        assertFocused("Checking")
    }

    @Test
    fun the_timeline() {
        library.updated("Ember", daysAgo(0))
        library.updated("Harbor", daysAgo(1))
        library.updated("Lantern", daysAgo(3), source = library.kitsune)
        library.updated("Orchard", daysAgo(40))
        show()

        control("Ember").assert(hasText("1 new episode: Part 4"))
        val density = compose.density.density
        val isCover = SemanticsMatcher("is a cover") {
            it.layoutInfo.width == (30 * density).toInt() && it.layoutInfo.height == (42 * density).toInt()
        }
        assertEquals(TvSizes.ContentStart, control("Ember").getBoundsInRoot().left)
        assertTrue(compose.onAllNodes(isCover, useUnmergedTree = true).fetchSemanticsNodes().size >= 3)
        assertInOrder("Today", "Ember", "Yesterday", "Harbor", "This week", "Lantern")
        goDownTo("Orchard")
        assertInOrder("This week", "Lantern", "Older", "Orchard")

        compose.press(Key.DirectionUp)
        ok()
        assertEquals(listOf("Lantern from Kitsune TV"), library.opened)
        compose.pressBack()
        assertFocused("Lantern")
    }

    @Test
    fun a_title_that_is_open_further_down_opens_once() {
        // As if Home opened it
        val harbor = KmpItemModel("Harbor", "", "https://hoshi.example/Harbor", "", library.hoshi)
        library.navigation.details(harbor, OpenedFrom.NOTIFICATION)
        val details = library.navigation.backStack.last()
        showThree()
        goDownTo("Harbor")
        ok()
        assertEquals(listOf(TvHome, TvDestination.Updates.key, details), library.navigation.backStack.toList())
        compose.pressBack()
        assertFocused("Harbor")
    }

    @Test
    fun removing_offers_undo() {
        showThree()
        goDownTo("Harbor")
        val place = top("Harbor")
        remove()
        undoRow("Harbor").assert(isFocused())
        assertEquals(place, top(UNDO))
        ok()
        compose.onNodeWithText(UNDO).assertDoesNotExist()
        assertFocused("Harbor")
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        compose.waitForIdle()
        assertEquals(3, titles().size)

        remove()
        library.updatesAreLate = true
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        waitForTitles("Ember", "Lantern")
        control("Harbor").assertDoesNotExist()
        compose.onNodeWithText(UNDO).assertDoesNotExist()
        assertFocused("Lantern")
    }

    @Test
    fun two_removals_have_their_own_time() {
        showThree()
        goDownTo("Ember")
        remove()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS / 2)
        compose.press(Key.DirectionDown)
        remove()
        undoRow("Ember").assertIsNotFocused()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS / 2)
        waitForTitles("Harbor", "Lantern")
        undoRow("Ember").assertDoesNotExist()
        undoRow("Harbor").assert(isFocused())
        ok()
        assertFocused("Harbor")
    }

    @Test
    fun leaving_finishes_the_removal() {
        showThree()
        goDownTo("Ember")
        remove()
        compose.press(Key.DirectionDown)
        ok()
        assertEquals(listOf("Harbor from Hoshi Stream"), library.opened)
        waitForTitles("Harbor", "Lantern")
        compose.pressBack()
        assertFocused("Harbor")

        remove()
        compose.pressBack()
        assertEquals(TvHome, library.navigation.backStack.last())
        waitForTitles("Lantern")
    }

    @Test
    fun a_check_saves_a_removed_title_again() {
        showThree()
        goDownTo("Harbor")
        remove()
        library.updated("Harbor", daysAgo(0, hour = 4))
        compose.waitForIdle()
        undoRow("Harbor").assert(isFocused())
        library.updatesAreLate = true
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        waitForTitles("Ember", "Lantern")
        control("Harbor").assertDoesNotExist()
    }

    @Test
    fun a_check_finds_something_newer_for_a_removed_title() {
        showThree()
        goDownTo("Harbor")
        remove()
        library.updated("Harbor", daysAgo(0, hour = 4), episode = "Part 5")
        compose.waitForIdle()
        compose.onNodeWithText(UNDO).assertDoesNotExist()
        control("Harbor").assert(hasText("Part 5", substring = true)).assert(isFocused())
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        compose.waitForIdle()
        control("Harbor").assertIsDisplayed()
        compose.pressBack()
        assertEquals(listOf("Ember", "Harbor", "Lantern"), titles())
    }

    @Test
    fun removing_an_update_that_was_replaced_while_its_menu_was_open() {
        showThree()
        goDownTo("Harbor")
        compose.hold(Key.DirectionCenter)
        library.updated("Harbor", daysAgo(0, hour = 4), episode = "Part 5")
        compose.waitForIdle()
        goDownTo("Remove this update")
        ok()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        compose.waitForIdle()
        control("Harbor").assert(hasText("Part 5", substring = true)).assert(isFocused())
        assertEquals(3, titles().size)
    }

    @Test
    fun removing_the_only_row_keeps_focus() {
        library.favorites.value = library.shows(1)
        library.updated("Ember", daysAgo(0))
        show()
        goDownTo("Ember")
        remove()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        waitForTitles()
        assertFocused("Check now")
    }

    @Test
    fun remove_all_asks_once_more() {
        library.favorites.value = library.shows(1)
        showThree()
        goDownTo("Ember")
        remove()
        compose.press(Key.DirectionUp)
        assertFocused("Remove all")
        ok()
        assertFocused("Cancel")
        ok()
        assertFocused("Remove all")
        assertEquals(3, titles().size)

        ok()
        compose.press(Key.DirectionDown)
        assertFocused("Remove")
        ok()
        waitForTitles()
        control("Remove all").assertDoesNotExist()
        assertFocused("Check now")

        // Nothing is left that could delete what a check finds now
        library.updated("Ember", daysAgo(0), episode = "Part 5")
        compose.waitForIdle()
        control("Ember").assertIsDisplayed()
        compose.pressBack()
        assertEquals(listOf("Ember"), titles())
    }

    @Test
    fun the_errors_button() {
        library.lastReport.value = report()
        showThree()
        compose.onNodeWithText("error", substring = true).assertDoesNotExist()

        library.lastReport.value = report(failure("Harbor"))
        compose.waitForIdle()
        control("1 error").assertExists()
        library.lastReport.value = report(failure("Harbor"), failure("Ember"))
        compose.waitForIdle()
        assertFocused("Check now")
        compose.press(Key.DirectionRight)
        assertFocused("2 errors")
        ok()
        assertEquals(Screen.UpdateCheckErrors, library.navigation.backStack.last())
        compose.pressBack()
        assertFocused("2 errors")

        // Another check finds nothing wrong
        library.lastReport.value = report()
        compose.waitForIdle()
        control("2 errors").assertDoesNotExist()
        assertFocused("Check now")
    }

    @Test
    fun a_check_that_stopped_early_has_the_button_too() {
        library.lastReport.value = report().copy(stoppedEarly = "No space left")
        showThree()
        control("Check stopped early").assertExists()
    }

    @Test
    fun the_errors_page_opens_once() {
        library.lastReport.value = report(failure("Harbor"))
        // As from a notification, on the way to Updates
        library.navigation.navigate(Screen.UpdateCheckErrors)
        showThree()
        compose.press(Key.DirectionRight)
        ok()
        assertEquals(listOf(TvHome, TvDestination.Updates.key, Screen.UpdateCheckErrors), library.navigation.backStack.toList())
        compose.pressBack()
        assertFocused("1 error")
    }

    @Test
    fun nothing_new() {
        library.favorites.value = null
        show()
        assertFocused("Check now")
        compose.onNodeWithText("Nothing new").assertDoesNotExist()

        library.favorites.value = emptyList()
        compose.waitForIdle()
        compose.onNodeWithText("Add favorites to see their new episodes here").assertIsDisplayed()
        assertFocused("Check now")

        library.favorites.value = library.shows(1)
        compose.waitForIdle()
        compose.onNodeWithText("Add favorites to see their new episodes here").assertDoesNotExist()
        compose.onNodeWithText("New episodes of your favorites appear here").assertIsDisplayed()
        control("Remove all").assertDoesNotExist()

        library.favorites.value = emptyList()
        compose.waitForIdle()
        compose.press(Key.DirectionDown)
        assertFocused("Browse titles")
        ok()
        assertEquals(TvDestination.Browse.key, library.navigation.backStack.last())
    }

    @Test
    fun it_opens_offline() {
        // The sources haven't loaded, and never do
        library.updated("Ember", daysAgo(0))
        library.show(TvDestination.Updates)
        control("Ember").assertIsDisplayed()
        assertFocused("Check now")
    }

    @Test
    fun new_rows_show_above_the_old_ones() {
        repeat(20) { library.updated("Show ${"%02d".format(it)}", daysAgo(1, hour = 12) - it * 60_000L) }
        show()
        library.updated("Ember", daysAgo(0))
        compose.waitForIdle()
        compose.onNodeWithText("Today").assertIsDisplayed()
        control("Ember").assertIsDisplayed()

        goDownTo("Show 15")
        library.updated("Harbor", daysAgo(0))
        compose.waitForIdle()
        control("Show 15").assert(isFocused()).assertIsDisplayed()

        ok()
        library.updates.update { rows -> rows.filterNot { it.notiTitle == "Show 03" } }
        compose.waitForIdle()
        compose.pressBack()
        control("Show 15").assert(isFocused()).assertIsDisplayed()
    }

    @Test
    fun a_focused_row_that_moves_to_the_top_stays_in_view() {
        repeat(20) { library.updated("Show ${"%02d".format(it)}", daysAgo(1, hour = 12) - it * 60_000L) }
        show()
        goDownTo("Show 15")
        library.updated("Show 15", daysAgo(0), episode = "Part 5")
        compose.waitForIdle()
        control("Show 15").assert(isFocused()).assertIsDisplayed()
        compose.onNodeWithText("Today").assertIsDisplayed()
    }

    @Test
    fun a_summary_of_the_last_check() {
        val ai = TestAi(AiFeature.UpdateSummary to "Ember has the most.")
        ai.gate = CompletableDeferred()
        library.aiText = ai
        library.lastReport.value = report()
        library.hide("Harbor")
        showThree()
        compose.runUntil { ai.prompts.isNotEmpty() }
        assertTrue("Ember" in ai.prompts.single())
        assertFalse("Harbor" in ai.prompts.single())
        // Nothing changes until all of it is there
        compose.press(Key.DirectionDown)
        assertFocused("Ember")
        val place = top("Ember")
        ai.gate!!.complete(Unit)
        compose.runUntil { ai.answered.get() == 1 }
        compose.waitForIdle()
        assertFocused("Ember")
        assertEquals(place, top("Ember"))
        compose.press(Key.DirectionUp)
        library.waitFor(hasText("Ember has the most."))
        assertTrue(top("Ember has the most.") < top("Ember"))
    }

    @Test
    fun a_summary_that_was_there_before() {
        library.aiText = TestAi(AiFeature.UpdateSummary to "Ember has the most.")
        library.lastReport.value = report()
        showThree()
        library.waitFor(hasText("Ember has the most."))
        assertFocused("Check now")
        compose.press(Key.DirectionDown)
        assertFocused("Ember")
        compose.press(Key.DirectionUp)
        compose.onNodeWithText("Ember has the most.").assertIsDisplayed()
    }

    @Test
    fun leaving_the_page_stops_the_summary() {
        val ai = TestAi()
        ai.gate = CompletableDeferred()
        library.aiText = ai
        library.lastReport.value = report()
        showThree()
        compose.runUntil { ai.prompts.isNotEmpty() }
        compose.runOnIdle { library.navigation.homeScreenNavigate(TvDestination.Library.key) }
        compose.runUntil { ai.stopped.get() == 1 }
    }
}
