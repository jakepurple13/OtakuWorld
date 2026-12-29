package com.programmersbox.animeworldtv.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.width
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import kotlinx.coroutines.CompletableDeferred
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
class FavoritesTabTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun field() = compose.onNode(hasSetTextAction())
    private fun top(text: String) = control(text).getBoundsInRoot().top

    private fun show(vararg titles: DbModel) {
        library.install(library.hoshi, library.kitsune)
        library.favorites.value = titles.toList()
        library.show()
    }

    /** Opens the panel of the chip that is [steps] to the right of Filter, from the tab's chip. */
    private fun openChip(steps: Int) {
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = steps)
        compose.press(Key.DirectionCenter)
    }

    private fun search(text: String) {
        field().performTextReplacement(text)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
    }

    /** Moves down in a panel until [text] has focus. */
    private fun goDownTo(text: String) {
        repeat(20) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        assertFocused(text)
    }

    @Test
    fun favorites_grid() {
        show(*library.shows(42).toTypedArray())
        compose.onNodeWithText("42 titles").assertIsDisplayed()
        assertEquals(TvSizes.ContentStart, control("Show 00").getBoundsInRoot().left)
        assertEquals(top("Show 00"), top("Show 06"))
        assertTrue(top("Show 07") > top("Show 06"))
        assertEquals(control("Show 00").getBoundsInRoot().left, control("Show 07").getBoundsInRoot().left)

        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionRight, times = 2)
        compose.press(Key.DirectionDown, times = 4)
        assertFocused("Show 30")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("Show 30 from Hoshi Stream"), library.opened)
        compose.pressBack()
        assertFocused("Show 30")

        compose.hold(Key.DirectionCenter)
        assertFocused("Details")
        control("Remove from favorites").assertExists()
        control("Add to list").assertExists()
        compose.pressBack()
        assertFocused("Show 30")
    }

    @Test
    fun a_title_from_two_sources() {
        val copies = listOf(library.favorite("Lantern"), library.favorite("Lantern", library.kitsune))
        show(*copies.toTypedArray())
        compose.onNodeWithText("1 title").assertExists()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Lantern")

        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Choose a source").assertExists()
        assertFocused("Hoshi Stream")
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("Lantern from Kitsune TV"), library.opened)
        compose.pressBack()
        assertFocused("Lantern")

        // Its menu is about one of the copies too
        compose.hold(Key.DirectionCenter)
        compose.onNodeWithText("Choose a source").assertExists()
        assertFocused("Hoshi Stream")
        compose.press(Key.DirectionCenter)
        goDownTo("Remove from favorites")
        compose.press(Key.DirectionCenter)
        compose.runUntil { library.favorites.value == copies.drop(1) }
        compose.waitForIdle()
        assertFocused("Lantern")
    }

    @Test
    fun sort_and_filter() {
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val amber = library.favorite("Amber", episodes = 12, added = now - 90 * day)
        val birch = library.favorite("Birch", library.kitsune, episodes = 600, added = now - 80 * day)
        val cedar = library.favorite("Cedar", episodes = 24, added = now - day)
        library.mood(amber, "rainy")
        show(birch, cedar, amber)
        fun order() = listOf("Amber", "Birch", "Cedar")
            .sortedWith(compareBy({ top(it) }, { control(it).getBoundsInRoot().left }))
        assertEquals(listOf("Amber", "Birch", "Cedar"), order())

        openChip(1)
        assertFocused("Title")
        control("Date added").assertExists()
        compose.press(Key.DirectionDown)
        assertFocused("Episodes")
        compose.press(Key.DirectionCenter)
        assertFocused("Sort: Episodes")
        assertEquals(listOf("Birch", "Cedar", "Amber"), order())
        compose.onNodeWithText("500+ episodes").assertExists()
        compose.press(Key.DirectionCenter)
        goDownTo("Date added")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("Cedar", "Birch", "Amber"), order())
        compose.onNodeWithText("This week").assertExists()

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionCenter)
        assertFocused("Recently added")
        control("Recently added").assert(hasText("1 title")).assertIsOff()
        // Focus stays on the row, also when "Clear filters" comes and goes
        compose.press(Key.DirectionCenter)
        control("Recently added").assertIsOn().assertIsFocused()
        compose.press(Key.DirectionCenter)
        control("Recently added").assertIsOff().assertIsFocused()
        control("2+ sources").assert(hasText("0 titles"))
        control("Updates off").assertExists()
        control("Hoshi Stream").assert(hasText("2 titles"))
        goDownTo("Kitsune TV")
        control("Kitsune TV").assert(hasText("1 title"))
        goDownTo("rainy")
        control("rainy").assert(hasText("1 title"))
        control("Clear filters").assertDoesNotExist()

        compose.press(Key.DirectionCenter)
        control("rainy").assertIsOn()
        assertFocused("rainy")
        compose.press(Key.DirectionUp, times = 2)
        compose.press(Key.DirectionCenter)
        control("Hoshi Stream").assertIsOn()
        compose.pressBack()
        assertFocused("Filter: 2")
        compose.onNodeWithText("1 of 3 titles").assertExists()
        control("Amber").assertExists()
        control("Cedar").assertDoesNotExist()

        compose.press(Key.DirectionCenter)
        goDownTo("Clear filters")
        compose.press(Key.DirectionCenter)
        control("Clear filters").assertDoesNotExist()
        control("Hoshi Stream").assertIsOff()
        compose.onNode(isFocused() and hasClickAction()).assertExists()
        compose.pressBack()
        assertFocused("Filter")
        compose.onNodeWithText("3 titles").assertExists()
    }

    @Test
    fun another_order_starts_at_the_top() {
        show(*library.shows(42).mapIndexed { index, show -> show.copy(numChapters = index) }.toTypedArray())
        openChip(1)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Under 100 episodes").assertIsDisplayed()
        control("Show 41").assertIsDisplayed()
    }

    @Test
    fun another_size_of_covers_keeps_the_title_between_the_sections() {
        fun titles(name: String, episodes: Int, count: Int) =
            List(count) { library.favorite("$name ${"%02d".format(it)}", episodes = episodes - it) }
        show(*(titles("Long", 600, 9) + titles("Middle", 300, 16) + titles("Short", 50, 10)).toTypedArray())
        openChip(1)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown, times = 6)
        assertFocused("Short 00")
        compose.press(Key.DirectionRight, times = 5)
        listOf(TvCardSize.Large to "Short 09", TvCardSize.Small to "Short 09").forEach { (size, below) ->
            library.cardSize = size
            compose.waitForIdle()
            assertFocused("Short 05")
            assertEquals(size.cover.width, control("Short 05").getBoundsInRoot().width)
            compose.press(Key.DirectionDown)
            assertFocused(below)
            compose.press(Key.DirectionUp)
            assertFocused("Short 05")
        }
        // While Details is open
        compose.press(Key.DirectionCenter)
        library.cardSize = TvCardSize.Large
        compose.waitForIdle()
        compose.pressBack()
        assertFocused("Short 05")
    }

    @Test
    fun up_and_down_keep_their_column_between_the_sections() {
        fun titles(name: String, episodes: Int, count: Int) =
            List(count) { library.favorite("$name ${"%02d".format(it)}", episodes = episodes - it) }
        show(*(titles("Long", 600, 9) + titles("Middle", 300, 16) + titles("Short", 50, 10)).toTypedArray())
        openChip(1)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 4)
        assertFocused("Long 04")

        val down = listOf("Long 08", "Middle 04", "Middle 11", "Middle 15", "Short 04", "Short 09")
        down.forEach {
            compose.press(Key.DirectionDown)
            assertFocused(it)
        }
        (down.dropLast(1).reversed() + "Long 04").forEach {
            compose.press(Key.DirectionUp)
            assertFocused(it)
        }
    }

    @Test
    fun search_favorites() {
        show(library.favorite("Blue Lock"), library.favorite("Lantern Tide"), library.favorite("Lost Lock"))
        openChip(2)
        field().performTextInput("lock")
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertFocused("lock")
        library.waitFor(hasText("2 of 3 titles"))
        control("Lantern Tide").assertDoesNotExist()

        compose.press(Key.DirectionCenter)
        assertFocused("Change")
        compose.press(Key.DirectionCenter)
        field().assert(hasText("lock"))
        search("lantern")
        assertFocused("lantern")
        library.waitFor(hasText("1 of 3 titles"))
        control("Lantern Tide").assertExists()

        compose.press(Key.DirectionCenter)
        goDownTo("Clear")
        compose.press(Key.DirectionCenter)
        assertFocused("Search favorites")
        library.waitFor(hasText("3 titles"))
    }

    @Test
    fun nothing_matches() {
        val off = library.favorite("Amber").copy(shouldCheckForUpdate = false)
        show(off, library.favorite("Birch"))
        openChip(0)
        goDownTo("2+ sources")
        compose.press(Key.DirectionCenter)
        assertFocused("2+ sources")
        compose.pressBack()
        assertFocused("Clear filters")
        compose.press(Key.DirectionCenter)
        control("Clear filters").assertDoesNotExist()
        assertFocused("Amber")

        // A search with no match is cleared by the same button
        compose.press(Key.DirectionUp, times = 2)
        openChip(2)
        search("zebra")
        library.waitForFocus("Clear filters")
        compose.press(Key.DirectionCenter)
        library.waitForFocus("Amber")
        control("Search favorites").assertExists()
    }

    @Test
    fun clearing_a_filter_and_a_search_keeps_focus_in_view() {
        show(*library.shows(42).toTypedArray())
        openChip(2)
        search("Show 40")
        library.waitFor(hasText("1 of 42 titles"))
        compose.press(Key.DirectionLeft, times = 2)
        compose.press(Key.DirectionCenter)
        goDownTo("2+ sources")
        compose.press(Key.DirectionCenter)
        compose.pressBack()
        assertFocused("Clear filters")

        compose.press(Key.DirectionCenter)
        library.waitFor(hasText("42 titles"))
        compose.waitForIdle()
        compose.onNode(isFocused() and hasText("Show", substring = true)).assertIsDisplayed()
    }

    @Test
    fun no_favorites_yet() {
        library.favorites.value = null
        library.show()
        compose.onNodeWithText("No favorites yet").assertDoesNotExist()
        library.favorites.value = emptyList()
        library.waitForFocus("Browse titles")
        compose.onNodeWithText("No favorites yet").assertIsDisplayed()
        control("Filter").assertDoesNotExist()

        compose.press(Key.DirectionUp)
        assertFocused("Favorites")
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertEquals(TvDestination.Browse.key, library.navigation.backStack.last())
    }

    private fun removeFocused() {
        compose.hold(Key.DirectionCenter)
        goDownTo("Remove from favorites")
        val before = library.favorites.value
        compose.press(Key.DirectionCenter)
        compose.runUntil { library.favorites.value != before }
        compose.waitForIdle()
    }

    @Test
    fun removing_the_last_favorite_keeps_focus() {
        show(*library.shows(3).toTypedArray())
        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionRight)
        assertFocused("Show 01")

        // What took its place
        removeFocused()
        library.waitForFocus("Show 02")
        removeFocused()
        library.waitForFocus("Show 00")
        removeFocused()
        library.waitForFocus("Browse titles")
    }

    @Test
    fun removing_a_favorite_in_its_details_keeps_focus() {
        show(*library.shows(3).toTypedArray())
        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("Show 01 from Hoshi Stream"), library.opened)
        library.favorites.value = library.shows(3).filterNot { it.title == "Show 01" }
        compose.waitForIdle()

        compose.pressBack()
        control("Show 01").assertDoesNotExist()
        assertFocused("Favorites")
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Show 00")
    }

    @Test
    fun it_opens_offline() {
        // No source has loaded
        library.favorites.value = library.shows(3)
        library.show()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Show 00")
        compose.press(Key.DirectionCenter)
        assertFocused("Cancel")
        compose.onNodeWithText("Favorites").assertExists()

        library.pressCancel()
        assertFocused("Show 00")
        assertEquals(emptyList<String>(), library.opened)

        compose.press(Key.DirectionCenter)
        library.install(library.hoshi)
        compose.waitForIdle()
        assertEquals(listOf("Show 00 from Hoshi Stream"), library.opened)
    }

    @Test
    fun a_favorite_in_a_locked_list_still_shows() {
        library.lists.put("Private", "https://hoshi.example/Show 00", locked = true)
        show(*library.shows(1).toTypedArray())
        control("Show 00").assertExists()
    }

    private val description = "the one about a rainy town"

    /** Searches for [description], and opens the panel of that search. */
    private fun describe() {
        openChip(2)
        search(description)
        library.waitForFocus("Clear filters")
        compose.press(Key.DirectionUp)
        control(description).requestFocus()
        compose.press(Key.DirectionCenter)
        assertFocused("Change")
    }

    @Test
    fun a_model_finds_what_is_described() {
        val ai = TestAi(AiFeature.SearchKeywords to "harbor\nstorm")
        ai.gate = CompletableDeferred()
        library.aiText = ai
        show(library.favorite("Ember"), library.favorite("Harbor"))
        describe()
        goDownTo("Find by description")
        compose.press(Key.DirectionCenter)
        compose.runUntil { ai.prompts.isNotEmpty() }
        assertEquals(listOf(description), ai.prompts)
        assertFocused("Thinking…")
        ai.gate!!.complete(Unit)
        library.waitForFocus(description)
        library.waitFor(hasText("Harbor"))
        control("Ember").assertDoesNotExist()
        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("✦ Finds: harbor, storm", substring = true).assertExists()
    }

    @Test
    fun closing_the_panel_stops_the_model() {
        val ai = TestAi()
        ai.gate = CompletableDeferred()
        library.aiText = ai
        show(library.favorite("Ember"))
        describe()
        goDownTo("Find by description")
        compose.press(Key.DirectionCenter)
        compose.runUntil { ai.prompts.isNotEmpty() }
        compose.pressBack()
        compose.runUntil { ai.stopped.get() == 1 }
    }

    @Test
    fun a_description_without_a_model() {
        show(library.favorite("Ember"))
        describe()
        control("Clear").assertExists()
        control("Find by description").assertDoesNotExist()
    }
}
