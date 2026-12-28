package com.programmersbox.animeworldtv.data

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions

/** One of the pages about data, used with the remote. */
class DataPage(private val compose: AndroidComposeTestRule<*, out ComponentActivity>) {
    val navigation = Navigation3Actions(TvHome)

    fun show(page: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalNavActions provides navigation, LocalNav3Actions provides navigation) {
            WithNotifier { TvTheme { page() } }
        }
    }

    fun row(text: String) = compose.onNode(hasText(text, substring = true) and hasClickAction())
    fun isShown(vararg texts: String) = texts.map { hasText(it, substring = true) }.reduce { all, one -> all and one }
        .let { compose.onAllNodes(it).fetchSemanticsNodes().isNotEmpty() }

    fun waitFor(vararg texts: String) = compose.runUntil { isShown(*texts) }
    private fun isFocusedOn(text: String) =
        compose.onAllNodes(hasText(text, substring = true) and isFocused()).fetchSemanticsNodes().isNotEmpty()

    fun waitForFocus(text: String) = compose.runUntil { isFocusedOn(text) }

    fun goTo(text: String, key: Key = Key.DirectionDown) {
        repeat(25) { if (!isFocusedOn(text)) compose.press(key) }
        waitForFocus(text)
    }

    fun ok() = compose.press(Key.DirectionCenter)
}
