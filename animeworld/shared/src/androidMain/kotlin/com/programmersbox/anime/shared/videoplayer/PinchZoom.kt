package com.programmersbox.anime.shared.videoplayer

import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Scale and translation for the video surface, relative to its Fit layout. */
data class SurfaceTransformValues(
    val scaleX: Float,
    val scaleY: Float,
    val translationX: Float,
    val translationY: Float,
) {
    companion object {
        val Identity = SurfaceTransformValues(1f, 1f, 0f, 0f)
    }
}

/**
 * The surface's scale and translation to draw [transform], given that `RESIZE_MODE_FIT` already
 * lays it out at [fit], centered in [container]. Scaling pivots on the surface center.
 */
internal fun surfaceTransformValues(transform: PictureTransform, fit: Size, container: Size) = SurfaceTransformValues(
    scaleX = transform.scaleX(fit.width),
    scaleY = transform.scaleY(fit.height),
    translationX = transform.left + transform.width / 2f - container.width / 2f,
    translationY = transform.top + transform.height / 2f - container.height / 2f,
)

/** Applies [values] to the player's video surface view. */
internal fun applySurfaceTransform(view: View, values: SurfaceTransformValues) {
    view.scaleX = values.scaleX
    view.scaleY = values.scaleY
    view.translationX = values.translationX
    view.translationY = values.translationY
}

/**
 * Two-finger pinch and pan. Does nothing while one finger is down; once a second finger lands it
 * consumes every change on [PointerEventPass.Initial], so the one-finger detectors below cancel.
 * Ends when fewer than two fingers remain. A step where a finger lands or lifts reports no zoom or
 * pan, so the picture doesn't jump to the new centroid.
 */
fun Modifier.pinchZoom(
    enabled: Boolean,
    onGesture: (centroid: Offset, zoomRatio: Float, panDelta: Offset) -> Unit,
    onEnd: () -> Unit,
): Modifier = if (!enabled) this else pointerInput(onGesture, onEnd) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinching = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.count { it.pressed }
            if (pressed >= 2) {
                pinching = true
                val steady = event.changes.all { it.pressed == it.previousPressed }
                onGesture(
                    event.calculateCentroid(useCurrent = true),
                    if (steady) event.calculateZoom() else 1f,
                    if (steady) event.calculatePan() else Offset.Zero,
                )
                event.changes.forEach { it.consume() }
            } else if (pinching) {
                event.changes.forEach { it.consume() }
                break
            }
            if (pressed == 0) break
        }
        if (pinching) onEnd()
    }
}
