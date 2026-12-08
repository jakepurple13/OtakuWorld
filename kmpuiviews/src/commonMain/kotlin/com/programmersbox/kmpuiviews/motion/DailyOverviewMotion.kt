package com.programmersbox.kmpuiviews.motion

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween

/** Shared between the quick actions row and this screen's root, so the row grows into the screen. */
const val DailyOverviewSharedKey = "daily-overview"

// Container transform timing from the approved mockup: 480ms, emphasized decelerate.
@OptIn(ExperimentalSharedTransitionApi::class)
val dailyOverviewBoundsTransform = BoundsTransform { _, _ ->
    tween(durationMillis = 480, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
}
