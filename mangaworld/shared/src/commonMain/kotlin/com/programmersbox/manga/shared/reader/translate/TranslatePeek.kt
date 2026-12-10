package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation

/**
 * Two pointers held within touch slop for the long-press timeout ⇒ onPeek(position of the first
 * pointer); then onEnd when every pointer is up or the gesture is cancelled. Moving past slop before
 * the timeout cancels without peeking. Initial pass, consumes nothing (zoom, taps, long press untouched).
 *
 * The second pointer has to come down within the long-press timeout of the first; later, the
 * one-finger long press has already taken the gesture. A peek also ends when this modifier leaves
 * composition.
 */
internal fun Modifier.twoFingerPeek(enabled: () -> Boolean, onPeek: (Offset) -> Unit, onEnd: () -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!enabled()) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            val timeout = viewConfiguration.longPressTimeoutMillis
            val starts = mutableMapOf<PointerId, Offset>(first.id to first.position)

            // False once a pressed pointer has moved past slop from where it came down.
            fun PointerEvent.still(): Boolean {
                changes.forEach { if (it.pressed && it.id !in starts) starts[it.id] = it.position }
                return changes.none { it.pressed && (it.position - starts.getValue(it.id)).getDistance() > slop }
            }

            fun PointerEvent.pressed() = changes.count { it.pressed }

            // A second pointer, with nothing moved and the first still down.
            val twoDown = withTimeoutOrNull(timeout) {
                var down: Boolean? = null
                while (down == null) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    down = when {
                        !event.still() || event.pressed() == 0 -> false
                        event.pressed() >= 2 -> true
                        else -> null
                    }
                }
                down
            } ?: false
            if (!twoDown) return@awaitEachGesture

            // Held still: the timeout runs out before anything moves or lifts.
            val held = withTimeoutOrNull(timeout) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!event.still() || event.pressed() < 2) break
                }
            } == null
            if (!held || !enabled()) return@awaitEachGesture

            onPeek(currentEvent.changes.firstOrNull { it.id == first.id }?.position ?: first.position)
            try {
                // Pinching now still zooms; the peek holds until every pointer is up (a cancel lifts them all).
                while (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) Unit
            } finally {
                onEnd()
            }
        }
    }

/** [url] when its page is translated (Done), so it can be peeked at; else null. */
internal fun ReaderTranslation.peekable(url: String?): String? =
    url?.takeIf { pageState(it).value is PageStage.Done }
