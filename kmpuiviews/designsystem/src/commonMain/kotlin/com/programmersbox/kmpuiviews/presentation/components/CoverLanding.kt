package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp

private const val STEP_MILLIS = 45
private const val COVER_MILLIS = 500
private const val LAST_SLOT = 11
private const val TOTAL_MILLIS = LAST_SLOT * STEP_MILLIS + COVER_MILLIS

/** Reaches the end early and passes it by a little, so each cover settles into place. */
private val LandingEasing = CubicBezierEasing(.2f, 1.15f, .35f, 1f)

/** While set, each [M3CoverCard] below lands in turn. Null when nothing is landing. */
val LocalCoverLanding = compositionLocalOf<CoverLanding?> { null }

/** One run of covers fading and scaling in, one after the other. The twelfth and every later cover land together. */
@Stable
class CoverLanding {
    private val elapsed = Animatable(0f)
    private var nextSlot = 0

    suspend fun run() {
        elapsed.animateTo(TOTAL_MILLIS.toFloat(), tween(TOTAL_MILLIS, easing = LinearEasing))
    }

    /** A grid composes its covers in order, so the order of these calls is the order on screen. */
    internal fun nextSlot(): Int = minOf(nextSlot++, LAST_SLOT)

    internal fun progress(slot: Int): Float = ((elapsed.value - slot * STEP_MILLIS) / COVER_MILLIS).coerceIn(0f, 1f)
}

@Composable
internal fun Modifier.coverLanding(): Modifier {
    val landing = LocalCoverLanding.current ?: return this
    val slot = remember(landing) { landing.nextSlot() }
    return graphicsLayer {
        val progress = landing.progress(slot)
        alpha = (progress * 2).coerceAtMost(1f)
        val scale = lerp(.7f, 1f, LandingEasing.transform(progress))
        scaleX = scale
        scaleY = scale
    }
}
