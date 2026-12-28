package com.programmersbox.manga.shared.reader

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

@androidx.compose.runtime.Composable
actual fun insetsController(defaultValue: Boolean): androidx.compose.runtime.MutableState<Boolean> =
    remember { mutableStateOf(defaultValue) }

internal actual fun androidx.compose.ui.Modifier.trackpadZoom(zoomState: net.engawapg.lib.zoomable.ZoomState): androidx.compose.ui.Modifier = this
