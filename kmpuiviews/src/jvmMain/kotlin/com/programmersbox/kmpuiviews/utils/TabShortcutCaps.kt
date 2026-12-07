package com.programmersbox.kmpuiviews.utils

/**
 * Label and key caps of every tab shortcut, for the shortcuts dialog. An action with alternate bindings appears
 * once per binding. Kept in step with `tabShortcut` (shell `tabs/TabShortcuts.kt`) by a test that checks both directions.
 */
fun tabShortcutCaps(isMac: Boolean): List<Pair<String, List<String>>> {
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
        add("New window" to listOf(mod, "N"))
        add("Close window" to listOf(mod, shift, "W"))
    }
}
