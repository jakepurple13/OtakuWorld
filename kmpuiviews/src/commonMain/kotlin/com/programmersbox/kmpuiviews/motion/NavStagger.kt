package com.programmersbox.kmpuiviews.motion

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
