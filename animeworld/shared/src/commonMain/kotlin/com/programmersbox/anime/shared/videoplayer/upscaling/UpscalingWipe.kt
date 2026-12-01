package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The upscaling mode the player draws, plus the directional wipe played when it changes. While
 * [previous] is non-null, the picture is split by [wipeSplit] of [progress] and [direction].
 */
@Stable
class UpscalingWipe(initial: Upscaling) {
    var shown by mutableStateOf(initial)
        private set

    /** The mode being wiped away; `null` when no wipe is running. */
    var previous by mutableStateOf<Upscaling?>(null)
        private set

    var direction by mutableStateOf(WipeDirection.Forward)
        private set

    private val animation = Animatable(1f)
    val progress: Float get() = animation.value

    private val mutex = MutatorMutex()

    /**
     * Wipes from the current mode to [mode]. A wipe already running is cut short at its end. The
     * wipe starts once [awaitFirstFrame] returns, or after [UPSCALE_FIRST_FRAME_TIMEOUT_MS].
     */
    suspend fun switchTo(mode: Upscaling, awaitFirstFrame: suspend () -> Unit = {}) = mutex.mutate {
        if (mode == shown) {
            snapNow(mode)
            return@mutate
        }
        direction = wipeDirection(shown, mode)
        previous = shown
        shown = mode
        animation.snapTo(0f)
        try {
            withTimeoutOrNull(UPSCALE_FIRST_FRAME_TIMEOUT_MS) { awaitFirstFrame() }
            animation.animateTo(1f, tween(UPSCALE_WIPE_MS, easing = EaseOutCubic))
        } finally {
            previous = null
        }
    }

    /** Shows [mode] at once, with no wipe; a wipe already running is cut short. For values not picked by the user, e.g. the stored setting loading. */
    suspend fun snapTo(mode: Upscaling) = mutex.mutate { snapNow(mode) }

    private suspend fun snapNow(mode: Upscaling) {
        previous = null
        shown = mode
        animation.snapTo(1f)
    }
}

@Composable
fun rememberUpscalingWipe(initial: Upscaling): UpscalingWipe = remember { UpscalingWipe(initial) }


/** The wipe divider at [x]: a 2 dp white line with a soft glow either side. */
fun DrawScope.drawWipeLine(x: Float) {
    val glow = 8.dp.toPx()
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.5f to Color.White.copy(alpha = 0.6f),
            1f to Color.Transparent,
            startX = x - glow,
            endX = x + glow,
        ),
        topLeft = Offset(x - glow, 0f),
        size = Size(glow * 2, size.height),
    )
    val line = 2.dp.toPx()
    drawRect(Color.White, topLeft = Offset(x - line / 2, 0f), size = Size(line, size.height))
}
