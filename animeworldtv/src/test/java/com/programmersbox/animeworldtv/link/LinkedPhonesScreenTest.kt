package com.programmersbox.animeworldtv.link

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class LinkedPhonesScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val navigation = Navigation3Actions(TvHome)

    private fun show(vararg names: String) {
        runBlocking { names.forEach { phones.add(LinkedPhone(it, it, "token", "secret", 0)) } }
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) {
                TvTheme { LinkedPhonesScreen(phones, LinkServer(phones, "Living room")) }
            }
        }
    }

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }
    private fun linked() = runBlocking { phones.phones.first().map { it.name } }

    private fun removeFocused() {
        compose.press(Key.DirectionCenter)
        control("Cancel").assertIsFocused()
        compose.press(Key.DirectionDown)
        control("Remove this device").assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    @Test
    fun phones_can_be_removed() {
        show("Pixel 9", "Fold", "Tablet")
        waitForFocus("Pixel 9")
        control("Pixel 9").assert(hasText("Not connected"))
        removeFocused()
        waitForFocus("Fold")
        assertEquals(listOf("Fold", "Tablet"), linked())

        compose.press(Key.DirectionDown)
        removeFocused()
        waitForFocus("Link a phone")
        compose.press(Key.DirectionUp)
        removeFocused()
        waitForFocus("Link a phone")
        control("Fold").assertDoesNotExist()
        assertEquals(emptyList<String>(), linked())
    }

    @Test
    fun pressing_ok_too_often_removes_nothing() {
        show("Pixel 9")
        waitForFocus("Pixel 9")
        compose.press(Key.DirectionCenter, times = 2)
        waitForFocus("Pixel 9")
        compose.press(Key.DirectionCenter)
        compose.pressBack()
        waitForFocus("Pixel 9")
        assertEquals(listOf("Pixel 9"), linked())
    }

    @Test
    fun opens_at_the_first_of_many_phones() {
        show(*Array(10) { "Phone $it" })
        waitForFocus("Phone 0")
        control("Phone 0").assertIsDisplayed()
    }

    @Test
    fun without_a_phone() {
        show()
        waitForFocus("Link a phone")
        compose.press(Key.DirectionCenter)
        assertEquals(PairPhone, navigation.backStack.last())
    }
}
