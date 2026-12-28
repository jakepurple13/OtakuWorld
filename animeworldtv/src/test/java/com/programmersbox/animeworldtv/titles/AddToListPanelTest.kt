package com.programmersbox.animeworldtv.titles

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestion
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestions
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class AddToListPanelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val lists by lazy { TestLists(compose.activity) }
    private val card = TitleCard("key", "Ember", "About Ember", "ember", "ember.jpg", "hoshi", source = null)
    private var fit = noListFit()
    private var held by mutableStateOf<TitleCard?>(null)

    private fun open() {
        val koin = koinApplication { modules(module { single { lists.repository }; single { fit } }) }
        compose.setContent {
            KoinIsolatedContext(koin) {
                TvTheme {
                    Box(Modifier.fillMaxSize()) {
                        TvButton("Cover", onClick = { held = card })
                        AddToListPanel(held, onDismiss = { held = null })
                    }
                }
            }
        }
        control("Cover").requestFocus()
        ok()
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun assertFocused(text: String) = control(text).assertIsFocused()
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)
    private fun field() = compose.onNode(hasSetTextAction())

    @Test
    fun lists_show_a_check() {
        lists.put("Rainy days", "harbor", "lantern")
        lists.put("Short ones", "ember")
        open()

        compose.onNodeWithText("Ember").assertExists()
        control("2 titles").assertIsOff()
        control("1 title").assertIsOn()
        assertFocused("Rainy days")

        ok()
        assertEquals(listOf("harbor", "lantern", "ember"), lists.urls("Rainy days"))
        val added = lists.all.value.first().list.last()
        assertEquals(
            listOf("Ember", "About Ember", "ember.jpg", "hoshi"),
            added.run { listOf(title, description, imageUrl, source) },
        )
        control("Rainy days").assertIsOn()
        control("3 titles").assertIsFocused()

        down()
        assertFocused("Short ones")
        ok()
        assertEquals(emptyList<String>(), lists.urls("Short ones"))
        control("Short ones").assertIsOff()
        assertFocused("Short ones")

        compose.pressBack()
        control("Short ones").assertDoesNotExist()
        assertFocused("Cover")
    }

    @Test
    fun lists_that_fit_are_marked() {
        lists.put("Rainy days", "harbor", "lantern")
        lists.put("Short ones", "ember")
        lists.put("Zebra")
        val prompts = mutableListOf<String>()
        val answers = MutableStateFlow<ListSuggestions>(ListSuggestions.Loading)
        fit = ListFit(TestAi(), isIncognito = { false }, suggest = { prompts += it.title; answers })
        open()
        assertFocused("Rainy days")
        down()
        assertFocused("Short ones")
        assertEquals(listOf("Ember"), prompts)
        answers.value = ListSuggestions.Ready(listOf("Short ones", "Rainy days").map { ListSuggestion(it, listOf("cozy")) }, listOf("cozy"))
        compose.waitForIdle()
        // Nothing moves
        assertFocused("Short ones")
        control("Rainy days").assert(hasText("✦ Fits this title, 2 titles"))
        // It is on that one already
        control("Short ones").assert(hasText("1 title"))
        control("Zebra").assert(hasText("0 titles"))
        compose.pressBack()
        compose.runUntil { answers.subscriptionCount.value == 0 }
    }

    @Test
    fun an_incognito_title_is_not_sent_to_a_model() {
        lists.put("Rainy days")
        fit = ListFit(TestAi(), isIncognito = { it.url == "ember" }, suggest = { error("asked about ${it.title}") })
        open()
        assertFocused("Rainy days")
        control("Rainy days").assert(hasText("0 titles"))
    }

    // The database puts the list that changed last first
    @Test
    fun a_changed_list_keeps_its_place() {
        lists.put("A")
        lists.put("B")
        lists.put("C")
        open()
        down(2)
        ok()
        assertFocused("C")
        compose.press(Key.DirectionUp)
        assertFocused("B")
    }

    @Test
    fun locked_lists_are_not_offered() {
        lists.put("Open")
        lists.put("Secret", "ember", "hidden", locked = true)
        open()

        compose.onNodeWithText("Secret", substring = true).assertDoesNotExist()
        compose.onNodeWithText("2 titles", substring = true).assertDoesNotExist()
        assertFocused("Open")
        down()
        assertFocused("New list")
        down()
        assertFocused("New list")
    }

    // It may be on the page only because of that list
    @Test
    fun a_list_that_held_the_title_gets_locked() {
        lists.put("Mine", "ember")
        lists.put("Other", "harbor")
        lists.put("Secret", "ember", locked = true)
        open()
        lists.lock("Other")
        compose.waitForIdle()
        assertFocused("Mine")

        // On its own list or not
        ok()
        assertEquals(emptyList<String>(), lists.urls("Mine"))
        assertFocused("Mine")
        ok()
        lists.lock("Mine")
        compose.waitForIdle()
        compose.onNodeWithText("Ember").assertDoesNotExist()
        assertFocused("Cover")
    }

    @Test
    fun a_list_that_held_the_title_gets_locked_while_a_new_one_is_named() {
        lists.put("Mine", "ember")
        open()
        down()
        ok()
        field().assertIsFocused()

        lists.lock("Mine")
        compose.waitForIdle()
        field().assertDoesNotExist()
        assertFocused("Cover")

        ok()
        field().assertDoesNotExist()
        assertFocused("New list")
    }

    @Test
    fun a_new_list_gets_the_title() {
        open()
        assertFocused("New list")
        ok()
        field().assertIsFocused()

        field().performTextInput("  ")
        down()
        assertFocused("Create")
        ok()
        compose.onNodeWithText("Type a name first.").assertExists()
        assertEquals(0, lists.all.value.size)

        field().performTextInput("Rainy days ")
        field().performImeAction()
        compose.waitForIdle()

        assertEquals(listOf("ember"), lists.urls("Rainy days"))
        field().assertDoesNotExist()
        control("Rainy days").assertIsOn()
        assertFocused("New list")
        compose.pressBack()
        assertFocused("Cover")
    }
}
