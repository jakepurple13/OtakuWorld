package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlin.math.abs

private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 3f
private const val SAVE_DELAY_MS = 300L

// How far a pinch must move from Fit size before it leaves Stretch, so resting fingers keep it.
private const val STRETCH_HOLD = 0.04f

/**
 * Picture size and pan for the Android player. Lives in [VideoViewModel], so it survives a recreated activity;
 * a new episode opens a new screen and starts centered. Gestures are no-ops until both the
 * container and the video size are known.
 */
@Stable
class PinchZoomState(
    /** The show the size is remembered for; null for downloads. */
    val showUrl: String?,
) {
    var size by mutableStateOf(PictureSize.Default)
        private set

    /** Pan from center in px, kept clamped to the picture's overflow. */
    var pan by mutableStateOf(Offset.Zero)
        private set

    /** "Remember for this show"; on by default. */
    var rememberSize by mutableStateOf(true)
        private set

    /** True while two fingers are down. */
    var pinching by mutableStateOf(false)
        private set

    /** The player view's size in px. */
    var container by mutableStateOf(Size.Zero)

    /** The video frame size in px, pixel aspect applied; zero until known. */
    var video by mutableStateOf(Size.Zero)

    val known get() = container.minDimension > 0f && video.minDimension > 0f

    /** The picture level relative to Fit (see [fitRelative]), for the popover slider. */
    val level: Float get() = fitRelative(size, if (known) fillZoom(container, video) else 1f)

    // The unsnapped Fit-relative level during a pinch, so small per-frame steps can leave a snap zone.
    private var rawLevel: Float? = null

    /** Scale and translation for the video surface; identity until the sizes are known. */
    fun surfaceValues(): SurfaceTransformValues {
        if (!known) return SurfaceTransformValues.Identity
        val fit = pictureTransform(container, video, PictureSize.Default, Offset.Zero)
        return surfaceTransformValues(pictureTransform(container, video, size, pan), Size(fit.width, fit.height), container)
    }

    /**
     * One pinch step: zooms by [zoomRatio] around [centroid] (container px) and pans by [panDelta].
     * Returns true when this step snapped onto Fit or Fill, for a haptic tick. A step with no zoom
     * or pan (a finger landing) changes nothing, and Stretch holds until the pinch moves 4% away.
     */
    fun pinch(centroid: Offset, zoomRatio: Float, panDelta: Offset): Boolean {
        if (!known) return false
        pinching = true
        val fill = fillZoom(container, video)
        val oldLevel = fitRelative(size, fill)
        val level = ((rawLevel ?: oldLevel) * zoomRatio).coerceIn(MIN_ZOOM, MAX_ZOOM)
        rawLevel = level
        if (zoomRatio == 1f && panDelta == Offset.Zero) return false
        if (size.preset == PicturePreset.Stretch && abs(level - 1f) <= STRETCH_HOLD) return false
        val newSize = zoomTo(size, level, fill)
        val ratio = fitRelative(newSize, fill) / oldLevel
        val anchored = zoomAnchoredPan(clamped(size, pan), centroid - container.center, ratio)
        val snapped = newSize != size && newSize.zoom == 1f &&
            (newSize.preset == PicturePreset.Fit || newSize.preset == PicturePreset.Fill)
        size = newSize
        pan = clamped(newSize, anchored + panDelta)
        return snapped
    }

    /** The fingers lifted: within 8% of Fit or Fill the size settles there. */
    fun endPinch() {
        pinching = false
        rawLevel = null
        if (!known) return
        val settled = settle(size, fillZoom(container, video))
        if (settled != size) change(settled)
    }

    /** A size from the popover: a new preset recenters, a zoom change scales the pan around the center. */
    fun change(newSize: PictureSize) {
        pan = if (newSize.preset != size.preset || !known) {
            Offset.Zero
        } else {
            val fill = fillZoom(container, video)
            clamped(newSize, zoomAnchoredPan(clamped(size, pan), Offset.Zero, fitRelative(newSize, fill) / fitRelative(size, fill)))
        }
        size = newSize
    }

    /** Turning remembering off forgets the show's saved size (see [persist]); on saves the current one. */
    fun setRemember(on: Boolean) {
        rememberSize = on
    }

    internal fun restore(saved: PictureSize) {
        size = saved
        pan = Offset.Zero
    }

    private fun clamped(size: PictureSize, pan: Offset): Offset {
        if (!known) return Offset.Zero
        val t = pictureTransform(container, video, size, Offset.Zero)
        return clampPan(container, Size(t.width, t.height), pan)
    }
}

/**
 * Loads the show's saved size, then saves 300 ms after each change while "Remember for this show"
 * is on; turning it off deletes the show's entry. Returns at once for downloads.
 */
suspend fun PinchZoomState.persist() {
    val url = showUrl ?: return
    restore(videoPlayerPictureSizes.get().pictureSizeFor(url))
    snapshotFlow { size to rememberSize }
        .drop(1)
        .collectLatest { (size, on) ->
            if (on) delay(SAVE_DELAY_MS)
            videoPlayerPictureSizes.set(videoPlayerPictureSizes.get().withPictureSize(url, size.takeIf { on }))
        }
}
