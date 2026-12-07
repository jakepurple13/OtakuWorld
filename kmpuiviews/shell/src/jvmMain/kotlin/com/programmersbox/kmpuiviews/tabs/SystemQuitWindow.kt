package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.NucleusApplicationScope
import dev.nucleusframework.window.tao.v2.rememberWindowStateWithBounds

/**
 * A window that is never shown, only there to hear the OS quit (⌘Q, Dock Quit, logout) and hand it to [onSystemQuit].
 *
 * Why it exists: Nucleus 3.0.1 binds every `TabWindows` window with `closesOnQuit = false` ("a system quit leaves the
 * window's tabs to the workspace"), and `TaoApplication.requestQuit` asks only windows with `closesOnQuit` to close.
 * With nothing to ask it exits at once, so there would be no confirm-quit and no quit motion. There is no public quit
 * hook. This window keeps the default `closesOnQuit = true`, so the quit asks it; it never closes on that request, which
 * cancels the system quit, and [onSystemQuit] runs the app's own quit instead (confirm, motion, full session save, then
 * `exitApplication`). Cancelling there keeps every window and tab.
 *
 * Hidden: never visible, not focusable, kept out of the Dock and taskbar, no content.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NucleusApplicationScope.SystemQuitWindow(onSystemQuit: () -> Unit) {
    val quit by rememberUpdatedState(onSystemQuit)
    DecoratedWindow(
        // Never closes itself: staying open is what cancels the system quit.
        onCloseRequest = { quit() },
        state = rememberWindowStateWithBounds(initialSize = DpSize(1.dp, 1.dp)),
        visible = false,
        title = "",
        resizable = false,
        minimizable = false,
        maximizable = false,
        focusable = false,
        undecorated = true,
        hiddenFromDock = true,
        transparent = true,
    ) {}
}
