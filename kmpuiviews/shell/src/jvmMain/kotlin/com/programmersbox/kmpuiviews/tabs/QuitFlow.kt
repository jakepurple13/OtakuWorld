package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.programmersbox.kmpuiviews.motion.QuitController

/** Where a quit request came from, for the quit log line. */
enum class QuitSource(val label: String) {
    WindowClose("last window close"),
    OsQuit("OS quit (⌘Q, Dock or app menu)"),
}

/**
 * The app's one way to quit, for every window. Browser-style: closing a window closes only its tabs, closing the last
 * one quits, and an OS quit quits. "Ask before quitting" counts the tabs of every window; cancelling keeps them all.
 *
 * @param isQuitting true while a system quit is asking every window to close (`NucleusApplicationScope.isQuitting`).
 */
class QuitFlow(
    private val controller: TabsController,
    private val quit: QuitController,
    private val confirmEnabled: () -> Boolean,
    private val isQuitting: () -> Boolean,
    private val log: (String) -> Unit = {},
) {
    /** True while the confirm-quit dialog is up. */
    var asking: Boolean by mutableStateOf(false)
        private set

    /** Bumped by every quit request while the dialog is up, so each one brings it back to the front. */
    var askAgain: Int by mutableIntStateOf(0)
        private set

    /** The focused window when the quit started. */
    private var quitWindow: WindowId? by mutableStateOf(null)

    /**
     * The window the quit motion plays in: the one focused when the quit started, so a focus change mid-quit can't
     * restart it elsewhere; the focused one if that window is gone.
     */
    val motionWindow: WindowId
        get() = quitWindow?.takeIf { id -> controller.windows.any { it.id == id } } ?: controller.focusedWindow

    fun requestQuit(source: QuitSource) {
        log("Quit requested from ${source.label}")
        when {
            // Already quitting: a second OS quit (⌘Q pressed again, two OS entrances) must not cut the motion short.
            source == QuitSource.OsQuit && quit.state != QuitController.State.Idle -> Unit
            asking -> askAgain++
            quit.state == QuitController.State.Idle && shouldConfirmQuit(controller.tabCount, confirmEnabled()) -> asking = true
            else -> startQuit()
        }
    }

    /** The OS asked the app to quit (⌘Q, Dock Quit, logout), through the [SystemQuitWindow]. */
    fun onSystemQuit() = requestQuit(QuitSource.OsQuit)

    /** A window's close: its title-bar close, ⌘⇧W, or × on a lone Home. */
    fun onWindowCloseRequest(window: WindowId) {
        when {
            // Mid quit motion: closing a window now would drop its tabs from the quit's save.
            quit.state != QuitController.State.Idle -> Unit
            // Defensive: Nucleus 3.0.1 sends a system quit to the SystemQuitWindow, not to a window's close. Should one
            // ever arrive here, it is the one OS quit, so no window closes on its own (its tabs would leave the
            // confirm's count and the saved session).
            isQuitting() -> if (!asking) requestQuit(QuitSource.OsQuit)
            controller.windows.size > 1 -> controller.closeWindow(window)
            else -> requestQuit(QuitSource.WindowClose)
        }
    }

    /** The confirm dialog's Quit. */
    fun confirm() {
        asking = false
        startQuit()
    }

    /** The confirm dialog's Cancel: every window and tab stays. */
    fun cancel() {
        asking = false
    }

    private fun startQuit() {
        if (quit.state == QuitController.State.Idle) quitWindow = controller.focusedWindow
        quit.requestQuit()
    }
}

/**
 * The window that hosts the app's dialogs (AnimeWorld's episode loading): the oldest one open. It changes only when that
 * window closes, so focusing another window never tears a dialog down mid-load.
 */
fun dialogHostWindow(windows: List<BrowserWindowState>): WindowId? = windows.minByOrNull { it.id.v }?.id
