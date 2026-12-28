package com.programmersbox.novel.shared.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.programmersbox.sharedcomponents.components.rememberSystemBarsState

@Composable
actual fun insetsController(defaultValue: Boolean): MutableState<Boolean> = rememberSystemBarsState(defaultValue)

/**
 * On devices with a home button the top inset goes to 0 with the status bar, and iOS doesn't report the size of a
 * hidden bar. So this keeps the largest one seen at this window size.
 */
@Composable
internal actual fun barInsets(): WindowInsets {
    val system = WindowInsets.systemBars.asPaddingValues()
    var largestTop by remember(LocalWindowInfo.current.containerSize) { mutableStateOf(0.dp) }
    val top = maxOf(largestTop, system.calculateTopPadding())
    SideEffect { largestTop = top }
    return WindowInsets(top = top, bottom = system.calculateBottomPadding())
}
