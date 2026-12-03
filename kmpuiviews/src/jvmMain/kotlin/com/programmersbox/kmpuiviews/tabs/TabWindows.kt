package com.programmersbox.kmpuiviews.tabs

import androidx.compose.ui.unit.dp

/** ⌘N: a new window showing a new tab page, cascaded from the last window. */
fun TabsController.openNewWindow(): WindowId {
    val from = windows.first { it.id == focusedWindow }.activeId.value
    val window = windowOf(open(NewTabRoute, TabOpenMode.NewWindow, from))
    val step = (windows.size - 2) * 30
    window.bounds.value = TabsController.DefaultWindowBounds.let { it.copy(x = it.x + step.dp, y = it.y + step.dp) }
    return window.id
}

/** Every open tab, in every window. Home counts. */
val TabsController.tabCount: Int get() = windows.sumOf { it.tabs.size }

/** Whether quitting should ask first: "Ask before quitting" is on and 3 or more tabs are open. */
fun shouldConfirmQuit(tabCount: Int, enabled: Boolean): Boolean = enabled && tabCount >= 3

/** Per-window UI state of [TabsController]'s windows. Entries for a closed window are dropped by [forget]. */
class TabWindowsUi {
    /**
     * Per window, true while something inside its content has focus. ⌘← / ⌘→ then wait for the content to refuse
     * them (a focused text field uses them to move the caret) instead of being taken at the window level.
     */
    val contentHasFocus = HashMap<WindowId, Boolean>()

    fun forget(window: WindowId) {
        contentHasFocus.remove(window)
    }
}
