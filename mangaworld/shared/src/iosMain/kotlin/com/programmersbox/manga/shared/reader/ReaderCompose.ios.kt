package com.programmersbox.manga.shared.reader

import com.programmersbox.sharedcomponents.components.rememberSystemBarsState

@androidx.compose.runtime.Composable
actual fun insetsController(defaultValue: Boolean): androidx.compose.runtime.MutableState<Boolean> =
    rememberSystemBarsState(defaultValue)

internal actual fun androidx.compose.ui.Modifier.trackpadZoom(zoomState: net.engawapg.lib.zoomable.ZoomState): androidx.compose.ui.Modifier = this
