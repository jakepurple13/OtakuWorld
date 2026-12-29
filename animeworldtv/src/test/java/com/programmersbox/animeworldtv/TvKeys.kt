package com.programmersbox.animeworldtv

import android.os.Looper
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

/** Presses a remote key [times] times, wherever focus is. */
fun ComposeTestRule.press(key: Key, times: Int = 1) {
    repeat(times) {
        onNode(isRoot()).performKeyInput { pressKey(key) }
        waitForIdle()
    }
}

/** Holds a remote key past the long-press time, repeating as a real remote does, then lets go. */
fun ComposeTestRule.hold(key: Key) {
    onNode(isRoot()).performKeyInput {
        keyDown(key)
        advanceEventTime(viewConfiguration.longPressTimeoutMillis * 2)
        keyUp(key)
    }
    waitForIdle()
}

/** Presses the remote's Back. It goes through the activity, because `BackHandler` never sees keys sent to a node. */
fun AndroidComposeTestRule<*, out ComponentActivity>.pressBack() {
    runOnUiThread {
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    }
    waitForIdle()
}

/** Lets [millis] pass in small steps, for while the clock is stopped. Nothing else tells Compose about changes then. */
fun ComposeTestRule.passTime(millis: Long) {
    // Five frames, because the clock only stops at whole ones
    val step = 80L
    repeat(((millis + step - 1) / step).toInt()) {
        runOnUiThread { Snapshot.sendApplyNotifications() }
        mainClock.advanceTimeBy(step)
    }
    waitForIdle()
}

/**
 * Waits for something that isn't on screen, and runs the main thread meanwhile. `waitUntil` alone doesn't, so what comes
 * back from another thread after the last `waitForIdle` would never go on.
 */
fun ComposeTestRule.runUntil(condition: () -> Boolean) = waitUntil(5_000) {
    if (hasContent()) {
        waitForIdle()
    } else {
        // `waitForIdle` would block the main thread for two seconds here, in case content still comes
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
    }
    condition()
}

private fun ComposeTestRule.hasContent(): Boolean =
    this !is AndroidComposeTestRule<*, *> || activity.findViewById<ViewGroup>(android.R.id.content).childCount > 0

/** All that the row called [title] says. */
fun ComposeTestRule.textsOf(title: String): List<String> =
    onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }

/** Whether the only text that is [text] misses a part of itself. */
fun ComposeTestRule.isCutOff(text: String): Boolean {
    val results = mutableListOf<TextLayoutResult>()
    val node = onNode(hasText(text) and !hasClickAction(), useUnmergedTree = true).fetchSemanticsNode()
    assertTrue(checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action).invoke(results))
    return results.single().run { hasVisualOverflow || (0 until lineCount).any(::isLineEllipsized) }
}

/**
 * Runs what was given to [Dispatchers.Default] before, such as new colors, up to where it goes back to another thread. For
 * something that mustn't happen, which no condition can wait for: it holds all threads of the dispatcher at the same time.
 */
fun runDefaultDispatcher() = runBlocking {
    val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    val held = CountDownLatch(threads)
    repeat(threads) {
        launch(Dispatchers.Default) {
            held.countDown()
            assertTrue(held.await(10, TimeUnit.SECONDS))
        }
    }
}
