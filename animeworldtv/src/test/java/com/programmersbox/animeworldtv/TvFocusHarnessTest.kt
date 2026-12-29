package com.programmersbox.animeworldtv

import android.app.Application
import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Proves that remote-key focus tests work on the JVM; every TV screen test relies on this setup. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvFocusHarnessTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun remote_keys_move_focus_and_click() {
        var clicks = 0
        compose.setContent {
            val first = remember { FocusRequester() }
            Row {
                Button(onClick = {}, modifier = Modifier.testTag("first").focusRequester(first)) { Text("First") }
                Button(onClick = { clicks++ }, modifier = Modifier.testTag("second")) { Text("Second") }
            }
            LaunchedEffect(Unit) { first.requestFocus() }
        }
        compose.onNodeWithTag("first").assertIsFocused()

        compose.press(Key.DirectionRight)
        compose.onNodeWithTag("second").assertIsFocused()

        compose.press(Key.DirectionCenter)
        assertEquals(1, clicks)
    }

    @Test
    fun hold_repeats_past_the_long_press_time() {
        val events = mutableListOf<android.view.KeyEvent>()
        compose.setContent {
            val focus = remember { FocusRequester() }
            Box(
                Modifier
                    .size(10.dp)
                    .onKeyEvent { events += it.nativeKeyEvent; true }
                    .focusRequester(focus)
                    .focusable()
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        }

        compose.hold(Key.DirectionCenter)

        assertEquals(0, events.first().repeatCount)
        assertEquals(ACTION_UP, events.last().action)
        assertTrue(events.any { it.action == ACTION_DOWN && it.repeatCount > 0 })
    }
}
