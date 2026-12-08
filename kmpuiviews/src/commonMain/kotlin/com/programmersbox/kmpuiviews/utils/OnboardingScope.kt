package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable

interface OnboardingScope {
    fun step(spec: OnboardingStepSpec, content: @Composable () -> Unit)

    val size: Int

    operator fun get(index: Int): OnboardingStepEntry
}
