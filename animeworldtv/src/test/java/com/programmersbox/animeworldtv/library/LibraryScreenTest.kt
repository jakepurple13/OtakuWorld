package com.programmersbox.animeworldtv.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import org.junit.Assert.assertEquals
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
class LibraryScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    @Test
    fun the_tab_has_focus_first() {
        library.favorites.value = null
        library.show()
        library.assertFocused("Favorites")
        library.favorites.value = library.shows(20)
        library.waitFor(hasText("20 titles"))
        library.control("Favorites").assertIsFocused().assertIsSelected()

        compose.press(Key.DirectionDown)
        library.assertFocused("Filter")
        // From anywhere in the first row, not only from right below it
        compose.press(Key.DirectionRight, times = 2)
        library.assertFocused("Search favorites")
        compose.press(Key.DirectionUp)
        library.assertFocused("Favorites")

        compose.press(Key.DirectionDown, times = 2)
        compose.onNode(isFocused() and hasText("Show", substring = true)).assertExists()
    }

    @Test
    fun left_opens_the_menu_on_library() {
        library.favorites.value = library.shows(1)
        library.show()
        compose.press(Key.DirectionLeft)
        compose.onNode(isFocused() and hasText("Library") and hasClickAction()).assertExists()
    }

    @Test
    fun every_tab_opens() {
        library.show()
        compose.press(Key.DirectionUp)
        listOf("Favorites", "Lists", "History", "Bookmarks and notes").forEach {
            compose.press(Key.DirectionCenter)
            library.control(it).assertIsFocused().assertIsSelected()
            compose.press(Key.DirectionRight)
        }
    }

    @Test
    fun tabs_are_remembered() {
        library.install(library.hoshi)
        library.lists.put("Rainy days", "Ember")
        library.lists.put("Short ones", "Harbor", "Lantern")
        library.show()
        library.openLists()
        library.control("Lists").assertIsFocused().assertIsSelected()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        library.assertFocused("Short ones")

        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        library.assertFocused("Harbor")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("Harbor from Hoshi Stream"), library.opened)

        compose.pressBack()
        library.assertFocused("Harbor")
        compose.pressBack()
        library.assertFocused("Short ones")
        library.control("Lists").assertIsSelected()
    }

    @Test
    fun focus_survives_changing_tabs() {
        // Its source isn't known, so opening it waits on a page over this one
        library.favorites.value = library.shows(3)
        library.lists.put("Rainy days", "Ember")
        library.show()
        library.openLists()
        compose.press(Key.DirectionDown)
        library.assertFocused("Rainy days")
        compose.press(Key.DirectionUp)
        library.assertFocused("Lists")
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionCenter)
        library.control("Favorites").assertIsFocused().assertIsSelected()

        compose.press(Key.DirectionDown, times = 2)
        library.assertFocused("Show 00")
        compose.press(Key.DirectionCenter)
        library.assertFocused("Cancel")
        compose.press(Key.DirectionCenter)
        library.assertFocused("Show 00")
    }

    /** To the page of [destination] from the menu, which is open on Library or Browse. */
    private fun choose(destination: String, key: Key) {
        compose.press(key)
        library.assertFocused(destination)
        compose.press(Key.DirectionCenter)
    }

    @Test
    fun coming_back_from_the_menu_focuses_the_selected_tab() {
        library.show()
        library.openLists()
        // Past the first tab, which is between the selected one and the menu
        compose.press(Key.DirectionLeft)
        library.assertFocused("Favorites")
        compose.press(Key.DirectionLeft)
        choose("Browse", Key.DirectionUp)
        library.control("Browse page").assertExists()
        compose.press(Key.DirectionLeft)
        choose("Library", Key.DirectionDown)
        library.control("Lists").assertIsFocused().assertIsSelected()
    }

    @Test
    fun choosing_library_again_focuses_the_selected_tab() {
        library.show()
        library.openLists()
        compose.press(Key.DirectionLeft)
        library.assertFocused("Favorites")
        compose.press(Key.DirectionLeft)
        library.assertFocused("Library")
        compose.press(Key.DirectionCenter)
        library.control("Lists").assertIsFocused().assertIsSelected()
    }

    @Test
    fun coming_back_from_the_menu_focuses_the_card_that_had_focus() {
        library.lists.put("Rainy days", "Ember")
        library.show()
        library.openLists()
        compose.press(Key.DirectionDown)
        library.assertFocused("Rainy days")
        compose.press(Key.DirectionLeft)
        choose("Browse", Key.DirectionUp)
        compose.press(Key.DirectionLeft)
        choose("Library", Key.DirectionDown)
        library.assertFocused("Rainy days")
    }
}
