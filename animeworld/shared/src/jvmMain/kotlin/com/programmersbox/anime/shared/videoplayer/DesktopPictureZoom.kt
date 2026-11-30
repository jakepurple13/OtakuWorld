package com.programmersbox.anime.shared.videoplayer

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Keyboard step for zoom in / out: 10 percentage points of Fit. */
internal const val ZOOM_KEY_STEP = 0.1f
private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 3f

/** A picture-size key press; see [zoomKeyFor]. */
internal sealed interface ZoomKey {
    data object Cycle : ZoomKey
    data object Reset : ZoomKey
    data object In : ZoomKey
    data object Out : ZoomKey
}

/**
 * `Z` cycles presets, `Shift+Z` resets to Fit, `=`/`+` zoom in and `-` zoom out. `0` is not
 * mapped: digits already jump through the episode.
 */
internal fun zoomKeyFor(key: Key, shift: Boolean): ZoomKey? = when (key) {
    Key.Z -> if (shift) ZoomKey.Reset else ZoomKey.Cycle
    Key.Equals, Key.Plus, Key.NumPadAdd -> ZoomKey.In
    Key.Minus, Key.NumPadSubtract -> ZoomKey.Out
    else -> null
}

/** Zoom factor for one Ctrl/⌘ + wheel event; scrolling up (negative delta) zooms in. */
internal fun scrollZoomRatio(scrollDeltaY: Float): Float = 1.1f.pow(-scrollDeltaY)

/**
 * The drawn picture's width relative to Fit, so 1:1 can be zoomed from where it is. Stretch has
 * no single level and reports 1.
 */
internal fun fitLevel(container: Size, video: Size, size: PictureSize): Float {
    if (size.preset == PicturePreset.Stretch) return 1f
    val fit = pictureTransform(container, video, PictureSize.Default, Offset.Zero).width
    return pictureTransform(container, video, size, Offset.Zero).width / fit
}

/** One keyboard zoom step from [level] (relative to Fit), rounded to whole percent and clamped to 50–300%. */
internal fun keyZoom(level: Float, step: Float): PictureSize =
    PictureSize(PicturePreset.Fit, ((level + step) * 100).roundToInt().div(100f).coerceIn(MIN_ZOOM, MAX_ZOOM))

/** HUD text: the preset name, or the zoom as a percentage. */
internal fun pictureHudText(size: PictureSize): String =
    if (size.zoom != 1f) "${(size.zoom * 100).roundToInt()}%" else size.preset.label

/**
 * Picture size and pan for the desktop player. Size changes animate from the last drawn rect;
 * drags and window resizes apply at once. Gestures that need geometry are no-ops until a frame
 * has been drawn with a known, non-zero size.
 */
@Stable
internal class PictureZoomState(
    /** The show the size is remembered for; null for downloads. */
    val showUrl: String?,
    private val scope: CoroutineScope,
    private val animationSpec: AnimationSpec<Float>,
) {
    var size by mutableStateOf(PictureSize.Default)
        private set

    /** Pan from center in px; clamped when set and again when drawn. */
    var pan by mutableStateOf(Offset.Zero)
        private set

    /** "Remember for this show"; on by default. */
    var rememberSize by mutableStateOf(true)
        private set

    private var progress by mutableFloatStateOf(1f)
    private var from: Rect? = null
    private var animation: Job? = null

    // The unsnapped Fit-relative level during a wheel burst, so small steps can leave a snap zone.
    private var scrollLevel: Float? = null
    private var lastScroll: TimeMark? = null

    // Written while drawing; plain fields so they never trigger recomposition.
    private var drawn: Rect? = null
    private var container = Size.Zero
    private var video = Size.Zero
    private val known get() = container.minDimension > 0f && video.minDimension > 0f

    /** Where to draw [video] inside [container], or null while either is empty. Call from the draw phase. */
    fun place(container: Size, video: Size): Rect? {
        if (container.minDimension <= 0f || video.minDimension <= 0f) return null
        this.container = container
        this.video = video
        val target = pictureTransform(container, video, size, pan).toRect()
        val start = from
        // A spring may overshoot 1, so only exactly 1 means settled.
        val rect = if (start != null && progress != 1f) lerp(start, target, progress) else target
        drawn = rect
        return rect
    }

    /** The drawn width relative to Fit (see [fitLevel]); the zoom alone until a frame is drawn. */
    fun level(): Float = if (known) fitLevel(container, video, size) else size.zoom

    /** True while the picture is bigger than the screen on either axis, so a drag can move it. */
    fun canPan(): Boolean {
        if (!known) return false
        val t = pictureTransform(container, video, size, pan)
        return t.width > container.width + 0.5f || t.height > container.height + 0.5f
    }

    fun panBy(delta: Offset) {
        if (!known) return
        pan = clamped(size, effectivePan() + delta)
    }

    /**
     * Sets a new size. With an [anchor] (relative to the container center) the point under it stays
     * still; without one the pan resets, as for a preset change.
     */
    fun change(newSize: PictureSize, anchor: Offset? = Offset.Zero) {
        scrollLevel = null
        applySize(newSize, anchor)
    }

    private fun applySize(newSize: PictureSize, anchor: Offset?) {
        val newPan = if (anchor == null || !known) {
            Offset.Zero
        } else {
            val ratio = fitLevel(container, video, newSize) / fitLevel(container, video, size)
            clamped(newSize, zoomAnchoredPan(effectivePan(), anchor, ratio))
        }
        if (newSize == size && newPan == pan) return
        from = drawn
        size = newSize
        pan = newPan
        progress = 0f
        animation?.cancel()
        animation = scope.launch { animate(0f, 1f, animationSpec = animationSpec) { value, _ -> progress = value } }
    }

    /** Ctrl/⌘ + wheel: zooms by [ratio] around [pointer] (container px), snapping at Fit and Fill. False until the size is known. */
    fun zoomAt(ratio: Float, pointer: Offset): Boolean {
        if (!known) return false
        val burst = lastScroll?.let { it.elapsedNow() < SCROLL_BURST_IDLE } == true
        val start = scrollLevel.takeIf { burst } ?: fitLevel(container, video, size)
        val level = (start * ratio).coerceIn(MIN_ZOOM, MAX_ZOOM)
        applySize(zoomTo(size, level, fillZoom(container, video)), pointer - container.center)
        scrollLevel = level
        lastScroll = TimeSource.Monotonic.markNow()
        return true
    }

    /** Applies a picture-size key; false when it needs a size that isn't known yet. */
    fun onKey(key: ZoomKey): Boolean {
        when (key) {
            ZoomKey.Cycle -> change(size.nextPreset(PicturePreset.entries), anchor = null)
            ZoomKey.Reset -> change(PictureSize.Default, anchor = null)
            ZoomKey.In, ZoomKey.Out -> {
                if (!known) return false
                val step = if (key == ZoomKey.In) ZOOM_KEY_STEP else -ZOOM_KEY_STEP
                change(keyZoom(fitLevel(container, video, size), step))
            }
        }
        return true
    }

    /** Turning remembering off forgets the show's saved size (see [rememberPictureZoom]); turning it on saves the current one. */
    fun setRemember(on: Boolean) {
        rememberSize = on
    }

    /** A new episode starts centered; the size and the switch stay. */
    fun resetPan() {
        pan = Offset.Zero
    }

    internal fun restore(saved: PictureSize) {
        scrollLevel = null
        size = saved
        pan = Offset.Zero
    }

    private fun effectivePan(): Offset {
        val t = pictureTransform(container, video, size, pan)
        return Offset(t.left + t.width / 2f, t.top + t.height / 2f) - container.center
    }

    private fun clamped(size: PictureSize, pan: Offset): Offset {
        val t = pictureTransform(container, video, size, Offset.Zero)
        return clampPan(container, Size(t.width, t.height), pan)
    }
}

private fun PictureTransform.toRect() = Rect(left, top, left + width, top + height)

/**
 * The picture size for [showUrl]: loaded from the show's saved size, then saved 300 ms after each
 * change while "Remember for this show" is on; turning it off deletes the show's entry. Size and switch live as long as the show does; a new
 * [source] (the episode's player) only resets the pan.
 */
@Composable
internal fun rememberPictureZoom(source: Any, showUrl: String?): PictureZoomState {
    val scope = rememberCoroutineScope()
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val state = remember(showUrl) { PictureZoomState(showUrl, scope, spec) }
    LaunchedEffect(state, source) { state.resetPan() }
    LaunchedEffect(state) {
        if (state.showUrl == null) return@LaunchedEffect
        state.restore(videoPlayerPictureSizes.get().pictureSizeFor(state.showUrl))
        snapshotFlow { state.size to state.rememberSize }
            .drop(1)
            .collectLatest { (size, on) ->
                // One collector for saves and deletes, so a pending save can't land after a delete.
                if (on) delay(SAVE_DELAY_MS)
                videoPlayerPictureSizes.set(videoPlayerPictureSizes.get().withPictureSize(state.showUrl, size.takeIf { on }))
            }
    }
    return state
}

private const val SAVE_DELAY_MS = 300L

/** A wheel burst ends after this long without a Ctrl/⌘ + wheel event. */
private val SCROLL_BURST_IDLE = 300.milliseconds
