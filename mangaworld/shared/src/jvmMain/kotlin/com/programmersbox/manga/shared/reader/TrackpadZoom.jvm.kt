package com.programmersbox.manga.shared.reader

import androidx.compose.animation.core.snap
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import net.engawapg.lib.zoomable.ZoomState

internal actual fun Modifier.trackpadZoom(zoomState: ZoomState): Modifier = composed {
    val scope = rememberCoroutineScope()
    pointerInput(zoomState) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: continue
                val factor = when (event.type) {
                    PointerEventType.ScaleChange -> change.scaleFactor
                    // Cmd/Ctrl + two-finger scroll zoomed as a wheel before; plain pans stay with the scroller.
                    PointerEventType.PanMove ->
                        if (event.keyboardModifiers.isMetaPressed || event.keyboardModifiers.isCtrlPressed) {
                            panZoomFactor(change.panOffset.y)
                        } else {
                            continue
                        }

                    else -> continue
                }
                if (factor == 1f) continue
                val target = pinchTargetScale(zoomState.scale, factor, zoomState.maxScale)
                scope.launch { zoomState.changeScale(target, change.position, snap()) }
                change.consume()
            }
        }
    }
}
