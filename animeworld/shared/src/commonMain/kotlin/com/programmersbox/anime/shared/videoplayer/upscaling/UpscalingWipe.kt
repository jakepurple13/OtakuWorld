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
