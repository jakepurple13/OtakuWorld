package com.programmersbox.animeworldtv.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import com.programmersbox.animeworldtv.downloads.TestDrives
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class ListsTabTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun bounds(text: String) = control(text).getBoundsInRoot()

    private fun show() {
        library.show()
        library.openLists()
    }

    private fun titles(count: Int) = Array(count) { "Show $it" }

    /** How many covers the card of a list has. */
    private fun covers(list: String): Int {
        val density = compose.density.density
        val isCover = SemanticsMatcher("is a small cover") {
            it.layoutInfo.width == (52 * density).toInt() && it.layoutInfo.height == (78 * density).toInt()
        }
        val card = control(list).fetchSemanticsNode().boundsInRoot
        return compose.onAllNodes(isCover, useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }.distinct().count { it.center in card }
    }

    @Test
    fun lists_are_cards() {
        library.lists.put("Rainy days", *titles(12))
        library.lists.put("Short ones", *titles(2))
        library.lists.put("One", *titles(1))
        library.lists.put("Later")
        show()

        control("Rainy days").assert(hasText("12 titles"))
        control("Short ones").assert(hasText("2 titles"))
        control("One").assert(hasText("1 title"))
        control("Later").assert(hasText("0 titles"))
        val names = listOf("Rainy days", "Short ones", "One", "Later", "New list")
        assertEquals(TvSizes.ContentStart, bounds("Rainy days").left)
        assertEquals(1, names.take(3).map { bounds(it).top }.distinct().size)
        assertEquals(3, names.take(3).map { bounds(it).left }.distinct().size)
        assertTrue(bounds("Later").top > bounds("Rainy days").top)
        assertEquals(bounds("Rainy days").left, bounds("Later").left)
        assertEquals(bounds("Short ones").left, bounds("New list").left)
        assertEquals(listOf(3, 2, 1), names.take(3).map(::covers))

        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Later")
        compose.press(Key.DirectionRight)
        assertFocused("New list")
        compose.press(Key.DirectionUp, times = 2)
        assertFocused("Lists")
    }

    @Test
    fun a_list_comes_from_a_file() {
        val drives = TestDrives()
        library.storage = drives.context
        val folder = File(drives.usb, "Backups").apply { mkdirs() }
        fun list(name: String, locked: Boolean = false) = CustomList(
            CustomListItem("id-$name", name, useBiometric = locked, supabaseId = "row", isDirty = false),
            listOf("Ember", "Harbor", "Ember").map {
                CustomListInfo(uuid = "id-$name", title = it, description = "", url = it, imageUrl = "", source = "hoshi", supabaseId = "row", isDirty = false)
            },
        )
        fun write(name: String, vararg lists: CustomList) = File(folder, name).writeText(Json.encodeToString(lists.toList()))
        write("Rainy days.json", list("Rainy days"))
        write("Private.json", list("Private", locked = true))
        File(folder, "other.json").writeText("{}")
        File(folder, "huge.json").writeText("[" + " ".repeat(5_000_000) + "]")
        // The same list is here already
        library.lists.all.value = listOf(list("Rainy days"))
        show()

        control("Import a list").requestFocus()
        compose.press(Key.DirectionCenter)
        library.waitFor(hasText("Rainy days.json"))
        control("Rainy days.json").assert(hasText("2 titles · SanDisk USB drive"))
        control("Locked list").assertExists()
        listOf("Private", "other", "huge").forEach { compose.onNode(hasText(it, substring = true)).assertDoesNotExist() }
        control("Rainy days.json").requestFocus()
        compose.press(Key.DirectionCenter)
        compose.runUntil { library.notifier.banners.value.any { it.title == "The list was imported" } }
        val (old, new) = library.lists.all.value.partition { it.item.uuid == "id-Rainy days" }
        assertEquals(1, old.size)
        new.single().run {
            assertEquals("Rainy days", item.name)
            assertEquals(listOf("Ember", "Harbor"), list.map { it.url })
            assertTrue(list.all { it.uuid == item.uuid })
            // New rows for the sync too
            assertTrue(item.isDirty && item.supabaseId == null && list.all { it.isDirty && it.supabaseId == null })
        }

        control("Import a list").requestFocus()
        compose.press(Key.DirectionCenter)
        library.waitFor(hasText("Locked list"))
        control("Locked list").requestFocus()
        compose.press(Key.DirectionCenter)
        compose.runUntil { library.notifier.banners.value.any { it.subtitle == "A locked list doesn't show on a TV" } }
        assertTrue(library.lists.all.value.any { it.item.name == "Private" && it.item.useBiometric })
        compose.onNode(hasText("Private", substring = true)).assertDoesNotExist()
        drives.delete()
    }

    @Test
    fun a_list_that_cannot_be_stored() {
        val drives = TestDrives()
        library.storage = drives.context
        val list = CustomList(CustomListItem("id", "Rainy days"), emptyList())
        File(drives.usb, "Backups").apply { mkdirs() }.let { File(it, "a.json").writeText(Json.encodeToString(listOf(list))) }
        library.lists.isFull = true
        show()
        control("Import a list").requestFocus()
        compose.press(Key.DirectionCenter)
        library.waitFor(hasText("a.json"))
        control("a.json").requestFocus()
        compose.press(Key.DirectionCenter)
        compose.runUntil { library.notifier.banners.value.any { it.title == "Couldn't import the list" } }
        drives.delete()
    }

    @Test
    fun without_files_there_is_nothing_to_import() {
        val drives = TestDrives()
        library.storage = drives.context
        show()
        control("Import a list").requestFocus()
        compose.press(Key.DirectionCenter)
        library.waitFor(hasText("No lists found"))
        compose.pressBack()
        assertFocused("Import a list")
        drives.delete()
    }

    @Test
    fun a_chosen_cover_is_the_only_one() {
        library.lists.put("Rainy days", *titles(12))
        library.lists.all.update { lists -> lists.map { it.copy(item = it.item.copy(coverImageUrl = "https://hoshi.example/a.jpg")) } }
        show()
        assertEquals(1, covers("Rainy days"))
    }

    @Test
    fun locked_lists_are_not_shown() {
        library.lists.put("Private", *titles(7), locked = true)
        show()
        control("Favorites").assertExists()
        listOf("Private", "titles", "lock").forEach {
            compose.onNode(hasText(it, substring = true, ignoreCase = true)).assertDoesNotExist()
        }
        compose.press(Key.DirectionDown)
        assertFocused("New list")
    }

    @Test
    fun a_card_whose_list_gets_locked_or_deleted_gives_focus_to_the_next() {
        listOf("A list", "B list", "C list").forEach { library.lists.put(it, "Ember") }
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        assertFocused("B list")

        library.lists.lock("B list")
        compose.waitForIdle()
        control("B list").assertDoesNotExist()
        assertFocused("C list")

        library.lists.delete("C list")
        compose.waitForIdle()
        assertFocused("New list")
    }

    @Test
    fun a_new_list() {
        library.lists.put("Rainy days", "Ember")
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        val field = compose.onNode(hasSetTextAction())
        field.performImeAction()
        compose.waitForIdle()
        compose.onNodeWithText("Type a name first.").assertExists()

        field.performTextInput("Short ones ")
        field.performImeAction()
        compose.waitForIdle()
        field.assertDoesNotExist()
        assertEquals(emptyList<String>(), library.lists.urls("Short ones"))
        control("Short ones").assert(hasText("0 titles"))
        assertFocused("New list")
    }

    @Test
    fun a_list_that_is_open_further_down() {
        library.lists.put("Rainy days", "Ember")
        // From Home
        library.navigation.navigate(Screen.CustomListScreen.CustomListItem("Rainy days"))
        show()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        assertEquals(
            listOf(TvHome, Screen.FavoriteScreen, Screen.CustomListScreen.CustomListItem("Rainy days")),
            library.navigation.backStack.toList(),
        )
    }

    private fun showTwentyAndOpen(list: String) {
        repeat(20) { library.lists.put("List ${"%02d".format(it)}", "Ember") }
        show()
        compose.press(Key.DirectionDown, times = 6)
        compose.press(Key.DirectionRight)
        assertFocused(list)
        compose.press(Key.DirectionCenter)
        control(list).assertDoesNotExist()
    }

    @Test
    fun back_returns_to_a_list_that_is_far_down() {
        showTwentyAndOpen("List 16")
        compose.pressBack()
        assertFocused("List 16")
        control("List 16").assertIsDisplayed()
    }

    @Test
    fun back_returns_to_a_list_that_moved_to_the_front() {
        showTwentyAndOpen("List 16")
        // As the database does for one that was renamed
        library.lists.all.update { lists ->
            val moved = lists.single { it.item.name == "List 16" }
            listOf(moved.copy(item = moved.item.copy(name = "Rainy days"))) + (lists - moved)
        }
        compose.waitForIdle()
        compose.pressBack()
        assertFocused("Rainy days")
        control("Rainy days").assertIsDisplayed()
    }

    @Test
    fun back_returns_to_a_list_that_moved_far_down() {
        repeat(20) { library.lists.put("List ${"%02d".format(it)}", "Ember") }
        show()
        compose.press(Key.DirectionDown)
        assertFocused("List 00")
        compose.press(Key.DirectionCenter)
        library.lists.all.update { lists -> lists.drop(1) + lists.first() }
        compose.waitForIdle()
        compose.pressBack()
        assertFocused("List 00")
        control("List 00").assertIsDisplayed()
    }
}
