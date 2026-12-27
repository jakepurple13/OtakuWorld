package com.programmersbox.animeworldtv.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.favoritesdatabase.IncognitoSource
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private const val UNDO = "Removed. Press OK to undo"

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class HistoryTabTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    // Once, because midnight may pass during a test
    private val today = LocalDate.now()

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun top(text: String) = compose.onNodeWithText(text).getBoundsInRoot().top

    private fun assertInOrder(vararg texts: String) = assertEquals(texts.toList(), texts.sortedBy { top(it) })

    private fun undoRow(title: String) = compose.onNode(hasText(UNDO) and hasText(title))

    private fun daysAgo(days: Long, hour: Int = 12, minute: Int = 0) =
        today.minusDays(days).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun titles() = library.history.value.map { it.title }

    /** The rows are deleted on another thread. */
    private fun waitForTitles(vararg titles: String) = compose.waitUntil(5_000) { titles() == titles.toList() }

    private fun show() {
        library.install(library.hoshi, library.kitsune)
        library.show()
        library.openHistory()
    }

    /** Three shows of today, the newest first. */
    private fun showThree() {
        library.watched("Ember", daysAgo(0, hour = 3))
        library.watched("Harbor", daysAgo(0, hour = 2))
        library.watched("Lantern", daysAgo(0, hour = 1))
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
        goDownTo("Remove from history")
        ok()
    }

    @Test
    fun rows_are_grouped_by_day() {
        val lastMonth = today.minusDays(40)
        library.watched("Ember", daysAgo(0, hour = 21, minute = 14))
        library.watched("Harbor", daysAgo(1, hour = 20, minute = 2))
        library.watched("Lantern", daysAgo(3), library.kitsune)
        library.watched("Orchard", daysAgo(40))
        show()

        control("Ember").assert(hasText("Hoshi Stream")).assert(hasText("9:14", substring = true))
        control("Harbor").assert(hasText("8:02", substring = true))
        control("Lantern").assert(hasText("Kitsune TV"))
        val density = compose.density.density
        val isCover = SemanticsMatcher("is a cover") {
            it.layoutInfo.width == (30 * density).toInt() && it.layoutInfo.height == (42 * density).toInt()
        }
        val covers = compose.onAllNodes(isCover, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(3, covers.distinct().size)
        assertEquals(TvSizes.ContentStart, control("Ember").getBoundsInRoot().left)
        assertInOrder("Today", "Ember", "Yesterday", "Harbor", "This week", "Lantern")

        goDownTo("Orchard")
        val month = lastMonth.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + lastMonth.year
        control("Orchard").assert(hasText("${lastMonth.dayOfMonth}", substring = true))
        assertInOrder("This week", "Lantern", month, "Orchard")
    }

    @Test
    fun a_started_show_resumes() {
        library.watched("Ember", daysAgo(0))
        library.started("Ember")
        show()
        control("Ember").assert(hasText("Part 3, 14 min left"))

        goDownTo("Ember")
        ok()
        library.waitForPlayed()
        assertEquals(listOf("https://hoshi.example/Ember/3"), library.played)
        assertEquals(emptyList<String>(), library.opened)
    }

    @Test
    fun other_rows_open_details() {
        library.watched("Ember", daysAgo(0, hour = 2))
        library.watched("Harbor", daysAgo(0, hour = 1), library.kitsune)
        library.started("Ember")
        show()
        goDownTo("Harbor")
        ok()
        assertEquals(listOf("Harbor from Kitsune TV"), library.opened)
        compose.pressBack()
        assertFocused("Harbor")

        compose.hold(Key.DirectionCenter)
        control("Resume episode").assertDoesNotExist()
        listOf("Details", "Add to favorites", "Add to list", "Remove from history").forEach { control(it).assertExists() }
    }

    @Test
    fun removing_offers_undo() {
        library.started("Harbor")
        library.started("Lantern")
        showThree()
        goDownTo("Harbor")
        val place = top("Harbor")

        remove()
        undoRow("Harbor").assert(isFocused())
        assertEquals(place, top(UNDO))
        ok()
        compose.onNodeWithText(UNDO).assertDoesNotExist()
        assertFocused("Harbor")
        assertEquals(place, top("Harbor"))
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        compose.waitForIdle()
        control("Harbor").assertExists()

        remove()
        assertEquals(3, titles().size)
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        compose.waitForIdle()
        compose.onNodeWithText(UNDO).assertDoesNotExist()
        control("Harbor").assertDoesNotExist()
        assertFocused("Lantern")
        waitForTitles("Ember", "Lantern")
        compose.runUntil { library.continuing.value.map { it.title } == listOf("Lantern") }
        compose.waitForIdle()
        assertFocused("Lantern")
    }

    @Test
    fun two_removals_have_their_own_time() {
        showThree()
        goDownTo("Ember")
        remove()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS / 2)
        compose.press(Key.DirectionDown)
        assertFocused("Harbor")
        remove()
        undoRow("Ember").assertIsNotFocused()
        undoRow("Harbor").assert(isFocused())

        compose.mainClock.advanceTimeBy(UNDO_MILLIS / 2)
        waitForTitles("Harbor", "Lantern")
        undoRow("Ember").assertDoesNotExist()
        undoRow("Harbor").assert(isFocused())

        ok()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        compose.waitForIdle()
        assertFocused("Harbor")
        assertEquals(listOf("Harbor", "Lantern"), titles())
    }

    @Test
    fun a_removed_row_does_not_come_back_while_the_database_is_late() {
        showThree()
        goDownTo("Harbor")
        remove()
        library.historyIsLate = true
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        waitForTitles("Ember", "Lantern")
        compose.waitForIdle()
        control("Harbor").assertDoesNotExist()
        assertFocused("Lantern")
    }

    @Test
    fun removing_the_only_row_keeps_focus() {
        library.watched("Ember", daysAgo(0))
        show()
        goDownTo("Ember")
        compose.onNodeWithText("1 title").assertExists()
        remove()
        undoRow("Ember").assert(isFocused())
        compose.onNodeWithText("0 titles").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(UNDO_MILLIS)
        waitForTitles()
        compose.waitForIdle()
        assertFocused("Browse titles")
    }

    @Test
    fun leaving_finishes_the_removal() {
        library.started("Ember")
        showThree()
        goDownTo("Ember")
        remove()
        compose.pressBack()
        assertEquals(TvHome, library.navigation.backStack.last())
        waitForTitles("Harbor", "Lantern")
        compose.runUntil { library.continuing.value.isEmpty() }
        // Together with the page, so nothing of it was left to delete the row
        assertEquals(1, library.historyModelsCleared)
    }

    @Test
    fun another_tab_or_page_finishes_the_removal() {
        showThree()
        goDownTo("Ember")
        remove()
        compose.press(Key.DirectionDown)
        assertFocused("Harbor")
        ok()
        assertEquals(listOf("Harbor from Hoshi Stream"), library.opened)
        waitForTitles("Harbor", "Lantern")
        compose.pressBack()
        assertFocused("Harbor")

        remove()
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("History")
        compose.press(Key.DirectionLeft)
        ok()
        waitForTitles("Lantern")
    }

    @Test
    fun clear_all() {
        library.started("Ember")
        showThree()
        goDownTo("Harbor")
        remove()
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("Clear history")
        ok()
        assertFocused("Cancel")
        ok()
        assertFocused("Clear history")
        assertEquals(3, titles().size)

        ok()
        compose.press(Key.DirectionDown)
        assertFocused("Clear")
        ok()
        waitForTitles()
        assertTrue(library.continuing.value.isEmpty())
        compose.waitForIdle()
        compose.onNodeWithText(UNDO).assertDoesNotExist()
        assertFocused("Browse titles")
    }

    @Test
    fun an_empty_history() {
        show()
        compose.onNodeWithText("Nothing watched yet").assertIsDisplayed()
        control("Clear history").assertDoesNotExist()
        assertFocused("History")
        compose.press(Key.DirectionDown)
        assertFocused("Browse titles")
        ok()
        assertEquals(TvDestination.Browse.key, library.navigation.backStack.last())
    }

    @Test
    fun one_source() {
        library.watched("Ember", daysAgo(0, hour = 2))
        library.watched("Harbor", daysAgo(0, hour = 1), library.kitsune)
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionLeft)
        assertFocused("Source: All")
        ok()
        goDownTo("Kitsune TV")
        ok()
        assertFocused("Source: Kitsune TV")
        control("Ember").assertDoesNotExist()

        // The last one from it, so the others come back around it
        goDownTo("Harbor")
        remove()
        undoRow("Harbor").assert(isFocused()).assertIsDisplayed()
        control("Ember").assertIsDisplayed()
    }

    @Test
    fun back_returns_to_a_row_that_is_far_down() {
        repeat(40) { library.watched("Show ${"%02d".format(it)}", daysAgo(1, hour = 12) - it * 60_000L) }
        show()
        goDownTo("Show 33")
        ok()
        compose.pressBack()
        control("Show 33").assert(isFocused()).assertIsDisplayed()
    }

    @Test
    fun back_returns_to_a_row_that_moved_to_the_front() {
        repeat(40) { library.watched("Show ${"%02d".format(it)}", daysAgo(1, hour = 12) - it * 60_000L) }
        show()
        goDownTo("Show 33")
        ok()
        // It was watched from its details
        library.history.update { rows -> rows.map { if (it.title == "Show 33") it.copy(timestamp = daysAgo(0)) else it } }
        compose.waitForIdle()
        compose.pressBack()
        control("Show 33").assert(isFocused()).assertIsDisplayed()
        compose.onNodeWithText("Today").assertIsDisplayed()
    }

    @Test
    fun hidden_when_marked_later() {
        showThree()
        compose.onNodeWithText("3 titles").assertExists()
        goDownTo("Ember")

        library.hide("Ember")
        compose.waitForIdle()
        control("Ember").assertDoesNotExist()
        compose.onNodeWithText("2 titles").assertExists()
        // Focus goes on
        assertFocused("Harbor")

        library.hide(null)
        compose.waitForIdle()
        compose.onNodeWithText("Nothing watched yet").assertIsDisplayed()

        library.incognito.value = emptyList()
        compose.waitForIdle()
        listOf("Ember", "Harbor", "Lantern").forEach { control(it).assertExists() }
        assertEquals(3, library.history.value.size)
    }

    @Test
    fun a_hidden_source_is_not_in_the_filter() {
        library.watched("Ember", daysAgo(0, hour = 3))
        library.watched("Lantern", daysAgo(0, hour = 1), library.kitsune)
        show()
        control("Source: All").assertExists()

        library.hide(null, library.kitsune)
        compose.waitForIdle()
        control("Source: All").assertDoesNotExist()
        control("Lantern").assertDoesNotExist()
        control("Ember").assertExists()
    }

    @Test
    fun nothing_is_shown_until_it_is_known_what_is_incognito() {
        library.incognito.value = null
        library.watched("Ember", daysAgo(0, hour = 3))
        library.watched("Harbor", daysAgo(0, hour = 2))
        show()
        control("Harbor").assertDoesNotExist()
        compose.onNodeWithText("Nothing watched yet").assertDoesNotExist()

        library.hide("Ember")
        compose.waitForIdle()
        control("Ember").assertDoesNotExist()
        control("Harbor").assertExists()
    }

    @Test
    fun a_row_that_can_come_back_is_hidden_too() {
        showThree()
        goDownTo("Ember")
        remove()
        undoRow("Ember").assertExists()

        library.hide("Ember")
        compose.waitForIdle()
        undoRow("Ember").assertDoesNotExist()
    }

    @Test
    fun another_language_of_a_marked_package_that_is_not_installed() {
        library.watched("Ember", daysAgo(0, hour = 3))
        library.watched("Lantern", daysAgo(0, hour = 1), library.kitsune)
        library.incognito.value = listOf(IncognitoSource("com.kitsune", "kitsune-de", isIncognito = true))
        library.install(library.hoshi)
        library.show()
        library.openHistory()
        control("Ember").assertExists()
        control("Lantern").assertDoesNotExist()

        library.incognito.value = emptyList()
        compose.waitForIdle()
        control("Lantern").assertExists()
    }
}
