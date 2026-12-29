package com.programmersbox.sharedcomponents.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import org.koin.compose.koinInject

/** Whether the status bar shows while this is on screen. Leaving the screen always brings it back. */
@Composable
fun rememberSystemBarsState(
    defaultValue: Boolean,
    repository: ChangingSettingsRepository = koinInject(),
): MutableState<Boolean> {
    val state = remember(defaultValue) { mutableStateOf(defaultValue) }
    DisposableEffect(state.value) {
        repository.showInsets.value = state.value
        onDispose { repository.showInsets.value = true }
    }
    return state
}
