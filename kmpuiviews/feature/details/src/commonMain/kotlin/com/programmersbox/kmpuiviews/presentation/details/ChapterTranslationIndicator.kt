package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Animatable
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import kotlinx.coroutines.delay

internal const val CHAPTER_TRANSLATE_RING_TAG = "chapterTranslateRing"
internal const val CHAPTER_TRANSLATE_BADGE_TAG = "chapterTranslateBadge"

// Lemon marks everything chapter translation, on any palette
internal val TranslateLemon = Color(0xFFFFD93B)
internal val TranslateLemonInk = Color(0xFF1D1800)

// Lemon nearly vanishes on light rows; this amber keeps the ring at about 4.4:1 there
internal val TranslateAmber = Color(0xFF8A6A00)

/** The ring and spinner colour: lemon on a dark [surface], amber on a light one. */
internal fun translateArcColor(surface: Color): Color =
    if (surface.luminance() < 0.5f) TranslateLemon else TranslateAmber

// How long a finished ring stays full before it morphs into the badge
private const val FULL_RING_HOLD_MILLIS = 380L

/** The badge text: the target's primary subtag, "en-US" ⇒ "EN". */
internal fun ChapterTranslationUiState.Translated.code(): String =
    target.substringBefore('-').substringBefore('_').uppercase()

/** The row's line while a translation is under way; null keeps the upload date. */
internal fun ChapterTranslationUiState.statusLine(): String? = when (this) {
    ChapterTranslationUiState.None, is ChapterTranslationUiState.Translated -> null
    is ChapterTranslationUiState.Queued -> if (downloading) "Downloading…" else "Queued"
    is ChapterTranslationUiState.WaitingForWifi ->
        if (done > 0) "Waiting for Wi-Fi · $done / $total kept" else "Waiting for Wi-Fi"

    is ChapterTranslationUiState.Translating -> "Translating"
    is ChapterTranslationUiState.Failed -> "Failed · $message"
}

/**
 * The row's trailing status. [download] shows while there is no translation state; any other
 * state replaces it.
 */
@Composable
internal fun ChapterTrailingStatus(
    translation: ChapterTranslationUiState,
    modifier: Modifier = Modifier,
    download: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    var shown by remember { mutableStateOf(translation) }
    var holdingFull by remember { mutableStateOf(false) }
    LaunchedEffect(translation) {
        if (shown is ChapterTranslationUiState.Translating && translation is ChapterTranslationUiState.Translated && !reducedMotion) {
            holdingFull = true
            // A newer state cancels the hold; never leave the ring stuck full
            try {
                delay(FULL_RING_HOLD_MILLIS)
            } finally {
                holdingFull = false
            }
        }
        shown = translation
    }

    AnimatedContent(
        targetState = shown,
        contentKey = { it::class },
        contentAlignment = Alignment.CenterEnd,
        transitionSpec = {
            when {
                reducedMotion -> EnterTransition.None togetherWith ExitTransition.None
                targetState is ChapterTranslationUiState.Translated ->
                    scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(150)) togetherWith
                        scaleOut(targetScale = 0.3f) + fadeOut()

                else -> fadeIn() + scaleIn(initialScale = 0.7f) togetherWith fadeOut()
            } using SizeTransform(clip = false)
        },
        modifier = modifier,
    ) { state ->
        when (state) {
            ChapterTranslationUiState.None -> download()
            is ChapterTranslationUiState.Queued -> CircularProgressIndicator(
                color = translateArcColor(MaterialTheme.colorScheme.surface),
                trackColor = translateTrackColor(),
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp),
            )

            is ChapterTranslationUiState.Translating -> TranslatingRing(state, holdingFull)
            is ChapterTranslationUiState.WaitingForWifi -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    Icons.Default.WifiOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "Wi-Fi",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            is ChapterTranslationUiState.Translated -> {
                val code = state.code()
                Text(
                    code,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = TranslateLemonInk,
                    modifier = Modifier
                        .testTag(CHAPTER_TRANSLATE_BADGE_TAG)
                        .semantics { contentDescription = "Translated into $code" }
                        .background(TranslateLemon, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }

            is ChapterTranslationUiState.Failed -> Icon(
                Icons.Default.ErrorOutline,
                contentDescription = state.message,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun TranslatingRing(
    state: ChapterTranslationUiState.Translating,
    full: Boolean,
) {
    val fraction = when {
        full -> 1f
        state.total > 0 -> state.done.toFloat() / state.total
        else -> 0f
    }
    val progress by animateFloatAsState(fraction, label = "translateRing")
    val scale by animateFloatAsState(
        if (full) 1.18f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "translateRingFull"
    )
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (full) "Done" else "${state.done} / ${state.total}",
            style = MaterialTheme.typography.labelSmall,
            color = if (full && dark) TranslateLemon else MaterialTheme.colorScheme.onSurface,
        )
        CircularProgressIndicator(
            progress = { progress },
            color = translateArcColor(MaterialTheme.colorScheme.surface),
            trackColor = translateTrackColor(),
            strokeWidth = 2.5.dp,
            gapSize = 0.dp,
            modifier = Modifier
                .testTag(CHAPTER_TRANSLATE_RING_TAG)
                .size(22.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        )
    }
}

@Composable
private fun translateTrackColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) MaterialTheme.colorScheme.surfaceVariant
    else MaterialTheme.colorScheme.outlineVariant

/**
 * A lemon wash that fades from the row when its chapter finishes translating
 * (lemon 28 % ⇒ transparent). Transparent at rest and under reduced motion.
 */
@Composable
internal fun rememberTranslationFinishFlash(translation: ChapterTranslationUiState): Color {
    val reducedMotion = rememberReducedMotion()
    val flash = remember { Animatable(Color.Transparent) }
    var previous by remember { mutableStateOf(translation) }
    LaunchedEffect(translation) {
        val finished = previous !is ChapterTranslationUiState.Translated &&
            previous != ChapterTranslationUiState.None &&
            translation is ChapterTranslationUiState.Translated
        previous = translation
        if (finished && !reducedMotion) {
            flash.snapTo(TranslateLemon.copy(alpha = 0.28f))
            flash.animateTo(Color.Transparent, tween(900))
        }
    }
    return flash.value
}
