package com.programmersbox.manga.shared.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay

internal const val DISSOLVE_STAGGER_MS = 40
internal const val DISSOLVE_MS = 360
private const val DIGIT_ROLL_MS = 260
private const val DIGIT_STAGGER_MS = 40

/** The digit of [this] at [place] (0 = ones), or null past its leading digit. */
internal fun Int.digitAt(place: Int): Int? {
    var n = this
    repeat(place) { n /= 10 }
    return if (n == 0 && place > 0) null else n % 10
}

/** Dissolve key of a whole manga, so it never clashes with a chapter folder key. */
internal fun mangaDissolveKey(folder: String) = "manga:$folder"

/**
 * What dissolves for [selection], in list order: a fully selected manga goes as one block
 * (by [mangaDissolveKey]), a partly selected one just its picked chapter rows.
 */
internal fun DownloadSelection.dissolveOrder(downloaded: Map<String, Map<String, List<DownloadedChapters>>>): Map<String, Int> {
    val keys = downloaded.flatMap { (folder, chapters) ->
        when (mangaState(chapters.keys)) {
            ToggleableState.On -> listOf(mangaDissolveKey(folder))
            ToggleableState.Indeterminate -> chapters.keys.filter { it in this }
            ToggleableState.Off -> emptyList()
        }
    }
    return keys.withIndex().associate { it.value to it.index }
}

/** When the last row of [this] dissolve order has finished. */
internal fun Map<String, Int>.dissolveEndMillis(): Long =
    (values.maxOrNull() ?: 0).toLong() * DISSOLVE_STAGGER_MS + DISSOLVE_MS

/**
 * A number whose changed digits roll like an odometer: up when it grows, down when it shrinks,
 * ones first. Read out as one number.
 */
@Composable
internal fun OdometerNumber(
    value: Int,
    style: TextStyle,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    val places = value.toString().length
    Row(modifier.clearAndSetSemantics { contentDescription = value.toString() }) {
        for (place in places - 1 downTo 0) {
            // Keyed by place so the ones digit stays the ones digit when the length changes
            key(place) {
                AnimatedContent(
                    targetState = value,
                    contentKey = { it.digitAt(place) },
                    transitionSpec = {
                        val up = targetState > initialState
                        val delay = place * DIGIT_STAGGER_MS
                        val slide = tween<IntOffset>(DIGIT_ROLL_MS, delay)
                        (slideInVertically(slide) { if (up) it else -it } + fadeIn(tween(DIGIT_ROLL_MS, delay)))
                            .togetherWith(slideOutVertically(slide) { if (up) -it else it } + fadeOut(tween(DIGIT_ROLL_MS / 2, delay)))
                            .using(SizeTransform(clip = true))
                    },
                    label = "odometer",
                ) { shown ->
                    Text(shown.digitAt(place)?.toString().orEmpty(), style = style, color = color)
                }
            }
        }
    }
}

/**
 * Blurs this row out, lifting and growing it a little as it fades, once [order] is set,
 * [DISSOLVE_STAGGER_MS] after the row before it. Blur needs Android 12+; older phones only fade.
 * It stays hidden afterwards, until [order] goes back to null.
 */
@Composable
internal fun Modifier.dissolve(order: Int?): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(order) {
        if (order == null) {
            progress.snapTo(0f)
        } else {
            delay(order.toLong() * DISSOLVE_STAGGER_MS)
            progress.animateTo(1f, tween(DISSOLVE_MS, easing = FastOutSlowInEasing))
        }
    }
    return graphicsLayer {
        val p = progress.value
        if (p == 0f) return@graphicsLayer
        val radius = 10.dp.toPx() * p
        renderEffect = if (radius > 0f) BlurEffect(radius, radius, TileMode.Decal) else null
        alpha = 1f - p
        scaleX = lerp(1f, 1.06f, p)
        scaleY = lerp(1f, 1.06f, p)
        translationY = -6.dp.toPx() * p
    }
}
