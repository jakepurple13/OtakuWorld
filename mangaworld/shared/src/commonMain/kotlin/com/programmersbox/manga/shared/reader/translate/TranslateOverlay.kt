package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.ui.semantics.SemanticsPropertyKey
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import kotlinx.coroutines.coroutineScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.lettering
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import io.kamel.core.Resource
import io.kamel.image.asyncPainterResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.min
import com.programmersbox.manga.pagetranslate.model.Box as PageBox

internal const val TRANSLATE_SWEEP_TAG = "translateSweep"
internal const val TRANSLATE_OUTLINES_TAG = "translateOutlines"
internal const val TRANSLATE_REVEAL_TAG = "translateReveal"
internal const val TRANSLATE_BUBBLES_TAG = "translateBubbles"
internal const val TRANSLATE_ORIGINAL_TAG = "translateOriginal"
internal const val TRANSLATE_COMPARE_HANDLE_TAG = "translateCompareHandle"
internal const val TRANSLATE_PEEK_PILL_TAG = "translatePeekPill"

/** Followed by the bubble's index: its ring (carrying [RingStateKey]) and its badge. */
internal const val TRANSLATE_RING_TAG = "translateRing:"
internal const val TRANSLATE_BADGE_TAG = "translateBadge:"

/** Followed by the bubble's index: its tap target. */
internal const val BUBBLE_TARGET_TAG = "translateBubble:"

// Motion from the approved mockup.
private const val SWEEP_MILLIS = 1500
private const val POP_MILLIS = 350
private const val REVEAL_MILLIS = 350
private const val ORIGINAL_MILLIS = 150

private val COMPARE_LINE = 2.dp
private val COMPARE_OUTLINE = 1.dp
private val COMPARE_HANDLE = 24.dp
private const val STAGGER_MILLIS = 120L
/** A translated bubble's dashes grow together into a solid ring. */
private const val CLOSE_MILLIS = 600

/** A finished bubble's ring fades to faint, and its badge out. */
private const val FADE_MILLIS = 400

/** A ring back to full strength (its sheet opened). */
private const val BRIGHTEN_MILLIS = 200
private const val FAINT_ALPHA = .45f
private val RING_WIDTH = 2.dp
private const val BADGE_SWAP_MILLIS = 150
private val BADGE_SIZE = 18.dp
private val Amber = Color(0xFFE0A800)
private val CssEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** CSS `ease`, the mockup's wipe timing. */
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

/**
 * The reader's translation for its pages; null (the default) leaves pages exactly as they were.
 * [onBubbleTap] gets the page URL and bubble index of a lettered bubble tapped while translation is on.
 * [selected] is the bubble whose sheet is open, if any.
 */
internal class PageTranslationHost(
    val translation: ReaderTranslation,
    val zoomed: () -> Boolean,
    val onBubbleTap: (url: String, index: Int) -> Unit = { _, _ -> },
    val selected: () -> BubbleRef? = { null },
    /** Whether the original shows for this page url: the peek, Show original, or Alt. */
    val original: (url: String) -> Boolean = { false },
    /** Whether this page url is held to peek at its original (two-finger hold or desktop Alt); it gets the "Original" pill. */
    val peeking: (url: String) -> Boolean = { false },
    val compare: () -> Float? = { null },
    val onCompare: (Float) -> Unit = {},
    /** The bubble the mouse is over, on the page or in the desktop panel; its ring shows full strength. */
    val hovered: () -> BubbleRef? = { null },
    /** Null where pages report no hover (only the desktop reader, which has the bubble panel). */
    val onBubbleHover: ((BubbleRef?) -> Unit)? = null,
)

internal val LocalPageTranslation = staticCompositionLocalOf<PageTranslationHost?> { null }

/** Decodes the lettered page (a local file) through Kamel, so the reader's Kamel loader later hits its memory cache. */
internal val kamelRenderedPainter: @Composable (String) -> Painter? = { url ->
    (asyncPainterResource(url) as? Resource.Success)?.value
}

/**
 * A reader page with translation. [content] gets the URL to load and a callback to report that
 * URL as shown. While translation is off nothing here touches [translation] beyond its on/off
 * state, and nothing takes taps. While it is on, a short tap on a bubble of a finished page goes
 * to [onBubbleTap] (and not to the reader); taps elsewhere reach the reader as before.
 *
 * A finished page keeps the original in [content] until [renderedPainter] has decoded the
 * lettered page. The overlay then draws the lettered page over the original (wiping each bubble,
 * or all at once for a page that was already done or when zoomed in; only the bubbles whose text
 * changed when one bubble was edited or retranslated), and only then is [content] switched. The overlay stays until [content] reports the lettered page shown, so the loader's
 * skeleton or fade-in is never seen.
 *
 * A finished page keeps a faint solid ring around each bubble; [selectedBubble] (the bubble whose
 * sheet is open) gets its ring at full strength.
 */
@Composable
internal fun TranslatedPage(
    url: String,
    translation: ReaderTranslation?,
    zoomed: () -> Boolean,
    modifier: Modifier = Modifier,
    renderedPainter: @Composable (String) -> Painter? = kamelRenderedPainter,
    onBubbleTap: ((index: Int) -> Unit)? = null,
    selectedBubble: () -> Int? = { null },
    original: () -> Boolean = { false },
    /** The original shows because it is held to peek: an "Original" pill marks it. */
    peeking: () -> Boolean = { false },
    originalPainter: @Composable (String) -> Painter? = { null },
    /** The reader's page filter, also drawn on the original and Compare so a peek never flashes an unfiltered page. */
    colorFilter: ColorFilter? = null,
    compare: () -> Float? = { null },
    onCompare: (Float) -> Unit = {},
    onBubbleHover: ((index: Int?) -> Unit)? = null,
    content: @Composable BoxScope.(url: String, onShown: () -> Unit) -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val enabled = translation?.enabled?.collectAsState()?.value == true
        val stage = if (translation != null && enabled) {
            remember(translation, url) { translation.pageState(url) }.collectAsState().value
        } else {
            null
        }
        val done = stage as? PageStage.Done
        val renderedUrl = if (translation != null && done != null) remember(done) { translation.displayUrl(url) } else null
        // A page already done when it first shows gets no wipe, only the hidden swap.
        val doneWhenShown = remember(url) { done != null }
        // The overlay draws the whole lettered page: content may switch to it.
        var swapped by remember(url, renderedUrl) { mutableStateOf(false) }
        // content has drawn the lettered page itself: the overlay can go.
        var contentShowsRendered by remember(url, renderedUrl) { mutableStateOf(false) }
        // The lettered page content last switched to. A new target re-letters the page: the old
        // lettering stays while it works and the new one wipes in over it, never the original.
        var lettered by remember(url) { mutableStateOf<String?>(null) }
        // The finished page behind [lettered], to tell which bubbles a new one changed.
        var letteredDone by remember(url) { mutableStateOf<PageStage.Done?>(null) }
        val relettering = stage is PageStage.DownloadingPack || stage is PageStage.Translating || stage == PageStage.Lettering
        val held = lettered?.takeIf { enabled && (relettering || (done != null && it != renderedUrl)) }
        val shown = when {
            renderedUrl != null && swapped -> renderedUrl
            held != null -> held
            else -> url
        }
        SideEffect {
            // Read again from scratch (new From, retry): the old lettering is gone, not held.
            if (!enabled || stage == null || stage == PageStage.Finding || stage is PageStage.Found) {
                lettered = null
                letteredDone = null
            } else if (renderedUrl != null && swapped) {
                lettered = renderedUrl
                letteredDone = done
            }
        }
        // One call site for content, so turning translation on or off never recreates the image loader.
        content(shown) { if (shown == renderedUrl) contentShowsRendered = true }
        if (enabled && translation != null) {
            val work by remember(translation, url) { translation.bubbleWork(url) }.collectAsState()
            val animateReveal = (!doneWhenShown || held != null) && !zoomed()
            val only = if (done != null && held != null) remember(done, letteredDone) { changedBubbles(letteredDone, done) } else null
            // Bubbles whose new lettering has wiped in.
            val landed = remember(done) { mutableStateSetOf<Int>() }
            // Bubbles waiting for their lettering to wipe in: their rings stay at full strength until it lands.
            val landing = if (done != null && renderedUrl != null && !swapped && animateReveal) {
                (only ?: done.result.bubbles.indices.toSet()) - landed
            } else {
                emptySet()
            }
            if (done != null && renderedUrl != null && !contentShowsRendered) {
                renderedPainter(renderedUrl)?.let { painter ->
                    RevealRendered(
                        painter = painter,
                        done = done,
                        animate = animateReveal,
                        only = only,
                        onLanded = { landed += it },
                        onCovered = { swapped = true },
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            val wantsOriginal = done != null && original()
            val currentCompare by rememberUpdatedState(compare)
            val currentOnCompare by rememberUpdatedState(onCompare)
            // Read here only as on/off, so dragging the divider never recomposes the page.
            val compareOn by remember { derivedStateOf { currentCompare() != null } }
            // Compare: the divider owns the page, so its rings and bubble taps go.
            val originalNow = if (wantsOriginal || (done != null && compareOn)) originalPainter(url) else null
            // Only once the original has loaded: until then the page keeps its rings and taps.
            val comparing = done != null && compareOn && originalNow != null
            // Kept after the original is let go of, so it can fade out.
            var heldOriginal by remember(url) { mutableStateOf<Painter?>(null) }
            if (originalNow != null) heldOriginal = originalNow
            val originalAlpha = remember(url) { Animatable(0f) }
            val reduced = rememberReducedMotion()
            val originalShown = wantsOriginal && originalNow != null
            LaunchedEffect(originalShown, reduced) {
                val target = if (originalShown) 1f else 0f
                if (reduced) originalAlpha.snapTo(target) else originalAlpha.animateTo(target, tween(ORIGINAL_MILLIS, easing = FastOutSlowInEasing))
            }
            // Rings go once the original covers them.
            val ringsHidden by remember(originalShown) { derivedStateOf { originalShown && originalAlpha.value >= 1f } }
            // Over the reveal, so a finished page keeps its rings while the lettering wipes in.
            if (!ringsHidden && !comparing) {
                TranslateOverlay(
                    url = url,
                    stage = stage,
                    working = work?.takeIf { it.failure == null }?.index,
                    selected = selectedBubble,
                    landing = landing,
                    modifier = Modifier.matchParentSize(),
                )
            }
            if (done != null && onBubbleTap != null && !originalShown && !comparing) {
                BubbleTargets(done, onBubbleTap, onBubbleHover, Modifier.matchParentSize())
            }
            // Under the original, so Show original and the peek win over Compare.
            if (done != null && comparing && originalNow != null && !ringsHidden) {
                CompareLayer(originalNow, done, colorFilter, { currentCompare() }, { currentOnCompare(it) }, Modifier.matchParentSize())
            }
            val layer = heldOriginal
            val layerVisible by remember(originalShown) { derivedStateOf { originalShown || originalAlpha.value > 0f } }
            if (done != null && layer != null && layerVisible) {
                OriginalLayer(layer, done, colorFilter, { originalAlpha.value }, Modifier.matchParentSize())
            }
            if (done != null && originalShown && peeking()) {
                PeekPill(done, { originalAlpha.value }, Modifier.matchParentSize())
            }
        }
    }
}

/**
 * Scan sweep while text is found, then a ring and badge per bubble: while the page is worked on,
 * and on a finished page too (faint, the [selected] one full; the [working] one dashed again).
 */
@Composable
private fun TranslateOverlay(url: String, stage: PageStage?, working: Int?, selected: () -> Int?, landing: Set<Int>, modifier: Modifier) {
    // Read here, not by the page: only this overlay reacts when a sheet opens or closes.
    val selected = selected()
    // Lettering and a pack download keep the bubbles last seen.
    val last = remember(url) { arrayOfNulls<PageShape>(1) }
    val shape = when (stage) {
        is PageStage.Found -> PageShape(stage.bubbles, stage.width, stage.height)
        is PageStage.Translating -> PageShape(stage.bubbles, stage.width, stage.height)
        is PageStage.Done -> PageShape(stage.result.bubbles, stage.result.width, stage.result.height)
        is PageStage.DownloadingPack, PageStage.Lettering -> last[0]
        else -> null
    }
    if (shape != null) last[0] = shape
    when {
        stage == PageStage.Finding -> ScanSweep(modifier)
        shape != null -> {
            val indices = shape.bubbles.indices
            val rings = indices.map { ringState(stage, it, working, selected, landing) ?: RingState.Dashed }
            val translated = when (stage) {
                is PageStage.Translating -> stage.done
                PageStage.Lettering, is PageStage.Done -> shape.bubbles.size
                else -> null
            }
            val badges = indices.map { if (stage is PageStage.Done && it == working) BadgeState.Working else badgeState(it, translated) }
            BubbleRings(url, shape, rings, badges, finished = stage is PageStage.Done, modifier)
        }
    }
}

/** The bubbles of a page and the image size their boxes are in. */
private data class PageShape(val bubbles: List<Bubble>, val width: Int, val height: Int)

internal enum class BadgeState { Waiting, Working, Done }

/**
 * Bubble [index]'s badge when [done] bubbles are translated, in order: done ones get a check, the
 * next one a spinner, the rest their number. [done] null (translation not started) is all waiting.
 */
internal fun badgeState(index: Int, done: Int?): BadgeState = when {
    done == null || index > done -> BadgeState.Waiting
    index < done -> BadgeState.Done
    else -> BadgeState.Working
}

/** How a bubble's ring looks. */
internal sealed interface RingState {
    /** Not translated yet (or being changed): dashed, full strength, with its badge. */
    data object Dashed : RingState

    /** Translated, its lettering not on the page yet: solid, full strength, with its badge. */
    data object Closing : RingState

    /** On a finished page: solid, [faint] unless its sheet is open; no badge. */
    data class Solid(val faint: Boolean) : RingState
}

/**
 * Bubble [index]'s ring at [stage]; null where there are no rings (translation off, finding text,
 * nothing to translate, failed). On a finished page the [working] bubble (being edited or
 * retranslated) is dashed again, bubbles still [landing] stay closing, and the [selected] one is full.
 */
internal fun ringState(
    stage: PageStage?,
    index: Int,
    working: Int? = null,
    selected: Int? = null,
    landing: Set<Int> = emptySet(),
): RingState? = when (stage) {
    is PageStage.Found, is PageStage.DownloadingPack -> RingState.Dashed
    is PageStage.Translating -> if (index < stage.done) RingState.Closing else RingState.Dashed
    PageStage.Lettering -> RingState.Closing
    is PageStage.Done -> when (index) {
        working -> RingState.Dashed
        in landing -> RingState.Closing
        else -> RingState.Solid(faint = index != selected)
    }
    else -> null
}

private val RingState.alpha get() = if (this is RingState.Solid && faint) FAINT_ALPHA else 1f
private val RingState.badged get() = this !is RingState.Solid

/** A bubble ring's state, for tests. Not read by accessibility services. */
internal val RingStateKey = SemanticsPropertyKey<RingState>("TranslateRingState")

/** One bubble's motion. It starts at its first state as it is, so a finished page shows its rings at once. */
private class RingMotion(initial: RingState) {
    val pop = Animatable(if (initial is RingState.Solid) 1f else 0f)

    /** 0 = dashed, 1 = solid. */
    val solid = Animatable(if (initial is RingState.Dashed) 0f else 1f)
    val alpha = Animatable(initial.alpha)
    val badge = Animatable(if (initial.badged) 1f else 0f)

    suspend fun moveTo(target: RingState, reduced: Boolean) = coroutineScope {
        launch {
            val to = if (target is RingState.Dashed) 0f else 1f
            if (to == solid.value) return@launch
            // Back to dashed at once; closing grows the dashes into the gaps.
            if (reduced || to == 0f) solid.snapTo(to) else solid.animateTo(to, tween(CLOSE_MILLIS, easing = FastOutSlowInEasing))
        }
        launch {
            val to = target.alpha
            if (to == alpha.value) return@launch
            if (reduced) {
                alpha.snapTo(to)
            } else {
                alpha.animateTo(to, tween(if (to < alpha.value) FADE_MILLIS else BRIGHTEN_MILLIS, easing = FastOutSlowInEasing))
            }
        }
        launch {
            val to = if (target.badged) 1f else 0f
            if (to == badge.value) return@launch
            if (reduced) badge.snapTo(to) else badge.animateTo(to, tween(FADE_MILLIS))
        }
    }
}

/** A lemon band sweeping down the page, over and over, while text is found. */
@Composable
private fun ScanSweep(modifier: Modifier) {
    val sweep = rememberInfiniteTransition(label = "translateSweep").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SWEEP_MILLIS, easing = CssEaseInOut), RepeatMode.Restart),
        label = "translateSweep",
    )
    Box(
        modifier
            .testTag(TRANSLATE_SWEEP_TAG)
            .drawWithContent {
                drawContent()
                val band = 60.dp.toPx()
                val top = -band + (size.height + band) * sweep.value
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.Transparent, Lemon.copy(alpha = .55f), Color.Transparent),
                        startY = top,
                        endY = top + band,
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, band),
                )
            }
    )
}

/**
 * Ring and badge per bubble. New rings pop in one after another. A ring is dashed until its bubble
 * is translated, then its dashes grow together into a solid line; on a finished page it fades to
 * faint and its badge (number -> spinner -> check) fades out. Nothing covers the text.
 * With reduced motion every change snaps.
 */
@Composable
private fun BubbleRings(url: String, shape: PageShape, rings: List<RingState>, badges: List<BadgeState>, finished: Boolean, modifier: Modifier) {
    val reduced = rememberReducedMotion()
    val areas = shape.bubbles.map { it.area() }
    // Keyed on the page and its boxes, so stage changes over the same bubbles never replay anything.
    val motions = remember(url, areas) { rings.map { RingMotion(it) } }
    LaunchedEffect(motions) {
        motions.filter { it.pop.value <= 0f }.forEachIndexed { order, motion ->
            launch {
                if (reduced) {
                    motion.pop.snapTo(1f)
                    return@launch
                }
                delay(order * STAGGER_MILLIS)
                motion.pop.snapTo(.9f)
                motion.pop.animateTo(1f, keyframes {
                    durationMillis = POP_MILLIS
                    .9f at 0 using LinearEasing
                    1.06f at (POP_MILLIS * .6f).toInt() using CssEaseInOut
                    1f at POP_MILLIS
                })
            }
        }
    }
    motions.forEachIndexed { i, motion ->
        val ring = rings[i]
        LaunchedEffect(motion, ring, reduced) { motion.moveTo(ring, reduced) }
    }
    val faded = motions.map { motion -> remember(motion) { derivedStateOf { motion.badge.value <= 0f } } }
    BoxWithConstraints(modifier.testTag(TRANSLATE_OUTLINES_TAG)) {
        val fit = fitRect(shape.width, shape.height, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        val density = LocalDensity.current
        val gap = with(density) { 3.dp.toPx() }
        val screen = areas.map { it.toScreen(fit, shape.width, shape.height) }
        val boxes = screen.map { it.inflate(gap) }
        // A finished page rings only the bubbles that have a tap target.
        val ringed = shape.bubbles.indices.map { !finished || shape.bubbles[it].hasTarget(screen[it]) }
        Canvas(Modifier.matchParentSize()) {
            val dash = 6.dp.toPx()
            val space = 4.dp.toPx()
            boxes.forEachIndexed { i, r ->
                val motion = motions[i]
                val s = motion.pop.value
                if (!ringed[i] || s <= 0f) return@forEachIndexed
                val solid = motion.solid.value
                scale(s, pivot = r.center) {
                    drawRoundRect(
                        color = Amber,
                        topLeft = r.topLeft,
                        size = r.size,
                        cornerRadius = CornerRadius(8.dp.toPx()),
                        alpha = motion.alpha.value,
                        style = Stroke(
                            width = RING_WIDTH.toPx(),
                            // Dashes grow into the gaps until the line is solid.
                            pathEffect = if (solid >= 1f) null
                            else PathEffect.dashPathEffect(floatArrayOf(dash + space * solid, space * (1 - solid))),
                        ),
                    )
                }
            }
        }
        boxes.forEachIndexed { i, r ->
            if (!ringed[i]) return@forEachIndexed
            // Where the ring is, carrying its state for tests; it takes no input.
            Box(
                Modifier
                    .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                    .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    .testTag(TRANSLATE_RING_TAG + i)
                    .semantics { set(RingStateKey, rings[i]) }
            )
            val motion = motions[i]
            // Gone once faded out: a finished page shows no numbers. Read apart from the ring scope, so the fade does not recompose it.
            if (!rings[i].badged && faded[i].value) return@forEachIndexed
            val corner = with(density) { IntOffset((r.right + 8.dp.toPx() - BADGE_SIZE.toPx()).roundToInt(), (r.top - 10.dp.toPx()).roundToInt()) }
            BubbleBadge(
                number = i + 1,
                state = badges[i],
                modifier = Modifier
                    .offset { corner }
                    .testTag(TRANSLATE_BADGE_TAG + i)
                    .graphicsLayer {
                        val s = motion.pop.value
                        scaleX = s
                        scaleY = s
                        alpha = if (s <= 0f) 0f else motion.badge.value
                    },
            )
        }
    }
}

@Composable
private fun BubbleBadge(number: Int, state: BadgeState, modifier: Modifier) {
    Box(modifier.size(BADGE_SIZE).background(Lemon, CircleShape), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = state,
            transitionSpec = { fadeIn(tween(BADGE_SWAP_MILLIS)) togetherWith fadeOut(tween(BADGE_SWAP_MILLIS)) },
            contentAlignment = Alignment.Center,
            label = "translateBadge",
        ) { shown ->
            when (shown) {
                BadgeState.Waiting -> Text(
                    "$number",
                    style = TextStyle(color = OnLemon, fontSize = 10.sp, fontWeight = FontWeight.Bold, lineHeight = 10.sp),
                )

                BadgeState.Working -> CircularProgressIndicator(color = OnLemon, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
                BadgeState.Done -> Icon(Icons.Default.Check, contentDescription = null, tint = OnLemon, modifier = Modifier.size(12.dp))
            }
        }
    }
}

/**
 * Draws the lettered page ([painter]) over the original, as the mockup's wipe: in each bubble the
 * original clips away bottom-up while fading out, 350 ms with CSS `ease`, staggered 120 ms.
 * Without [animate] it covers the page at once. [only] set: just those bubbles wipe (the rest
 * are the same on both pages), null: all of them. [onLanded] gets each bubble as its wipe ends.
 * Once every bubble is done it keeps drawing the
 * whole lettered page and calls [onCovered], so the page underneath can switch without showing.
 */
@Composable
private fun RevealRendered(
    painter: Painter,
    done: PageStage.Done,
    animate: Boolean,
    only: Set<Int>?,
    onLanded: (Int) -> Unit,
    onCovered: () -> Unit,
    modifier: Modifier,
) {
    val bubbles = done.result.bubbles
    val wipes = remember(done) { bubbles.map { Animatable(0f) } }
    var covered by remember(done) { mutableStateOf(!animate) }
    LaunchedEffect(done) {
        if (animate) {
            bubbles.indices.filter { only == null || it in only }.mapIndexed { order, i ->
                launch {
                    delay(order * STAGGER_MILLIS)
                    wipes[i].animateTo(1f, tween(REVEAL_MILLIS, easing = CssEase))
                    onLanded(i)
                }
            }.joinAll()
        }
        covered = true
        onCovered()
    }
    Canvas(modifier.testTag(TRANSLATE_REVEAL_TAG)) {
        val w = done.result.width
        val h = done.result.height
        val fit = fitRect(w, h, size)
        fun drawPage(alpha: Float) = translate(fit.left, fit.top) { with(painter) { draw(fit.size, alpha = alpha) } }
        if (covered) {
            drawPage(1f)
            return@Canvas
        }
        bubbles.forEachIndexed { i, bubble ->
            val p = wipes[i].value
            if (p <= 0f) return@forEachIndexed
            val r = bubble.area().toScreen(fit, w, h)
            // The original's remaining top part fades out; the uncovered bottom part is fully lettered.
            val edge = r.bottom - r.height * p
            clipRect(r.left, r.top, r.right, edge) { drawPage(p) }
            clipRect(r.left, edge, r.right, r.bottom) { drawPage(1f) }
        }
    }
}

/** The original page over everything in the page's [fitRect]; taps pass through it. */
@Composable
private fun OriginalLayer(painter: Painter, done: PageStage.Done, colorFilter: ColorFilter?, alpha: () -> Float, modifier: Modifier) {
    Canvas(modifier.testTag(TRANSLATE_ORIGINAL_TAG)) {
        val fit = fitRect(done.result.width, done.result.height, size)
        translate(fit.left, fit.top) { with(painter) { draw(fit.size, alpha = alpha(), colorFilter = colorFilter) } }
    }
}

/** "Original" at the top centre of the page's [fitRect] while it is peeked at, in the Compare pill style. */
@Composable
private fun PeekPill(done: PageStage.Done, alpha: () -> Float, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val fit = fitRect(done.result.width, done.result.height, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        if (fit.width <= 0f) return@BoxWithConstraints
        val density = LocalDensity.current
        Box(
            Modifier
                .offset { IntOffset(fit.left.roundToInt(), fit.top.roundToInt()) }
                .size(with(density) { fit.width.toDp() }, with(density) { fit.height.toDp() })
                .padding(8.dp)
                .graphicsLayer { this.alpha = alpha() },
        ) {
            ComparePill("Original", Modifier.align(Alignment.TopCenter).testTag(TRANSLATE_PEEK_PILL_TAG))
        }
    }
}

/**
 * Compare: the original left of the divider at [fraction] of the page's [fitRect] width, the
 * lettered page right of it. Only the round handle takes drags; the rest of the page pans and
 * zooms as before.
 */
@Composable
private fun CompareLayer(painter: Painter, done: PageStage.Done, colorFilter: ColorFilter?, fraction: () -> Float?, onMove: (Float) -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val result = done.result
        val fit = fitRect(result.width, result.height, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        if (fit.width <= 0f) return@BoxWithConstraints
        fun dividerX() = fit.left + fit.width * (fraction() ?: 1f)
        Canvas(Modifier.matchParentSize()) {
            val x = dividerX()
            clipRect(fit.left, fit.top, x, fit.bottom) {
                translate(fit.left, fit.top) { with(painter) { draw(fit.size, colorFilter = colorFilter) } }
            }
            val line = COMPARE_LINE.toPx()
            val outline = COMPARE_OUTLINE.toPx()
            drawRect(Color.Black, Offset(x - line / 2 - outline, fit.top), Size(line + outline * 2, fit.height))
            drawRect(Color.White, Offset(x - line / 2, fit.top), Size(line, fit.height))
        }
        val handle = with(LocalDensity.current) { COMPARE_HANDLE.toPx() }
        // Where the drag has the divider; read only while dragging.
        val dragX = remember { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .offset { IntOffset((dividerX() - handle / 2).roundToInt(), (fit.center.y - handle / 2).roundToInt()) }
                .size(COMPARE_HANDLE)
                .testTag(TRANSLATE_COMPARE_HANDLE_TAG)
                .draggable(
                    state = rememberDraggableState { delta ->
                        dragX.floatValue += delta
                        onMove(((dragX.floatValue - fit.left) / fit.width).coerceIn(0f, 1f))
                    },
                    orientation = Orientation.Horizontal,
                    startDragImmediately = true,
                    onDragStarted = { dragX.floatValue = dividerX() },
                )
                .background(Color.White, CircleShape)
                .border(COMPARE_OUTLINE, Color.Black, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.SwapHoriz, contentDescription = "Drag to compare", tint = Color.Black, modifier = Modifier.size(16.dp))
        }
        val density = LocalDensity.current
        Box(
            Modifier
                .offset { IntOffset(fit.left.roundToInt(), fit.top.roundToInt()) }
                .size(with(density) { fit.width.toDp() }, with(density) { fit.height.toDp() })
                .padding(8.dp)
        ) {
            ComparePill("Original", Modifier.align(Alignment.TopStart))
            ComparePill("Translated", Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
private fun ComparePill(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

private fun Bubble.area(): PageBox = balloon ?: text

/**
 * The bubbles whose lettering differs between [old] and [new], when [new] is [old] with some
 * bubbles edited or retranslated; null (all of them) for another target or another reading.
 */
internal fun changedBubbles(old: PageStage.Done?, new: PageStage.Done): Set<Int>? {
    val before = old?.result ?: return null
    val after = new.result
    if (before.targetLang != after.targetLang || before.bubbles.size != after.bubbles.size) return null
    return after.bubbles.indices.filterTo(mutableSetOf()) { before.bubbles[it].lettering != after.bubbles[it].lettering }
}

/**
 * A tap target over each bubble of [done] (its balloon, else its text box), with "Bubble N: text"
 * semantics. Only a short primary tap counts: a long press stays the reader's (its page menu), and
 * a drag goes on to scroll or turn the page. [onHover] gets the bubble the mouse enters, null as it leaves.
 */
@Composable
private fun BubbleTargets(done: PageStage.Done, onTap: (Int) -> Unit, onHover: ((Int?) -> Unit)?, modifier: Modifier) {
    val result = done.result
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnHover by rememberUpdatedState(onHover)
    BoxWithConstraints(modifier.testTag(TRANSLATE_BUBBLES_TAG)) {
        val fit = fitRect(result.width, result.height, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        val density = LocalDensity.current
        result.bubbles.forEachIndexed { i, bubble ->
            val r = bubble.area().toScreen(fit, result.width, result.height)
            if (!bubble.hasTarget(r)) return@forEachIndexed
            val label = "Bubble ${i + 1}: ${bubble.lettering}"
            val hover = key(i) { rememberHoverReport { on -> currentOnHover?.invoke(if (on) i else null) } }
            Box(
                Modifier
                    .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                    .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    .testTag(BUBBLE_TARGET_TAG + i)
                    .semantics {
                        contentDescription = label
                        role = Role.Button
                        onClick { currentOnTap(i); true }
                    }
                    .pointerInput(i) { detectBubbleTap { currentOnTap(i) } }
                    .hoverable(hover)
            )
        }
    }
}

/**
 * Whether [this] bubble, drawn at [screen], gets a tap target and a ring: it has text, some size,
 * and its text was not left as art ([Bubble.keepOriginal]).
 */
internal fun Bubble.hasTarget(screen: Rect): Boolean = isLettered && screen.width > 0f && screen.height > 0f

/** Has text and was not left as art: it gets a ring, a tap target and a panel row. */
internal val Bubble.isLettered: Boolean get() = !keepOriginal && !(source.isBlank() && lettering.isBlank())

/**
 * An interaction source for `hoverable` that reports the mouse entering (true) and leaving (false).
 * Leaving the composition while hovered reports false too, so a hover never sticks.
 */
@Composable
internal fun rememberHoverReport(onHover: (Boolean) -> Unit): MutableInteractionSource {
    val source = remember { MutableInteractionSource() }
    val current by rememberUpdatedState(onHover)
    LaunchedEffect(source) {
        var on = false
        try {
            source.interactions.collect {
                when (it) {
                    is HoverInteraction.Enter -> {
                        on = true
                        current(true)
                    }

                    is HoverInteraction.Exit -> {
                        on = false
                        current(false)
                    }
                }
            }
        } finally {
            if (on) current(false)
        }
    }
    return source
}

private suspend fun PointerInputScope.detectBubbleTap(onTap: () -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
    if (up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
    // Consumed, so the reader's own tap handling (bars, page turns) skips this tap.
    up.consume()
    onTap()
}

/** Where an image of [imageWidth] x [imageHeight] lands in [container] with `ContentScale.Fit`. */
internal fun fitRect(imageWidth: Int, imageHeight: Int, container: Size): Rect {
    if (imageWidth <= 0 || imageHeight <= 0 || container.width <= 0f || container.height <= 0f) return Rect.Zero
    val scale = min(container.width / imageWidth, container.height / imageHeight)
    val w = imageWidth * scale
    val h = imageHeight * scale
    val left = (container.width - w) / 2
    val top = (container.height - h) / 2
    return Rect(left, top, left + w, top + h)
}

/** This image-pixel box in screen space, given the image's [fit] rect. */
internal fun PageBox.toScreen(fit: Rect, imageWidth: Int, imageHeight: Int): Rect {
    if (imageWidth <= 0 || imageHeight <= 0) return Rect.Zero
    val sx = fit.width / imageWidth
    val sy = fit.height / imageHeight
    return Rect(fit.left + left * sx, fit.top + top * sy, fit.left + right * sx, fit.top + bottom * sy)
}
