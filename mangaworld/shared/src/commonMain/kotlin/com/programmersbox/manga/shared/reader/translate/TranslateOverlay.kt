package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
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

// Motion from the approved mockup.
private const val SWEEP_MILLIS = 1500
private const val POP_MILLIS = 350
private const val REVEAL_MILLIS = 350
private const val STAGGER_MILLIS = 120L
private const val SOLID_MILLIS = 250
private const val BADGE_SWAP_MILLIS = 150
private val BADGE_SIZE = 18.dp
private val Amber = Color(0xFFE0A800)
private val CssEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** CSS `ease`, the mockup's wipe timing. */
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

/** The reader's translation for its pages; null (the default) leaves pages exactly as they were. */
internal class PageTranslationHost(val translation: ReaderTranslation, val zoomed: () -> Boolean)

internal val LocalPageTranslation = staticCompositionLocalOf<PageTranslationHost?> { null }

/** Decodes the lettered page (a local file) through Kamel, so the reader's Kamel loader later hits its memory cache. */
internal val kamelRenderedPainter: @Composable (String) -> Painter? = { url ->
    (asyncPainterResource(url) as? Resource.Success)?.value
}

/**
 * A reader page with translation. [content] gets the URL to load and a callback to report that
 * URL as shown. While translation is off nothing here touches [translation] beyond its on/off
 * state, and nothing takes taps.
 *
 * A finished page keeps the original in [content] until [renderedPainter] has decoded the
 * lettered page. The overlay then draws the lettered page over the original (wiping each bubble,
 * or all at once for a page that was already done or when zoomed in), and only then is [content]
 * switched. The overlay stays until [content] reports the lettered page shown, so the loader's
 * skeleton or fade-in is never seen.
 */
@Composable
internal fun TranslatedPage(
    url: String,
    translation: ReaderTranslation?,
    zoomed: () -> Boolean,
    modifier: Modifier = Modifier,
    renderedPainter: @Composable (String) -> Painter? = kamelRenderedPainter,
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
        val relettering = stage is PageStage.DownloadingPack || stage is PageStage.Translating || stage == PageStage.Lettering
        val held = lettered?.takeIf { enabled && (relettering || (done != null && it != renderedUrl)) }
        val shown = when {
            renderedUrl != null && swapped -> renderedUrl
            held != null -> held
            else -> url
        }
        SideEffect {
            // Read again from scratch (new From, retry): the old lettering is gone, not held.
            if (!enabled || stage == null || stage == PageStage.Finding || stage is PageStage.Found) lettered = null
            else if (renderedUrl != null && swapped) lettered = renderedUrl
        }
        // One call site for content, so turning translation on or off never recreates the image loader.
        content(shown) { if (shown == renderedUrl) contentShowsRendered = true }
        if (enabled) {
            TranslateOverlay(url, stage, Modifier.matchParentSize())
            if (done != null && renderedUrl != null && !contentShowsRendered) {
                renderedPainter(renderedUrl)?.let { painter ->
                    RevealRendered(
                        painter = painter,
                        done = done,
                        animate = (!doneWhenShown || held != null) && !zoomed(),
                        onCovered = { swapped = true },
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
    }
}

/** Scan sweep and bubble outlines while the page is worked on. */
@Composable
private fun TranslateOverlay(url: String, stage: PageStage?, modifier: Modifier) {
    // Lettering keeps the outlines of the bubbles it found, all translated.
    val last = remember(url) { arrayOfNulls<BubbleProgress>(1) }
    val outlines = when (stage) {
        is PageStage.Found -> BubbleProgress(stage.bubbles, stage.width, stage.height, done = null)
        // The pack downloads between Found and Translating: keep the found outlines meanwhile.
        is PageStage.DownloadingPack -> last[0]
        is PageStage.Translating -> BubbleProgress(stage.bubbles, stage.width, stage.height, stage.done)
        PageStage.Lettering -> last[0]?.let { it.copy(done = it.bubbles.size) }
        else -> null
    }
    if (outlines != null) last[0] = outlines
    when {
        stage == PageStage.Finding -> ScanSweep(modifier)
        outlines != null -> BubbleOutlines(outlines, modifier)
    }
}

/** The found bubbles and how many of them are translated; [done] is null before translation starts. */
private data class BubbleProgress(val bubbles: List<Bubble>, val width: Int, val height: Int, val done: Int?)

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
 * Outline and badge per bubble, popping in one after another. The outline is dashed until its
 * bubble is translated, then solid; the badge goes number -> spinner -> check. Nothing covers the text.
 */
@Composable
private fun BubbleOutlines(outlines: BubbleProgress, modifier: Modifier) {
    val bubbles = outlines.bubbles
    // 0 = not shown yet. Keyed on the bubbles, so progress updates don't pop them again.
    val scales = remember(bubbles) { bubbles.map { Animatable(0f) } }
    LaunchedEffect(bubbles) {
        scales.forEachIndexed { i, scale ->
            launch {
                delay(i * STAGGER_MILLIS)
                scale.snapTo(.9f)
                scale.animateTo(1f, keyframes {
                    durationMillis = POP_MILLIS
                    .9f at 0 using LinearEasing
                    1.06f at (POP_MILLIS * .6f).toInt() using CssEaseInOut
                    1f at POP_MILLIS
                })
            }
        }
    }
    val states = bubbles.indices.map { badgeState(it, outlines.done) }
    // 0 = dashed, 1 = solid
    val solids = states.map { state ->
        animateFloatAsState(if (state == BadgeState.Done) 1f else 0f, tween(SOLID_MILLIS), label = "translateOutlineSolid")
    }
    BoxWithConstraints(modifier.testTag(TRANSLATE_OUTLINES_TAG)) {
        val fit = fitRect(outlines.width, outlines.height, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        val density = LocalDensity.current
        val gap = with(density) { 3.dp.toPx() }
        val boxes = bubbles.map { it.area().toScreen(fit, outlines.width, outlines.height).inflate(gap) }
        Canvas(Modifier.matchParentSize()) {
            val dash = 6.dp.toPx()
            val space = 4.dp.toPx()
            boxes.forEachIndexed { i, r ->
                val s = scales[i].value
                if (s <= 0f) return@forEachIndexed
                val solid = solids[i].value
                scale(s, pivot = r.center) {
                    drawRoundRect(
                        color = Amber,
                        topLeft = r.topLeft,
                        size = r.size,
                        cornerRadius = CornerRadius(8.dp.toPx()),
                        style = Stroke(
                            width = 2.dp.toPx(),
                            // Dashes grow into the gaps until the line is solid.
                            pathEffect = if (solid >= 1f) null
                            else PathEffect.dashPathEffect(floatArrayOf(dash + space * solid, space * (1 - solid))),
                        ),
                    )
                }
            }
        }
        boxes.forEachIndexed { i, r ->
            val corner = with(density) { IntOffset((r.right + 8.dp.toPx() - BADGE_SIZE.toPx()).roundToInt(), (r.top - 10.dp.toPx()).roundToInt()) }
            BubbleBadge(
                number = i + 1,
                state = states[i],
                modifier = Modifier
                    .offset { corner }
                    .graphicsLayer {
                        val s = scales[i].value
                        scaleX = s
                        scaleY = s
                        alpha = if (s <= 0f) 0f else 1f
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
 * Without [animate] it covers the page at once. Once every bubble is done it keeps drawing the
 * whole lettered page and calls [onCovered], so the page underneath can switch without showing.
 */
@Composable
private fun RevealRendered(
    painter: Painter,
    done: PageStage.Done,
    animate: Boolean,
    onCovered: () -> Unit,
    modifier: Modifier,
) {
    val bubbles = done.result.bubbles
    val wipes = remember(done) { bubbles.map { Animatable(0f) } }
    var covered by remember(done) { mutableStateOf(!animate) }
    LaunchedEffect(done) {
        if (animate) {
            wipes.mapIndexed { i, wipe ->
                launch {
                    delay(i * STAGGER_MILLIS)
                    wipe.animateTo(1f, tween(REVEAL_MILLIS, easing = CssEase))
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

private fun Bubble.area(): PageBox = balloon ?: text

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
