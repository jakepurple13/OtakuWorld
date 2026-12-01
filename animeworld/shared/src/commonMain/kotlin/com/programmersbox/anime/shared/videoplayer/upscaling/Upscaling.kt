package com.programmersbox.anime.shared.videoplayer.upscaling

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Length of the before/after wipe played when the upscaling mode changes. */
const val UPSCALE_WIPE_MS = 420

/** How long to wait for the first upscaled frame before giving up on a mode. */
const val UPSCALE_FIRST_FRAME_TIMEOUT_MS = 500L

/** Video upscaling the player can apply; [cost] is a rough relative GPU cost. */
enum class Upscaling(val label: String, val description: String, val cost: Int) {
    Off("Off", "Plays video at its own resolution. No extra GPU work.", 0),
    Fsr("FSR", "Light. Sharpens edges after scaling. Works on any video.", 1),
    Anime4k("Anime4K", "Heavy. Rebuilds line art for anime. Best for 720p and lower.", 3),
}

/** Which upscaling modes the current player backend can run. */
enum class UpscalingSupport { Full, FsrOnly, None }

fun Upscaling.isAllowed(support: UpscalingSupport): Boolean = when (support) {
    UpscalingSupport.Full -> true
    UpscalingSupport.FsrOnly -> this != Upscaling.Anime4k
    UpscalingSupport.None -> this == Upscaling.Off
}

/** This mode, or the strongest allowed mode below it when [support] rules it out. */
fun Upscaling.effective(support: UpscalingSupport): Upscaling =
    Upscaling.entries.take(ordinal + 1).last { it.isAllowed(support) }

fun allowedUpscaling(support: UpscalingSupport): List<Upscaling> =
    Upscaling.entries.filter { it.isAllowed(support) }

/** The next allowed mode after [effective], wrapping around. */
fun Upscaling.next(support: UpscalingSupport): Upscaling {
    val allowed = allowedUpscaling(support)
    return allowed[(allowed.indexOf(effective(support)) + 1) % allowed.size]
}

enum class WipeDirection { Forward, Backward }

/** Moving to a higher option wipes left to right; to a lower one, right to left. */
fun wipeDirection(from: Upscaling, to: Upscaling): WipeDirection =
    if (to.ordinal > from.ordinal) WipeDirection.Forward else WipeDirection.Backward

/** The new picture covers [newStart]..[newEnd] of the width; the divider sits at [lineX]. */
data class WipeSplit(val newStart: Float, val newEnd: Float, val lineX: Float)

fun wipeSplit(progress: Float, direction: WipeDirection): WipeSplit = when (direction) {
    WipeDirection.Forward -> WipeSplit(0f, progress, progress)
    WipeDirection.Backward -> WipeSplit(1f - progress, 1f, 1f - progress)
}

/**
 * Size to upscale to: the source fit into the view, at most 2x the source and never below it.
 * An unknown (non-positive) source or view size returns the source size unchanged.
 */
fun upscaleTarget(srcW: Int, srcH: Int, viewW: Int, viewH: Int): Pair<Int, Int> {
    if (srcW <= 0 || srcH <= 0 || viewW <= 0 || viewH <= 0) return srcW to srcH
    val scale = min(viewW.toFloat() / srcW, viewH.toFloat() / srcH).coerceIn(1f, 2f)
    return max(srcW, (srcW * scale).roundToInt()) to max(srcH, (srcH * scale).roundToInt())
}
