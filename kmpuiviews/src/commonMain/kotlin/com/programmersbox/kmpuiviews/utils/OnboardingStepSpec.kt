package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/** Rotation/scale of the hero shape for a step; [Hidden] collapses it entirely. */
enum class HeroShape(val rotation: Float, val scale: Float) {
    Hidden(0f, 0f),
    Cookie(-14f, 1f),
    Diamond(45f, 1f),
    Arch(0f, 1f),
    Clover(22f, 1f),
    Bun(0f, 1f),
    Sunny(-30f, 1f),
    Flower(16f, 1f),
    Done(360f, 1.15f),
}

data class OnboardingStepSpec(
    val id: String,
    val title: String,
    val body: String,
    val icon: ImageVector,
    val shape: HeroShape,
    val summaryLabel: String? = null,
    val summary: (@Composable () -> String)? = null,
)

data class OnboardingStepEntry(
    val spec: OnboardingStepSpec,
    val content: @Composable () -> Unit,
)
