package com.programmersbox.anime.shared.videoplayer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * How the video is sized inside the player container.
 */
@Serializable
enum class PicturePreset(val label: String) {
    /** Whole frame visible, letterboxed. */
    Fit("Fit"),

    /** Frame covers the container, cropping the overflow. */
    Fill("Fill"),

    /** Frame is stretched to the container, ignoring aspect ratio. */
    Stretch("Stretch"),

    /** One container pixel per video pixel. */
    Original("1:1"),
}

/**
 * A preset plus a user zoom. [zoom] multiplies the preset's base scale and is ignored for
 * [PicturePreset.Stretch].
 */
@Serializable
data class PictureSize(
    val preset: PicturePreset = PicturePreset.Fit,
    val zoom: Float = 1f,
) {
    companion object {
        val Default = PictureSize()
    }
}

/**
 * Where the video lands inside the container: top-left corner and size, in container pixels.
 */
data class PictureTransform(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    /** Horizontal scale relative to a picture of [fitWidth]. */
    fun scaleX(fitWidth: Float): Float = width / fitWidth

    /** Vertical scale relative to a picture of [fitHeight]. */
    fun scaleY(fitHeight: Float): Float = height / fitHeight
}

private const val MinZoom = 0.5f
private const val MaxZoom = 3f
private const val DragSnap = 0.04f
private const val ReleaseSnap = 0.08f

private fun fitBase(container: Size, video: Size) = min(container.width / video.width, container.height / video.height)

private fun fillBase(container: Size, video: Size) = max(container.width / video.width, container.height / video.height)

/**
 * Places [video] (in pixels) inside [container] for [size], shifted by [pan] from center.
 * The pan is clamped so the picture never leaves a gap it did not already have.
 */
fun pictureTransform(container: Size, video: Size, size: PictureSize, pan: Offset): PictureTransform {
    val picture = when (size.preset) {
        PicturePreset.Stretch -> container
        PicturePreset.Fit -> video * (fitBase(container, video) * size.zoom)
        PicturePreset.Fill -> video * (fillBase(container, video) * size.zoom)
        PicturePreset.Original -> video * size.zoom
    }
    val clamped = clampPan(container, picture, pan)
    return PictureTransform(
        left = (container.width - picture.width) / 2f + clamped.x,
        top = (container.height - picture.height) / 2f + clamped.y,
        width = picture.width,
        height = picture.height,
    )
}

/**
 * Limits [pan] on each axis to `±max(0, (picture - container) / 2)`, so a picture smaller than
 * the container cannot be panned.
 */
fun clampPan(container: Size, picture: Size, pan: Offset): Offset {
    val maxX = max(0f, (picture.width - container.width) / 2f)
    val maxY = max(0f, (picture.height - container.height) / 2f)
    return Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
}

/**
 * The zoom that turns Fit into Fill (Fill base scale divided by Fit base scale).
 */
fun fillZoom(container: Size, video: Size): Float = fillBase(container, video) / fitBase(container, video)

/**
 * The picture level relative to Fit: 1 is Fit, [fillZoom] is Fill. Stretch and Original report 1.
 */
fun fitRelative(size: PictureSize, fillZoom: Float): Float = when (size.preset) {
    PicturePreset.Fit -> size.zoom
    PicturePreset.Fill -> size.zoom * fillZoom
    PicturePreset.Stretch, PicturePreset.Original -> 1f
}

private fun snap(level: Float, fillZoom: Float, tolerance: Float): PictureSize = when {
    abs(level - 1f) <= tolerance -> PictureSize(PicturePreset.Fit)
    abs(level / fillZoom - 1f) <= tolerance -> PictureSize(PicturePreset.Fill)
    else -> PictureSize(PicturePreset.Fit, level)
}

/**
 * The size for a gesture-driven Fit-relative level ([targetFitRelative]), clamped to `0.5..3`.
 * Within 4% of Fit or Fill it snaps to that preset. [current] is not read: callers convert it
 * with [fitRelative] first.
 */
@Suppress("UNUSED_PARAMETER")
fun zoomTo(current: PictureSize, targetFitRelative: Float, fillZoom: Float): PictureSize =
    snap(targetFitRelative.coerceIn(MinZoom, MaxZoom), fillZoom, DragSnap)

/**
 * Snaps [size] to Fit or Fill when it is within 8% of either, for when a gesture is released.
 * Stretch and Original are returned unchanged.
 */
fun settle(size: PictureSize, fillZoom: Float): PictureSize = when (size.preset) {
    PicturePreset.Fit, PicturePreset.Fill -> snap(fitRelative(size, fillZoom), fillZoom, ReleaseSnap)
    PicturePreset.Stretch, PicturePreset.Original -> size
}

/**
 * The next preset in [presets] order, with zoom reset to 1. A preset missing from [presets]
 * moves to the first entry.
 */
fun PictureSize.nextPreset(presets: List<PicturePreset>): PictureSize {
    val index = presets.indexOf(preset)
    return PictureSize(presets[(index + 1) % presets.size])
}

/**
 * The pan that keeps the point under [anchor] (relative to the container center) still when the
 * picture scales by [ratio].
 */
fun zoomAnchoredPan(pan: Offset, anchor: Offset, ratio: Float): Offset = (pan - anchor) * ratio + anchor
