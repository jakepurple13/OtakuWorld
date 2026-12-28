package com.programmersbox.animeworldtv.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.readQrCode
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvSizes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TAB = "Bookmarks and notes"

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SavedTabTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun ok() = compose.press(Key.DirectionCenter)

    private fun show() {
        library.install(library.hoshi, library.kitsune)
        library.show()
        library.openSaved()
    }

    /** From the tab's chip, which is above the first note. */
    private fun goToTheNotes() {
        compose.press(Key.DirectionDown)
        if (compose.onAllNodes(isFocused() and hasText("Part", substring = true)).fetchSemanticsNodes().isNotEmpty()) {
            compose.press(Key.DirectionRight)
        }
    }

    private fun goDownTo(text: String) {
        repeat(60) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            compose.press(Key.DirectionDown)
        }
        assertFocused(text)
    }

    private fun write(text: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.press(Key.DirectionDown)
        ok()
    }

    /** They are written on another thread. */
    private fun waitForNotes(vararg texts: String) {
        compose.runUntil { library.notes.value.map { it.content } == texts.toList() }
        compose.waitForIdle()
    }

    @Test
    fun saved_tab() {
        library.bookmarked("Ember", episode = 1, at = 1)
        library.bookmarked("Harbor", episode = 2, at = 2, source = library.kitsune)
        library.favorites.value = listOf(library.favorite("Lantern"))
        library.noted("Lantern", "Watch it\nin the winter")
        show()
        val harbor = control("Harbor").assert(hasText("Part 2")).getBoundsInRoot()
        val ember = control("Ember").getBoundsInRoot()
        val lantern = control("Lantern").assert(hasText("Watch it in the winter")).getBoundsInRoot()
        assertTrue(harbor.top < ember.top)
        assertEquals(harbor.top, lantern.top)
        assertEquals(TvSizes.ContentStart, harbor.left)
        assertTrue("$harbor $lantern", harbor.right < lantern.left)
        assertEquals(960.dp - TvSizes.SafeX, lantern.right)

        goToTheNotes()
        assertFocused("Lantern")
        ok()
        compose.onNodeWithText("Watch it\nin the winter").assertIsDisplayed()
        listOf("Edit", "Details", "Open on phone", "Delete").forEach { control(it).assertExists() }
        assertFocused("Edit")
        compose.press(Key.DirectionDown)
        ok()
        assertEquals(listOf("Lantern from Hoshi Stream"), library.opened)
        assertFocused("Loading episodes")
        compose.pressBack()
        assertFocused("Lantern")

        compose.press(Key.DirectionLeft)
        assertFocused("Harbor")
        ok()
        assertEquals("Harbor from Kitsune TV", library.opened.last())
        library.waitForFocus("Part 2")
        compose.pressBack()
        assertFocused("Harbor")
        control(TAB).assertIsSelected()
    }

    @Test
    fun up_and_down_stay_in_their_column() {
        library.bookmarked("Ember", episode = 1)
        repeat(12) { library.noted("Note $it", "Text", at = 100L - it) }
        show()
        goToTheNotes()
        goDownTo("Note 11")
        compose.press(Key.DirectionDown)
        assertFocused("Note 11")
        compose.press(Key.DirectionLeft)
        assertFocused("Ember")
        compose.press(Key.DirectionDown)
        assertFocused("Ember")
        compose.press(Key.DirectionUp)
        assertFocused(TAB)
        compose.press(Key.DirectionLeft)
        assertFocused("History")
    }

    @Test
    fun a_note_is_changed() {
        library.noted("Ember", "First", at = 2)
        library.noted("Harbor", "Second", at = 1)
        show()
        goToTheNotes()
        goDownTo("Harbor")
        ok()
        ok()
        compose.onNode(hasSetTextAction()).assert(hasText("Second"))
        write("Changed")
        waitForNotes("First", "Changed")
        // The newest is first
        control("Harbor").assertIsFocused().assertIsDisplayed().assert(hasText("Changed"))

        ok()
        ok()
        write(" ")
        waitForNotes("First")
        assertFocused("Ember")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_note_opens_on_the_phone() {
        library.noted("Ember", "First", at = 2)
        library.noted("Harbor", "Second 灯籠\nline", at = 1)
        show()
        goToTheNotes()
        goDownTo("Harbor")
        listOf({ ok() }, { compose.pressBack() }).forEach { close ->
            ok()
            goDownTo("Open on phone")
            ok()
            assertFocused("Done")
            compose.onNodeWithText("Scan with any camera").assertIsDisplayed()
            assertEquals("Second 灯籠\nline", compose.readQrCode())
            close()
            assertFocused("Harbor")
        }
    }

    @Test
    fun deleting_a_note_asks_once_more() {
        library.bookmarked("Lantern", episode = 1)
        library.noted("Ember", "First", at = 2)
        library.noted("Harbor", "Second", at = 1)
        show()
        goToTheNotes()
        goDownTo("Harbor")
        ok()
        goDownTo("Delete")
        ok()
        assertFocused("Cancel")
        ok()
        assertFocused("Harbor")
        assertEquals(2, library.notes.value.size)

        ok()
        goDownTo("Delete")
        ok()
        compose.press(Key.DirectionDown)
        ok()
        waitForNotes("First")
        assertFocused("Ember")
    }

    @Test
    fun a_removed_bookmark_leaves_focus_in_its_column() {
        library.bookmarked("Ember", episode = 1, at = 2)
        library.bookmarked("Harbor", episode = 2, at = 1)
        library.noted("Lantern", "Text")
        show()
        goDownTo("Harbor")
        listOf("Ember", TAB).forEach { next ->
            compose.hold(Key.DirectionCenter)
            goDownTo("Remove bookmark")
            ok()
            library.waitForFocus(next)
        }
        assertEquals(0, library.bookmarks.value.size)
        compose.onNodeWithText("No bookmarks yet").assertIsDisplayed()
        // The notes are still there to go to
        compose.press(Key.DirectionDown)
        assertFocused("Lantern")
    }

    @Test
    fun a_note_without_a_known_title() {
        library.lists.put("Secret", "https://hoshi.example/Ember", locked = true)
        library.lists.put("Open", "https://hoshi.example/Harbor")
        library.noted("Ember", "First", at = 2)
        library.noted("Harbor", "Second", at = 1)
        show()
        goToTheNotes()
        ok()
        compose.onNodeWithText("Note").assertIsDisplayed()
        assertFocused("Edit")
        control("Details").assertDoesNotExist()
        control("Delete").assertExists()
        compose.pressBack()
        assertFocused("Ember")

        compose.press(Key.DirectionDown)
        ok()
        control("Details").assertExists()
        // As when another device locks it
        library.lists.lock("Open")
        compose.waitForIdle()
        control("Details").assertDoesNotExist()
    }

    @Test
    fun a_show_in_the_history_is_known() {
        library.watched("Ember", at = 1, source = library.kitsune)
        library.noted("Ember", "First", source = library.kitsune)
        show()
        goToTheNotes()
        ok()
        goDownTo("Details")
        ok()
        assertEquals(listOf("Ember from Kitsune TV"), library.opened)
    }

    @Test
    fun an_empty_column() {
        library.noted("Ember", "First")
        show()
        compose.onNodeWithText("No bookmarks yet").assertIsDisplayed()
        compose.press(Key.DirectionDown)
        assertFocused("Ember")
        compose.press(Key.DirectionLeft)
        assertFocused(TAB)

        library.notes.value = emptyList()
        compose.waitForIdle()
        compose.onNodeWithText("No notes yet").assertIsDisplayed()
        assertFocused(TAB)
        compose.press(Key.DirectionDown)
        assertFocused(TAB)
    }

    @Test
    fun back_returns_to_a_row_that_is_far_down() {
        repeat(40) {
            library.bookmarked("Show ${"%02d".format(it)}", episode = 1, at = 100L - it)
            library.noted("Note ${"%02d".format(it)}", "Text", at = 100L - it)
        }
        library.favorites.value = List(40) { library.favorite("Note ${"%02d".format(it)}") }
        show()
        goToTheNotes()
        goDownTo("Note 33")
        ok()
        goDownTo("Details")
        ok()
        // A row that arrives above it while the page is away
        library.noted("Newest", "Text", at = 200)
        compose.waitForIdle()
        compose.pressBack()
        control("Note 33").assertIsFocused().assertIsDisplayed()

        compose.press(Key.DirectionLeft)
        goDownTo("Show 33")
        ok()
        library.bookmarks.update { rows -> rows.map { if (it.parentTitle == "Show 33") it.copy(timestamp = 200) else it } }
        compose.waitForIdle()
        compose.pressBack()
        control("Show 33").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun a_note_is_saved_although_the_page_closes() {
        library.noted("Ember", "First")
        show()
        goToTheNotes()
        ok()
        ok()
        val gate = CompletableDeferred<Unit>().also { library.noteGate = it }
        write("Changed")
        compose.pressBack()
        assertEquals(TvHome, library.navigation.backStack.last())
        assertEquals("First", library.notes.value.single().content)

        gate.complete(Unit)
        waitForNotes("Changed")
    }
}
