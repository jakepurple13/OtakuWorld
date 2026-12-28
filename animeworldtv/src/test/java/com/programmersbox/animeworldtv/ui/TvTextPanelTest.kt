package com.programmersbox.animeworldtv.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.input.KeyboardType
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
class TvTextPanelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var visible by mutableStateOf(false)
    private var keyboardOpen = false
    private val texts = mutableListOf<String>()
    private var answer: String? = null

    private val keyboard = object : SoftwareKeyboardController {
        override fun show() {
            keyboardOpen = true
        }

        override fun hide() {
            keyboardOpen = false
        }
    }

    private fun open(initial: String = "", singleLine: Boolean = true) {
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                TvTheme {
                    Box(Modifier.fillMaxSize()) {
                        TvButton("Opener", onClick = { visible = true })
                        TvTextPanel(
                            visible = visible,
                            title = "Rename",
                            subtitle = null,
                            initial = initial,
                            button = "Save",
                            singleLine = singleLine,
                            keyboard = KeyboardType.Text,
                            onDone = {
                                texts += it
                                answer
                            },
                            onDismiss = { visible = false },
                            closeKeyboard = { keyboardOpen.also { keyboardOpen = false } },
                        )
                    }
                }
            }
        }
        control("Opener").requestFocus()
        compose.press(Key.DirectionCenter)
        keyboardOpen = false
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction() and !hasSetTextAction())
    private fun field() = compose.onNode(hasSetTextAction())

    @Test
    fun text_panel_keys() {
        open()
        field().assertIsFocused()

        compose.press(Key.DirectionCenter)
        assertEquals(true, keyboardOpen)
        assertEquals(emptyList<String>(), texts)

        field().performTextInput("Rainy")
        compose.pressBack()
        assertEquals(false, keyboardOpen)
        field().assertIsFocused().assert(hasText("Rainy"))

        compose.press(Key.DirectionDown)
        control("Save").assertIsFocused()
        answer = "Taken"
        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Taken").assertExists()
        field().assert(hasText("Rainy"))

        compose.press(Key.DirectionUp)
        field().assertIsFocused()
        field().performTextInput(" days")
        compose.onNodeWithText("Taken").assertDoesNotExist()

        compose.pressBack()
        field().assertDoesNotExist()
        control("Opener").assertIsFocused()
        assertEquals(listOf("Rainy"), texts)
    }

    @Test
    fun typing_goes_on_after_the_text_that_was_there() {
        open(initial = "Rainy")
        field().performTextInput(" days")
        field().performImeAction()
        compose.waitForIdle()

        assertEquals(listOf("Rainy days"), texts)
        field().assertDoesNotExist()

        // The next time starts over
        compose.press(Key.DirectionCenter)
        field().assertIsFocused().assert(hasText("Rainy"))
    }

    @Test
    fun a_long_text_has_lines_and_down_still_goes_to_the_button() {
        open(initial = "One\nTwo", singleLine = false)
        compose.press(Key.Enter)
        field().performTextInput("Three")
        compose.press(Key.DirectionDown)
        control("Save").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("One\nTwo\nThree"), texts)
    }
}
