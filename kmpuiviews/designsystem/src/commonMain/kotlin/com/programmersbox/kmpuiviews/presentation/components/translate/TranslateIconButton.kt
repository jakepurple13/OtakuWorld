package com.programmersbox.kmpuiviews.presentation.components.translate

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemonInk

const val TRANSLATE_BUTTON_TAG = "translateButton"
const val TRANSLATE_LABEL = "文A"

/**
 * 文A; filled lemon while translation is on.
 * [label] replaces 文A (the title's own target, e.g. "ES"). Holding it calls [onHold] instead of [onClick].
 */
@Composable
fun TranslateIconButton(
    on: Boolean,
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    onHold: (() -> Unit)? = null,
) {
    val buttonModifier = modifier
        .testTag(TRANSLATE_BUTTON_TAG)
        .onHold(onHold)
        .semantics { contentDescription = description }
    val text = label ?: TRANSLATE_LABEL
    if (on) {
        FilledIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = TranslateLemon, contentColor = TranslateLemonInk),
            modifier = buttonModifier,
        ) { Text(text, fontWeight = FontWeight.Bold) }
    } else {
        IconButton(onClick = onClick, modifier = buttonModifier) { Text(text) }
    }
}

/** The 文A button with its options popover, which [popover] places (it anchors to this box). */
@Composable
fun TranslateAnchor(popover: @Composable () -> Unit, content: @Composable () -> Unit) = Box {
    content()
    popover()
}

/**
 * Press and hold: [onHold] runs after the long-press timeout and the rest of the press is
 * swallowed, so the button's own click doesn't fire too. A short press is left alone.
 * With [skipConsumedDown], a press that a parent already took, as a scroll does to stop a fling, never holds.
 */
@Composable
fun Modifier.onHold(onHold: (() -> Unit)?, skipConsumedDown: Boolean = false): Modifier {
    if (onHold == null) return this
    val hold by rememberUpdatedState(onHold)
    return pointerInput(skipConsumedDown) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (skipConsumedDown && down.isConsumed) return@awaitEachGesture
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial)
                true
            }
            if (released == null) {
                hold()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}
