package com.programmersbox.manga.shared.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import dev.nucleusframework.application.LocalNucleusWindow
import dev.nucleusframework.application.NucleusWindow
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsController
import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutEntry
import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutSection
import com.programmersbox.mangasettings.ReaderBarDevice
import org.koin.compose.koinInject

/** Fullscreen of the window hosting the reader; left again when the reader leaves composition. */
private class ReaderFullscreen(private val window: NucleusWindow) {
    fun toggle() = window.setFullscreen(!window.isFullscreen)

    fun exit(): Boolean {
        if (!window.isFullscreen) return false
        window.setFullscreen(false)
        return true
    }
}

internal actual val platformBarDevices: List<ReaderBarDevice> = listOf(ReaderBarDevice.Desktop)

@Composable
internal actual fun rememberReaderPlatformActions(): ReaderPlatformActions {
    val window = LocalNucleusWindow.current
    val fullscreen = remember(window) { ReaderFullscreen(window) }
    val quickActions = koinInject<QuickActionsController>()
    DisposableEffect(fullscreen) {
        onDispose { fullscreen.exit() }
    }
    return remember(fullscreen, quickActions) {
        ReaderPlatformActions(
            toggleFullscreen = fullscreen::toggle,
            exitFullscreen = { fullscreen.exit() },
            openShortcuts = quickActions::openShortcuts,
            showEditPageButton = true,
            translateInToolbar = true,
            barDevices = platformBarDevices,
        )
    }
}

/** Keep in step with [readerKeyAction]. */
internal val ReaderShortcuts = listOf(
    ShortcutEntry(listOf("↓", "→", "Space"), "Next page"),
    ShortcutEntry(listOf("↑", "←", "Shift+Space"), "Previous page"),
    ShortcutEntry(listOf("←", "→"), "Next / previous page in Flip and Curl"),
    ShortcutEntry(listOf("PgDn", "PgUp"), "Scroll one screen"),
    ShortcutEntry(listOf("Home", "End"), "First / last page"),
    ShortcutEntry(listOf("]", "["), "Next / previous chapter"),
    ShortcutEntry(listOf("C"), "Chapter list"),
    ShortcutEntry(listOf("G"), "Page grid"),
    ShortcutEntry(listOf("B"), "Bookmark chapter"),
    ShortcutEntry(listOf("M"), "Switch reader mode"),
    ShortcutEntry(listOf("H", "click"), "Show / hide bars"),
    ShortcutEntry(listOf("F"), "Fullscreen"),
    ShortcutEntry(listOf(","), "Reader settings"),
    ShortcutEntry(listOf("E"), "Edit page"),
    ShortcutEntry(listOf("T"), "Translate page"),
    ShortcutEntry(listOf("Shift+T"), "Translation languages"),
    ShortcutEntry(listOf("Alt (hold)"), "Peek at the original"),
    ShortcutEntry(listOf("?"), "This list", listLabel = "Reader shortcuts"),
    ShortcutEntry(listOf("Esc"), "Close / leave reader"),
)

fun readerShortcutSection() = ShortcutSection("Manga reader", ReaderShortcuts)
