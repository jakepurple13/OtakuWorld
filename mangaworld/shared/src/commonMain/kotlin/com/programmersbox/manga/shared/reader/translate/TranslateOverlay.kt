package com.programmersbox.manga.shared.reader.translate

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import io.kamel.core.Resource
import io.kamel.image.asyncPainterResource
import io.ktor.client.request.header
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import com.programmersbox.manga.pagetranslate.model.Box as PageBox

internal const val TRANSLATE_SWEEP_TAG = "translateSweep"
internal const val TRANSLATE_OUTLINES_TAG = "translateOutlines"

// Motion from the approved mockup.
private const val SWEEP_MILLIS = 1500
private const val POP_MILLIS = 350
private const val REVEAL_MILLIS = 350
private const val STAGGER_MILLIS = 120L

/** How long to wait for the original image before giving up on the reveal and just swapping. */
private const val REVEAL_IMAGE_WAIT_MILLIS = 150L
private val Amber = Color(0xFFE0A800)
private val CssEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** The reader's translation for its pages; null (the default) leaves pages exactly as they were. */
internal class PageTranslationHost(val translation: ReaderTranslation, val zoomed: () -> Boolean)

internal val LocalPageTranslation = staticCompositionLocalOf<PageTranslationHost?> { null }

/**
 * A reader page with translation. [content] gets the URL to load: the original, or the lettered
 * page once it is done and translation is on. While it is off nothing here touches [translation]
 * beyond its on/off state, and nothing takes taps.
 */
@Composable
internal fun TranslatedPage(
    url: String,
    translation: ReaderTranslation?,
    headers: Map<String, String>,
    zoomed: () -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(String) -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val enabled = translation?.enabled?.collectAsState()?.value == true
        // One call site for content, so turning translation on or off never recreates the image loader.
        val stage = if (translation != null && enabled) translation.pageState(url).collectAsState().value else null
        val shown = if (translation != null && enabled) remember(stage) { translation.displayUrl(url) } else url
        content(shown)
        if (enabled) TranslateOverlay(url, stage, headers, zoomed, Modifier.matchParentSize())
    }
}

@Composable
private fun TranslateOverlay(
    url: String,
    stage: PageStage?,
    headers: Map<String, String>,
    zoomed: () -> Boolean,
    modifier: Modifier,
) {
    // Lettering keeps the outlines of the bubbles it found.
    val lastFound = remember(url) { arrayOfNulls<PageStage.Found>(1) }
    if (stage is PageStage.Found) lastFound[0] = stage
    // A page that was already done when shown just shows; the reveal is for pages finishing now.
    val doneWhenShown = remember(url) { stage is PageStage.Done }
    var revealed by remember(url) { mutableStateOf(doneWhenShown) }

    when (stage) {
        PageStage.Finding -> ScanSweep(modifier)
        is PageStage.Found -> BubbleOutlines(stage, modifier)
        PageStage.Lettering -> lastFound[0]?.let { BubbleOutlines(it, modifier) }
        is PageStage.Done -> if (!revealed) {
            RevealOriginal(url, headers, stage, zoomed, onFinished = { revealed = true }, modifier)
        }

        else -> Unit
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

/** Dashed outline and number badge per bubble, popping in one after another. */
@Composable
private fun BubbleOutlines(found: PageStage.Found, modifier: Modifier) {
    // 0 = not shown yet
    val scales = remember(found) { found.bubbles.map { Animatable(0f) } }
    LaunchedEffect(found) {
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
    val textMeasurer = rememberTextMeasurer()
    val badgeStyle = TextStyle(color = OnLemon, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    Canvas(modifier.testTag(TRANSLATE_OUTLINES_TAG)) {
        val fit = fitRect(found.width, found.height, size)
        val gap = 3.dp.toPx()
        val badge = 9.dp.toPx()
        found.bubbles.forEachIndexed { i, bubble ->
            val s = scales[i].value
            if (s <= 0f) return@forEachIndexed
            val r = bubble.area().toScreen(fit, found.width, found.height).inflate(gap)
            scale(s, pivot = r.center) {
                drawRoundRect(
                    color = Amber,
                    topLeft = r.topLeft,
                    size = r.size,
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                    ),
                )
                val center = Offset(r.right + 8.dp.toPx() - badge, r.top - 10.dp.toPx() + badge)
                drawCircle(Lemon, radius = badge, center = center)
                val number = textMeasurer.measure("${i + 1}", badgeStyle)
                drawText(
                    number,
                    topLeft = center - Offset(number.size.width / 2f, number.size.height / 2f),
                )
            }
        }
    }
}

/**
 * Underneath, the lettered page is already showing. This draws the original over it and wipes
 * each bubble's box away top to bottom, staggered, then calls [onFinished] so the overlay leaves.
 * Zoomed in, or if the original isn't decoded right away, it skips straight to the lettered page.
 */
@Composable
private fun RevealOriginal(
    url: String,
    headers: Map<String, String>,
    done: PageStage.Done,
    zoomed: () -> Boolean,
    onFinished: () -> Unit,
    modifier: Modifier,
) {
    val resource = asyncPainterResource(url) {
        requestBuilder { headers.forEach { (k, v) -> header(k, v) } }
    }
    val latest by rememberUpdatedState(resource)
    val bubbles = done.result.bubbles
    val wipes = remember(done) { bubbles.map { Animatable(0f) } }
    LaunchedEffect(done) {
        if (zoomed()) return@LaunchedEffect onFinished()
        withTimeoutOrNull(REVEAL_IMAGE_WAIT_MILLIS) { snapshotFlow { latest }.first { it !is Resource.Loading } }
        if (latest !is Resource.Success) return@LaunchedEffect onFinished()
        wipes.mapIndexed { i, wipe ->
            launch {
                delay(i * STAGGER_MILLIS)
                wipe.animateTo(1f, tween(REVEAL_MILLIS))
            }
        }.joinAll()
        onFinished()
    }
    // Drawn as soon as it is decoded, so the lettered page underneath never flashes first.
    val painter = (resource as? Resource.Success)?.value ?: return
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        if (zoomed()) return@Canvas
        val w = done.result.width
        val h = done.result.height
        val fit = fitRect(w, h, size)
        translate(fit.left, fit.top) { with(painter) { draw(fit.size) } }
        bubbles.forEachIndexed { i, bubble ->
            val r = bubble.area().toScreen(fit, w, h)
            drawRect(
                color = Color.Black,
                topLeft = r.topLeft,
                size = Size(r.width, r.height * wipes[i].value),
                blendMode = BlendMode.Clear,
            )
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
