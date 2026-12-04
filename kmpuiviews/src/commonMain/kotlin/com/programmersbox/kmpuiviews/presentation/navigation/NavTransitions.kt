package com.programmersbox.kmpuiviews.presentation.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import kotlinx.coroutines.flow.first

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/**
 * The push ([pop] false) or pop transform for this motion. [scope] is the spec lambda's receiver: the exit that holds the
 * leaving page is only reachable through it.
 */
fun NavMotion.contentTransform(
    scope: AnimatedContentTransitionScope<*>,
    motion: MotionScheme,
    axis: TabAxis,
    pop: Boolean,
): ContentTransform = when (this) {
    // The direction already comes from the tab ranks, so a pop does not mirror it again
    is NavMotion.Pager -> when (axis) {
        TabAxis.Horizontal -> slideInHorizontally(motion.defaultSpatialSpec()) { it * direction } togetherWith
                slideOutHorizontally(motion.defaultSpatialSpec()) { -it * direction }

        TabAxis.Vertical -> slideInVertically(motion.defaultSpatialSpec()) { it * direction } togetherWith
                slideOutVertically(motion.defaultSpatialSpec()) { -it * direction }
    }

    is NavMotion.Of -> kind.transform(scope, motion, pop)

    // Material shared-axis X: a short offset plus a crossfade instead of a full-width push
    NavMotion.Default -> if (pop) {
        (slideInHorizontally(motion.defaultSpatialSpec()) { -it / 3 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                (slideOutHorizontally(motion.defaultSpatialSpec()) { it / 3 } + fadeOut(motion.fastEffectsSpec()))
    } else {
        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 3 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                (slideOutHorizontally(motion.defaultSpatialSpec()) { -it / 3 } + fadeOut(motion.fastEffectsSpec()))
    }
}

/** The transform while the back gesture is held: the pop transform, except Default keeps its peek. */
fun NavMotion.predictiveTransform(
    scope: AnimatedContentTransitionScope<*>,
    motion: MotionScheme,
    axis: TabAxis,
): ContentTransform = when (this) {
    // While the back gesture is held the leaving page shrinks, so the gesture reads as a peek
    NavMotion.Default ->
        (slideInHorizontally(motion.defaultSpatialSpec()) { -it / 4 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                (scaleOut(motion.defaultSpatialSpec(), targetScale = 0.9f) + fadeOut(motion.defaultEffectsSpec()))

    else -> contentTransform(scope, motion, axis, pop = true)
}

private fun NavMotionKind.transform(
    scope: AnimatedContentTransitionScope<*>,
    motion: MotionScheme,
    pop: Boolean,
): ContentTransform = when (this) {
    NavMotionKind.CoverDive -> if (pop) {
        (scaleIn(initialScale = 0.94f) + fadeIn(initialAlpha = 0.5f)) togetherWith fadeOut(tween(200))
    } else {
        fadeIn(tween(160, delayMillis = 40)) togetherWith
                (scaleOut(motion.defaultSpatialSpec(), targetScale = 0.94f) + fadeOut(targetAlpha = 0.5f))
    }

    NavMotionKind.SheetRise -> if (pop) {
        (scaleIn(initialScale = 0.93f) + fadeIn(initialAlpha = 0.55f)) togetherWith
                slideOutVertically(tween(350, easing = EmphasizedAccelerate)) { it }
    } else {
        slideInVertically(tween(500, easing = EmphasizedDecelerate)) { it } togetherWith
                (scaleOut(tween(500), targetScale = 0.93f) + fadeOut(targetAlpha = 0.55f))
    }

    // The shared bounds carry the motion
    NavMotionKind.ContainerTransform -> if (pop) {
        EnterTransition.None togetherWith fadeOut(tween(220))
    } else {
        fadeIn(tween(220, delayMillis = 60)) togetherWith with(scope) { ExitTransition.KeepUntilTransitionsFinished }
    }

    NavMotionKind.SlideUp -> if (pop) {
        fadeIn(initialAlpha = 0.6f) togetherWith slideOutVertically(tween(300, easing = EmphasizedAccelerate)) { it }
    } else {
        slideInVertically(tween(450, easing = EmphasizedDecelerate)) { it } togetherWith fadeOut(targetAlpha = 0.6f)
    }
}

/**
 * Set by a screen to a `rememberSaveable` flag so [navStaggerIn] plays once per visit: coming back to the screen, or
 * peeking at it with predictive back, shows it as it was. Null plays on every arrival.
 */
val LocalNavStaggerPlayed: ProvidableCompositionLocal<MutableState<Boolean>?> = staticCompositionLocalOf { null }

/** Rises and fades in the [index]th block of a screen just after the screen arrives; a no-op outside navigation. */
@Composable
fun Modifier.navStaggerIn(index: Int): Modifier {
    val scope = LocalNavigationAnimatedScope.current ?: return this
    val played = LocalNavStaggerPlayed.current
    if (played?.value == true) return this
    if (played != null) {
        // Settles only after every enter animation on the transition has finished
        LaunchedEffect(scope) {
            snapshotFlow { scope.transition.currentState == EnterExitState.Visible }.first { it }
            played.value = true
        }
    }
    val delay = 130 + index * 40
    return with(scope) {
        this@navStaggerIn.animateEnterExit(
            enter = slideInVertically(tween(260, delayMillis = delay, easing = EmphasizedDecelerate)) { it / 4 } +
                    fadeIn(tween(260, delayMillis = delay)),
            exit = ExitTransition.None,
        )
    }
}
