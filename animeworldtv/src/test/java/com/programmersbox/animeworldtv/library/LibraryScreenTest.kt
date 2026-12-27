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
    fun only_finished_tabs_are_there() {
        library.show()
        LibraryTab.entries.drop(1).forEach { library.control(it.label).assertDoesNotExist() }
        assertEquals(
            listOf("Favorites", "Lists", "History", "Bookmarks and notes"),
            LibraryTab.entries.map { it.label },
        )
    }
}
