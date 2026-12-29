package com.programmersbox.kmpuiviews.spatial

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/** A [PanelRequest] at one moment. */
data class PanelArrangement(val main: DpSize, val sideWidth: Dp, val start: SlotContent?, val end: SlotContent?) {
    internal val sides get() = listOfNotNull(start, end)
}

fun PanelRequest.arrangement() = PanelArrangement(main, sideWidth, start, end)

/** How long new side panels wait for the system to resize the window. On the emulator that takes 0.8 to 1.5 seconds. */
private val ResizeTimeout = 2.seconds

/** The panels to draw. They follow the wanted ones, but only once the old side panels have faded. */
@Stable
class PanelStage internal constructor(initial: PanelArrangement?) {
    var shown by mutableStateOf(initial)
        private set

    private var leaving by mutableStateOf(emptySet<SlotContent>())

    internal val progresses = mutableStateMapOf<SlotContent, Animatable<Float, *>>()

    /** 0 is hidden at the window's edge and 1 is in place. Springs can overshoot. */
    fun progress(side: SlotContent): Float = progresses[side]?.value ?: 0f

    /** Whether the screen of [side] is gone and the panel is only here to fade. */
    fun isLeaving(side: SlotContent): Boolean = side in leaving

    internal suspend fun show(
        wanted: PanelArrangement?,
        enter: AnimationSpec<Float>,
        fade: AnimationSpec<Float>,
        hasWindowSize: (DpSize) -> Boolean,
    ) {
        markLeaving(wanted)
        animate(leaving, 0f, fade)
        replaceShown(wanted)
        if (wanted == null) return
        // The system resizes the window after the panels have moved, and they would overlap until then.
        if (wanted.sides.any { progress(it) == 0f }) {
            awaitWindowSize { hasWindowSize(wanted.main) }
        }
        animate(wanted.sides, 1f, enter)
    }

    /** Hides the side panels. The window still gets the size that is wanted. */
    internal suspend fun hide(wanted: PanelArrangement?, spec: AnimationSpec<Float>) {
        markLeaving(wanted)
        animate(shown?.sides.orEmpty(), 0f, spec)
        replaceShown(wanted)
    }

    private fun markLeaving(wanted: PanelArrangement?) {
        leaving = shown?.sides.orEmpty().toSet() - wanted?.sides.orEmpty().toSet()
    }

    private fun replaceShown(wanted: PanelArrangement?) {
        shown = wanted
        leaving = emptySet()
        progresses.keys.retainAll(wanted?.sides.orEmpty().toSet())
    }

    /** Counts frames' time like the animations around it, so that a test's clock moves it too. */
    private suspend fun awaitWindowSize(hasSize: () -> Boolean) {
        val start = withFrameNanos { it }
        while (!hasSize()) {
            if (withFrameNanos { it } - start >= ResizeTimeout.inWholeNanoseconds) return
        }
    }

    private suspend fun animate(sides: Collection<SlotContent>, target: Float, spec: AnimationSpec<Float>) = coroutineScope {
        sides.forEach { side ->
            launch { progresses.getOrPut(side) { Animatable(0f) }.animateTo(target, spec) }
        }
    }
}

@Composable
fun rememberPanelStage(
    wanted: PanelArrangement?,
    visible: Boolean,
    hasWindowSize: (DpSize) -> Boolean,
): PanelStage {
    val stage = remember { PanelStage(wanted) }
    val currentHasWindowSize by rememberUpdatedState(hasWindowSize)
    val enter = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(wanted, visible) {
        if (visible) {
            stage.show(wanted, enter, fade) { currentHasWindowSize(it) }
        } else {
            stage.hide(wanted, enter)
        }
    }
    return stage
}

/** Keeps pointers and keys away from everything inside while [ignored]. Back and Escape still pass, for the app. */
fun Modifier.ignoreInput(ignored: Boolean): Modifier = if (!ignored) this else this
    .onPreviewKeyEvent { it.key != Key.Back && it.key != Key.Escape }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
