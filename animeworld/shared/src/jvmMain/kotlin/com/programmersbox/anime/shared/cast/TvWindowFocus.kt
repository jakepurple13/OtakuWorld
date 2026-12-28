package com.programmersbox.anime.shared.cast

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo

/** Tells [tv] about the focus of the window that this is in. Shows nothing. */
@Composable
fun TvWindowFocus(tv: DesktopTv) {
    val window = remember { Any() }
    val isFocused = LocalWindowInfo.current.isWindowFocused
    DisposableEffect(tv, window, isFocused) {
        tv.windowFocus(window, isFocused)
        onDispose { tv.windowFocus(window, false) }
    }
}
