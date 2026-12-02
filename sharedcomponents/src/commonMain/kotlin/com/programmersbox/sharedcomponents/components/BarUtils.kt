package com.programmersbox.sharedcomponents.components

import androidx.compose.runtime.Composable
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
 */
@Composable
fun HideNavBarFromTransitionStart() {
    val changingSettingsRepository: ChangingSettingsRepository = koinInject()
    LifecycleStartEffect(Unit) {
        changingSettingsRepository.showNavBar.tryEmit(false)
        onStopOrDispose { changingSettingsRepository.showNavBar.tryEmit(true) }
    }
}
