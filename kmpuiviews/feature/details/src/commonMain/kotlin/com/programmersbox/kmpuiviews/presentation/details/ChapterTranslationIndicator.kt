package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion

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
