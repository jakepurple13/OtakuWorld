package com.programmersbox.kmpuiviews.tabs

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.Screen

sealed interface TabShortcut {
    data object NewTab : TabShortcut
    data object CloseTab : TabShortcut
    data object ReopenClosed : TabShortcut

    /** Switch to the [n]th tab of the window, 1-based, 1..8. */
    data class SwitchTo(val n: Int) : TabShortcut
    data object LastTab : TabShortcut
    data object Next : TabShortcut
    data object Previous : TabShortcut
    data object Back : TabShortcut
    data object Forward : TabShortcut

    /** The browser "address bar": open or switch to the Search tab and focus its field. */
    data object FocusSearch : TabShortcut
    data object NewWindow : TabShortcut
    data object CloseWindow : TabShortcut

    /** Reloads the active tab's page (see [TabRefreshRegistry]). */
    data object Refresh : TabShortcut

    /** Cancels the active tab's reload, when its page can. */
    data object StopRefresh : TabShortcut
}

/**
 * Whether a window shows its tab chrome (strip, toolbar, "+") and takes tab shortcuts, given its active tab's current
 * page. Only onboarding hides them; readers, players and other immersive pages keep them.
 */
fun tabChromeVisible(activeKey: NavKey?): Boolean = activeKey != Screen.OnboardingScreen

/** [tabChromeVisible] for this window's active tab. */
val BrowserWindowState.chromeVisible: Boolean
    get() = tabChromeVisible(tabs.firstOrNull { it.id == activeId.value }?.current)

private val numberKeys = listOf(
    Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight,
)

/**
 * Maps a key press to a tab shortcut. Every shortcut needs a modifier except F5 (refresh) and Esc while
 * [canStopRefresh]; other bare keys (the reader's and player's shortcuts) always return null.
 *
 * - ⌘ (macOS) / Ctrl (others) + T, W, ⇧T, L, N, ⇧W, 1…8, 9 (last tab)
 * - ⌃Tab / ⌃⇧Tab and ⌃PageDown / ⌃PageUp on every OS, Ctrl+F4 closes on Windows/Linux
 * - ⌘[ / ⌘], ⌘← / ⌘→ on macOS, Alt+← / Alt+→ elsewhere; ⌘⇧] / ⌘⇧[ and ⌘⌥→ / ⌘⌥← switch tabs
 * - ⌘R / Ctrl+R and F5 refresh the page; Esc stops the reload while [canStopRefresh]
 *
 * ⌘← / ⌘→ are skipped while [textFieldFocused], where they move the caret.
 *
 * Returns null while [chromeVisible] is false (onboarding, see [tabChromeVisible]), so tabs can't be
 * opened, switched or closed from there.
 */
fun tabShortcut(
    event: KeyEvent,
    isMac: Boolean,
    chromeVisible: Boolean = true,
    textFieldFocused: Boolean = false,
    canStopRefresh: Boolean = false,
): TabShortcut? {
    if (!chromeVisible || event.type != KeyEventType.KeyDown) return null
    val meta = event.isMetaPressed
    val ctrl = event.isCtrlPressed
    val shift = event.isShiftPressed
    val alt = event.isAltPressed
    val key = event.key

    // The only bare keys: F5 refreshes, as in every browser, and Esc stops a reload that can be stopped.
    if (!meta && !ctrl && !shift && !alt) {
        when (key) {
            Key.F5 -> return TabShortcut.Refresh
            Key.Escape -> return if (canStopRefresh) TabShortcut.StopRefresh else null
        }
    }

    // Every OS: Ctrl+Tab and Ctrl+PageDown/PageUp.
    if (ctrl && !meta && !alt) {
        when (key) {
            Key.Tab -> return if (shift) TabShortcut.Previous else TabShortcut.Next
            Key.PageDown -> if (!shift) return TabShortcut.Next
            Key.PageUp -> if (!shift) return TabShortcut.Previous
            Key.F4 -> if (!isMac && !shift) return TabShortcut.CloseTab
        }
    }

    if (!isMac && alt && !ctrl && !meta && !shift) {
        return when (key) {
            Key.DirectionLeft -> TabShortcut.Back
            Key.DirectionRight -> TabShortcut.Forward
            else -> null
        }
    }

    // macOS only: ⌘⌥← / ⌘⌥→ switch tabs.
    if (isMac && meta && alt && !ctrl && !shift) {
        return when (key) {
            Key.DirectionRight -> TabShortcut.Next
            Key.DirectionLeft -> TabShortcut.Previous
            else -> null
        }
    }

    val primary = if (isMac) meta && !ctrl else ctrl && !meta
    if (!primary || alt) return null

    if (shift) {
        return when (key) {
            Key.T -> TabShortcut.ReopenClosed
            Key.W -> TabShortcut.CloseWindow
            Key.RightBracket -> if (isMac) TabShortcut.Next else null
            Key.LeftBracket -> if (isMac) TabShortcut.Previous else null
            else -> null
        }
    }

    return when (key) {
        Key.T -> TabShortcut.NewTab
        Key.W -> TabShortcut.CloseTab
        Key.L -> TabShortcut.FocusSearch
        Key.N -> TabShortcut.NewWindow
        Key.R -> TabShortcut.Refresh
        Key.Nine -> TabShortcut.LastTab
        Key.LeftBracket -> if (isMac) TabShortcut.Back else null
        Key.RightBracket -> if (isMac) TabShortcut.Forward else null
        Key.DirectionLeft -> if (isMac && !textFieldFocused) TabShortcut.Back else null
        Key.DirectionRight -> if (isMac && !textFieldFocused) TabShortcut.Forward else null
        in numberKeys -> TabShortcut.SwitchTo(numberKeys.indexOf(key) + 1)
        else -> null
    }
}

/** [index] moved by [delta] within [size] tabs, wrapping around both ends. */
fun wrappedTabIndex(index: Int, delta: Int, size: Int): Int = (index + delta).mod(size)

/**
 * Label and key caps of every tab shortcut, for the shortcuts dialog. An action with alternate bindings appears
 * once per binding. Kept in step with [tabShortcut] by a test that checks both directions.
 */
fun tabShortcutCaps(isMac: Boolean, tearOut: Boolean = true): List<Pair<String, List<String>>> {
    val mod = if (isMac) "⌘" else "Ctrl"
    val shift = if (isMac) "⇧" else "Shift"
    val ctrl = if (isMac) "⌃" else "Ctrl"
    return buildList {
        add("New tab" to listOf(mod, "T"))
        add("Close tab" to listOf(mod, "W"))
        if (!isMac) add("Close tab" to listOf("Ctrl", "F4"))
        add("Reopen closed tab" to listOf(mod, shift, "T"))
        add("Next tab" to listOf(ctrl, "Tab"))
        add("Next tab" to listOf(ctrl, "PageDown"))
        if (isMac) {
            add("Next tab" to listOf("⌘", "⌥", "→"))
            add("Next tab" to listOf("⌘", "⇧", "]"))
        }
        add("Previous tab" to listOf(ctrl, shift, "Tab"))
        add("Previous tab" to listOf(ctrl, "PageUp"))
        if (isMac) {
            add("Previous tab" to listOf("⌘", "⌥", "←"))
            add("Previous tab" to listOf("⌘", "⇧", "["))
        }
        add("Go to tab 1–8" to listOf(mod, "1–8"))
        add("Go to last tab" to listOf(mod, "9"))
        if (isMac) {
            add("Back" to listOf("⌘", "["))
            add("Back" to listOf("⌘", "←"))
            add("Forward" to listOf("⌘", "]"))
            add("Forward" to listOf("⌘", "→"))
        } else {
            add("Back" to listOf("Alt", "←"))
            add("Forward" to listOf("Alt", "→"))
        }
        add("Search" to listOf(mod, "L"))
        add("Refresh page" to listOf(mod, "R"))
        add("Refresh page" to listOf("F5"))
        add("Stop loading" to listOf("Esc"))
        // Hidden with "Drag tabs out into windows" off, where ⌘N does nothing.
        if (tearOut) add("New window" to listOf(mod, "N"))
        add("Close window" to listOf(mod, shift, "W"))
    }
}

/** Runs [shortcut] on [window]'s active tab. */
fun TabsController.perform(shortcut: TabShortcut, window: BrowserWindowState) {
    val active = window.activeId.value
    val index = window.tabs.indexOfFirst { it.id == active }
    when (shortcut) {
        TabShortcut.NewTab -> open(NewTabRoute, TabOpenMode.Foreground, active)
        TabShortcut.CloseTab -> close(active)
        TabShortcut.ReopenClosed -> reopenClosed(window.id)
        is TabShortcut.SwitchTo -> window.tabs.getOrNull(shortcut.n - 1)?.let { activate(it.id) }
        TabShortcut.LastTab -> activate(window.tabs.last().id)
        TabShortcut.Next -> activate(window.tabs[wrappedTabIndex(index, 1, window.tabs.size)].id)
        TabShortcut.Previous -> activate(window.tabs[wrappedTabIndex(index, -1, window.tabs.size)].id)
        TabShortcut.Back -> back(active)
        TabShortcut.Forward -> forward(active)
        TabShortcut.FocusSearch -> {
            // The window's open Search tab, else a new one.
            tabShowing(TabKey.Search, window.id)?.let { goTo(it.id) }
                ?: open(Screen.GlobalSearchScreen(), TabOpenMode.Foreground, active)
            searchFocus.request()
        }
        // Ignored with "Drag tabs out into windows" off.
        TabShortcut.NewWindow -> openNewWindow()
        // Ignored on the last window. TODO(nucleus3-task7): the last window's close quits.
        TabShortcut.CloseWindow -> if (windows.size > 1) closeWindow(window.id)
        TabShortcut.Refresh -> refresh(active)
        TabShortcut.StopRefresh -> stopRefresh(active)
    }
}
