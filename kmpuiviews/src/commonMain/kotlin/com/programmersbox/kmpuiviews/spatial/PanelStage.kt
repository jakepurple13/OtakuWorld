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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A [PanelRequest] at one moment. [scene] stands for whatever else is drawn around the window, and fades with the panels. */
data class PanelArrangement(
    val main: DpSize,
    val sideWidth: Dp,
    val start: SlotContent?,
    val end: SlotContent?,
    val lowered: Dp = 0.dp,
    val scene: Any? = null,
) {
    internal val fading: List<Any> get() = listOfNotNull(start, end, scene)
}

fun PanelRequest.arrangement(scene: Any? = null) = PanelArrangement(main, sideWidth, start, end, lowered, scene)

/** How long new side panels wait for the system to resize the window. On the emulator that takes 0.8 to 1.5 seconds. */
private val ResizeTimeout = 2.seconds

/**
 * How long the system needs to notice that a lowered window is back in the center. Only a second safeguard: `XrSpatialRoot`
 * marks the center for the system while the window is lowered, and that alone keeps the window from sinking.
 */
private val CenterTime = 200.milliseconds

/**
 * Waits until the app can leave Full Space, for a window that was just moved up by [lowered]. Home Space opens where the
 * system last saw the window, and the next Full Space starts from there, so the window would sink a bit further each time.
 */
suspend fun awaitCentered(lowered: Dp) {
    if (lowered != 0.dp) delay(CenterTime)
}

/** The panels to draw. They follow the wanted ones, but only once the old side panels have faded. */
@Stable
class PanelStage internal constructor(initial: PanelArrangement?) {
    var shown by mutableStateOf(initial)
        private set

    private var leaving by mutableStateOf(emptySet<Any>())

    internal val progresses = mutableStateMapOf<Any, Animatable<Float, *>>()

    /** 0 is hidden and 1 is in place, for a side panel or the scene. Springs can overshoot. */
    fun progress(content: Any): Float = progresses[content]?.value ?: 0f

    /** Whether the screen of [content] is gone and it is only here to fade. */
    fun isLeaving(content: Any): Boolean = content in leaving

    /** How far below the center to draw the window. Before the app is [leaving] Full Space, it goes back to the center. */
    fun lowered(leaving: Boolean): Dp = if (leaving) 0.dp else shown?.lowered ?: 0.dp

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
        if (wanted.fading.any { progress(it) == 0f }) {
            awaitWindowSize { hasWindowSize(wanted.main) }
        }
        animate(wanted.fading, 1f, enter)
    }

    /** Hides the side panels and the scene. The window still gets the size that is wanted. */
    internal suspend fun hide(wanted: PanelArrangement?, spec: AnimationSpec<Float>) {
        markLeaving(wanted)
        animate(shown?.fading.orEmpty(), 0f, spec)
        replaceShown(wanted)
    }

    private fun markLeaving(wanted: PanelArrangement?) {
        leaving = shown?.fading.orEmpty().toSet() - wanted?.fading.orEmpty().toSet()
    }

    private fun replaceShown(wanted: PanelArrangement?) {
        shown = wanted
        leaving = emptySet()
        progresses.keys.retainAll(wanted?.fading.orEmpty().toSet())
    }

    /** Counts frames' time like the animations around it, so that a test's clock moves it too. */
    private suspend fun awaitWindowSize(hasSize: () -> Boolean) {
        val start = withFrameNanos { it }
        while (!hasSize()) {
            if (withFrameNanos { it } - start >= ResizeTimeout.inWholeNanoseconds) return
        }
    }

    private suspend fun animate(contents: Collection<Any>, target: Float, spec: AnimationSpec<Float>) = coroutineScope {
        contents.forEach { content ->
            launch { progresses.getOrPut(content) { Animatable(0f) }.animateTo(target, spec) }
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
