package com.programmersbox.sharedcomponents.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import org.koin.compose.koinInject

@Composable
fun HideSystemBarsWhileOnScreen() {
    val changingSettingsRepository: ChangingSettingsRepository = koinInject()

    LifecycleResumeEffect(Unit) {
        changingSettingsRepository.showInsets.tryEmit(false)
        onPauseOrDispose { changingSettingsRepository.showInsets.tryEmit(true) }
    }
}

@Composable
fun HideNavBarWhileOnScreen() {
    val changingSettingsRepository: ChangingSettingsRepository = koinInject()

    LifecycleResumeEffect(Unit) {
        changingSettingsRepository.showNavBar.tryEmit(false)
        onPauseOrDispose { changingSettingsRepository.showNavBar.tryEmit(true) }
    }
}

/**
 * Like HideNavBarWhileOnScreen, but from STARTED instead of RESUMED. NavDisplay holds an entry at
 * STARTED until its transition settles, and the container transform draws in the shared-element
 * overlay above the nav bar. Waiting for RESUMED let the nav reappear over the screen when the
 * transform landed, then slide away. Hiding from STARTED slides it out as the transform begins.
 *
 * The screen that takes this one's place may start before this one stops, as when the activity is
 * replaced. The nav stays hidden then if that screen hides it too.
 */
@Composable
fun HideNavBarFromTransitionStart() {
    val changingSettingsRepository: ChangingSettingsRepository = koinInject()
    val screen = remember { Any() }
    LifecycleStartEffect(Unit) {
        changingSettingsRepository.navBarHiddenBy = screen
        changingSettingsRepository.showNavBar.tryEmit(false)
        onStopOrDispose {
            if (changingSettingsRepository.navBarHiddenBy === screen) changingSettingsRepository.showNavBar.tryEmit(true)
        }
    }
}
