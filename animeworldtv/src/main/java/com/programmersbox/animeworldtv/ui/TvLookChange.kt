package com.programmersbox.animeworldtv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.ColorSweepHost
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalColorSweep
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.onboardingReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject

/** How long a sweep waits for a panel to slide away, which is quicker unless the user opens another one. */
private const val PANEL_PATIENCE_MILLIS = 1_000L

/**
 * Lets a new look sweep over [content]. It has to begin where the window does, because [LocalColorSweep] takes root
 * coordinates.
 *
 * @param canSweep false while a video is on the screen. Its surface can't be in the picture of the old look.
 */
@Composable
internal fun LookSweepHost(canSweep: () -> Boolean, content: @Composable () -> Unit) {
    val currentCanSweep by rememberUpdatedState(canSweep)
    ColorSweepHost { sweepFrom ->
        val sweep: (Offset, () -> Unit) -> Unit = remember(sweepFrom) {
            { from, apply -> if (currentCanSweep()) sweepFrom(from, apply) else apply() }
        }
        CompositionLocalProvider(LocalColorSweep provides sweep, content = content)
    }
}

/**
 * Changes the look with a sweep from the middle of the item that has focus, and tells the user when it wasn't stored. Make
 * the new look from [TvAppearance.look].
 *
 * One that is picked in a panel sweeps once that has slid away, from the item that has focus then. Otherwise the picture of
 * the old look would show the panel in the middle of its way.
 */
@Composable
internal fun rememberLookChange(): (TvLook) -> Unit {
    val appearance = koinInject<TvAppearance>()
    val tracker = LocalTvFocusTracker.current
    val scope = rememberCoroutineScope()
    val save = rememberSave()
    val sweepFrom = LocalColorSweep.current.takeUnless { onboardingReducedMotion() }
    return remember(appearance, tracker, scope, save, sweepFrom) {
        fun sweep(hasPanel: Boolean): ((Offset, () -> Unit) -> Unit)? = if (sweepFrom == null) null else { from, apply ->
            // Starts at once, or a page that goes now would never apply it
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val isPanelGone = try {
                    withTimeoutOrNull(PANEL_PATIENCE_MILLIS) { snapshotFlow { tracker.shownPanels }.first { it == 0 } } != null
                } catch (e: CancellationException) {
                    apply()
                    throw e
                }
                val origin = if (hasPanel) tracker.control?.middle() ?: from else from
                if (isPanelGone) sweepFrom(origin, apply) else apply()
            }
        }
        return@remember { look ->
            val hasPanel = tracker.shownPanels > 0
            save { appearance.change(look, tracker.control?.middle(), sweep(hasPanel)) }
        }
    }
}
