package com.programmersbox.animeworldtv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/** The shortest time between two steps while Left or Right is held. A remote repeats it every 50 ms. */
private const val STEP_MILLIS = 120L

/** Keeps Left and Right for [onStep]. Without it they do what they do in every row. */
@Composable
internal fun Modifier.steps(onStep: ((up: Boolean) -> Unit)?): Modifier {
    val keys = remember { StepKeys() }
    if (onStep == null) return this
    return onFocusChanged { if (!it.hasFocus) keys.release() }.onKeyEvent {
        if (it.key != Key.DirectionLeft && it.key != Key.DirectionRight) return@onKeyEvent false
        val event = it.nativeKeyEvent
        if (it.type == KeyEventType.KeyDown && keys.press(event.repeatCount, event.eventTime)) onStep(it.key == Key.DirectionRight)
        true
    }
}

private class StepKeys {
    private var isPressed = false
    private var lastStep = 0L

    /** Whether to step. Not for the repeats of a key that was already down when the row got focus. */
    fun press(repeat: Int, time: Long): Boolean {
        if (repeat == 0) isPressed = true
        if (!isPressed || (repeat > 0 && time - lastStep < STEP_MILLIS)) return false
        lastStep = time
        return true
    }

    fun release() {
        isPressed = false
    }
}
