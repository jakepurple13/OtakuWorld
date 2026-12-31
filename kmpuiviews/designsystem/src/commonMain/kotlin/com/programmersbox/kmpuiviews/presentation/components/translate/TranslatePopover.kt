package com.programmersbox.kmpuiviews.presentation.components.translate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.ElevatedCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

// The popover grows from the button, like the chip's reveal timing.
private const val GROW_MILLIS = 200
private const val INITIAL_SCALE = .85f

/** The frame only: growth, position, card. Place it next to its button (see [TranslateAnchor]). */
@Composable
fun TranslatePopover(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val origin = remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val positioner = remember { AnchoredPositionProvider(origin) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(GROW_MILLIS, easing = FastOutSlowInEasing)) }
    Popup(
        popupPositionProvider = positioner,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        ElevatedCard(
            modifier = Modifier.graphicsLayer {
                val p = grow.value
                transformOrigin = origin.value
                scaleX = INITIAL_SCALE + (1 - INITIAL_SCALE) * p
                scaleY = scaleX
                alpha = p
            }
        ) {
            content()
        }
    }
}

/** Below the button when it fits, else above; right edges lined up. [origin] is set to the button's corner. */
private class AnchoredPositionProvider(private val origin: MutableState<TransformOrigin>) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val below = anchorBounds.bottom
        val fitsBelow = below + popupContentSize.height <= windowSize.height
        val y = if (fitsBelow) below else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
        val originX = if (popupContentSize.width > 0) {
            ((anchorBounds.center.x - x).toFloat() / popupContentSize.width).coerceIn(0f, 1f)
        } else {
            1f
        }
        origin.value = TransformOrigin(originX, if (fitsBelow) 0f else 1f)
        return IntOffset(x, y)
    }
}
