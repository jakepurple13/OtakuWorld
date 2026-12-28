package com.programmersbox.animeworldtv.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.kmpalette.generatePalette
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val NoCover = Color(0xFF2A2733)

/** A cover image. Accessibility services skip it, because the title is always next to it. */
@Composable
fun TvCover(
    imageUrl: String,
    headers: Map<String, Any>,
    modifier: Modifier = Modifier,
    onImage: (ImageBitmap) -> Unit = {},
) {
    ImageLoaderChoice(
        imageUrl = imageUrl,
        name = "",
        headers = headers,
        placeHolder = { ColorPainter(NoCover) },
        contentScale = ContentScale.Crop,
        onImageSet = onImage,
        modifier = modifier
            .background(NoCover)
            .clearAndSetSemantics { },
    )
}

/**
 * Fills the page with a gradient made from the cover's colors. Plain when there is no cover or it doesn't load.
 *
 * @param image the cover, if it is loaded already
 */
@Composable
fun TvCoverBackground(
    imageUrl: String?,
    headers: Map<String, Any>,
    modifier: Modifier = Modifier,
    image: ImageBitmap? = null,
) {
    val plain = MaterialTheme.colorScheme.background
    var colors by remember { mutableStateOf<CoverColors?>(null) }
    var cover by remember(imageUrl, image) { mutableStateOf(image) }
    var failed by remember(imageUrl) { mutableStateOf(imageUrl.isNullOrBlank()) }
    LaunchedEffect(cover, failed) {
        // While a new cover loads the old colors stay, so moving between covers doesn't flash
        if (failed) colors = null
        cover?.let { colors = withContext(Dispatchers.Default) { it.coverColors() } }
    }

    val wash = animateColorAsState(colors?.wash ?: plain, tween(500), label = "wash")
    val glow = animateColorAsState(colors?.glow ?: plain, tween(500), label = "glow")
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(plain)
                drawRect(radial(wash.value, Offset(size.width * .55f, 0f), size.width * .6f))
                drawRect(radial(glow.value.copy(alpha = GLOW_ALPHA), Offset(size.width * .88f, size.height * .12f), size.width * .5f))
            }
    ) {
        if (image == null && !imageUrl.isNullOrBlank()) {
            // Only its colors are needed. It is this small so that the bitmap is too.
            ImageLoaderChoice(
                imageUrl = imageUrl,
                name = "",
                headers = headers,
                placeHolder = { ColorPainter(Color.Transparent) },
                error = {
                    LaunchedEffect(Unit) { failed = true }
                    ColorPainter(Color.Transparent)
                },
                contentScale = ContentScale.Crop,
                onImageSet = { cover = it },
                modifier = Modifier
                    .size(32.dp, 48.dp)
                    .alpha(0f)
                    .clearAndSetSemantics { },
            )
        }
    }
}

private fun radial(color: Color, center: Offset, radius: Float) =
    Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius)

/** Text reads on [wash], also where [glow], the brighter accent in the corner, is over it. */
internal data class CoverColors(val wash: Color, val glow: Color)

/** Slow, so call it off the main thread. Null when the bitmap can't be read. */
internal suspend fun ImageBitmap.coverColors(): CoverColors? = try {
    val bitmap = asAndroidBitmap()
    val palette = when (bitmap.config) {
        // The pixels of a hardware bitmap can't be read
        Bitmap.Config.HARDWARE -> bitmap.copy(Bitmap.Config.ARGB_8888, false).asImageBitmap()
        else -> this
    }.generatePalette()
    val dark = palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.dominantSwatch
    val bright = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.mutedSwatch ?: dark
    if (dark == null || bright == null) null else {
        val wash = Color(dark.rgb).darkenedUntil { it.luminance() <= MAX_LUMINANCE }
        CoverColors(
            wash = wash,
            glow = Color(bright.rgb).darkenedUntil { it.copy(alpha = GLOW_ALPHA).compositeOver(wash).luminance() <= MAX_LUMINANCE },
        )
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    // The image loader may recycle the bitmap at any time
    null
}

internal const val GLOW_ALPHA = .4f

/** The dimmed text in a row, which is a little lighter than the page, still has a contrast of 4.5 on this. */
private const val MAX_LUMINANCE = .05f

private inline fun Color.darkenedUntil(isDark: (Color) -> Boolean): Color {
    var color = this
    while (!isDark(color)) color = lerp(color, Color.Black, .1f)
    return color
}
