package com.programmersbox.animeworldtv

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey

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
    waitForIdle()
    condition()
}
