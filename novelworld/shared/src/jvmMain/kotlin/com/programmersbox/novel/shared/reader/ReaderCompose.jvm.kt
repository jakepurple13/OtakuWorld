package com.programmersbox.novel.shared.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

@Composable
actual fun insetsController(defaultValue: Boolean): MutableState<Boolean> = remember { mutableStateOf(defaultValue) }

@Composable
internal actual fun barInsets(): WindowInsets = WindowInsets.systemBars
