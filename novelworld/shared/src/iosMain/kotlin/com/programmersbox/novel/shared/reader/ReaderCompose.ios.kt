package com.programmersbox.novel.shared.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import com.programmersbox.sharedcomponents.components.rememberSystemBarsState

@Composable
actual fun insetsController(defaultValue: Boolean): MutableState<Boolean> = rememberSystemBarsState(defaultValue)
