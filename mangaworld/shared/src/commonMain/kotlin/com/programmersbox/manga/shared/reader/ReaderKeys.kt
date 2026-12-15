package com.programmersbox.manga.shared.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.manga.shared.reader.bar.ReaderBarEditor
import com.programmersbox.manga.shared.reader.bar.BarFullMessage
import com.programmersbox.manga.shared.reader.bar.readerBarDevice
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import kotlinx.coroutines.launch
import com.programmersbox.mangasettings.ReaderBarDevice
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import com.programmersbox.datastore.mangasettings.ReaderType

/** What a reader keyboard shortcut does. The desktop shortcuts dialog lists these in `ReaderShortcuts`. */
internal enum class ReaderKeyAction {
    NextPage,
    PreviousPage,
    ScreenDown,
    ScreenUp,
    FirstPage,
    LastPage,
    NextChapter,
    PreviousChapter,
    ChapterList,
    PageGrid,
    Bookmark,
    SwitchMode,
    ToggleBars,
    Fullscreen,
    Settings,
    ShortcutsList,
    EditPage,
    Translate,
    TranslateOptions,
    Escape,
}

/**
 * The reader action for a key press, or null to let it through.
 * Keys with Cmd/Ctrl/Alt belong to app shortcuts. Flip and Curl modes turn pages right to left,
 * so ← is next and → is previous there.
 */
internal fun readerKeyAction(
    key: Key,
    shift: Boolean,
    appModifier: Boolean,
    question: Boolean,
    readerType: ReaderType,
): ReaderKeyAction? {
    if (appModifier) return null
    if (question) return ReaderKeyAction.ShortcutsList
    val rightToLeft = readerType == ReaderType.FlipPager || readerType == ReaderType.CurlPager
    return when (key) {
        Key.DirectionDown -> ReaderKeyAction.NextPage
        Key.DirectionUp -> ReaderKeyAction.PreviousPage
        Key.DirectionRight -> if (rightToLeft) ReaderKeyAction.PreviousPage else ReaderKeyAction.NextPage
        Key.DirectionLeft -> if (rightToLeft) ReaderKeyAction.NextPage else ReaderKeyAction.PreviousPage
        Key.Spacebar -> if (shift) ReaderKeyAction.PreviousPage else ReaderKeyAction.NextPage
        Key.PageDown -> ReaderKeyAction.ScreenDown
        Key.PageUp -> ReaderKeyAction.ScreenUp
        Key.MoveHome -> ReaderKeyAction.FirstPage
        Key.MoveEnd -> ReaderKeyAction.LastPage
        Key.RightBracket -> ReaderKeyAction.NextChapter
        Key.LeftBracket -> ReaderKeyAction.PreviousChapter
        Key.C -> ReaderKeyAction.ChapterList
        Key.G -> ReaderKeyAction.PageGrid
        Key.B -> ReaderKeyAction.Bookmark
        Key.M -> ReaderKeyAction.SwitchMode
        Key.H -> ReaderKeyAction.ToggleBars
        Key.F -> ReaderKeyAction.Fullscreen
        Key.Comma -> ReaderKeyAction.Settings
        Key.E -> ReaderKeyAction.EditPage
        Key.T -> if (shift) ReaderKeyAction.TranslateOptions else ReaderKeyAction.Translate
        Key.Escape -> ReaderKeyAction.Escape
        else -> null
    }
}

internal fun KeyEvent.readerKeyAction(readerType: ReaderType): ReaderKeyAction? = readerKeyAction(
    key = key,
    shift = isShiftPressed,
    appModifier = isMetaPressed || isCtrlPressed || isAltPressed,
    question = utf16CodePoint == '?'.code || (key == Key.Slash && isShiftPressed),
    readerType = readerType,
)

/** true on Alt down, false on Alt up, null for any other key event. */
internal fun altPeek(key: Key, type: KeyEventType): Boolean? = when {
    key != Key.AltLeft && key != Key.AltRight -> null
    type == KeyEventType.KeyDown -> true
    type == KeyEventType.KeyUp -> false
    else -> null
}

/** true on Alt down, false on Alt up, null for any other key event. */
internal fun KeyEvent.altPeek(): Boolean? = altPeek(key, type)

/**
 * Whether the desktop Alt peek shows: the reader saw Alt go down ([sawAltDown]) and the window
 * still has it held ([altHeld]), so a popup that swallowed the key up can't leave it stuck.
 * Never while a bubble panel field is open ([panelEditing]): macOS Option types accents there.
 */
internal fun altPeekShown(sawAltDown: Boolean, altHeld: Boolean, panelEditing: Boolean): Boolean =
    sawAltDown && altHeld && !panelEditing

private val ReaderTypeCycle = listOf(ReaderType.List, ReaderType.Pager, ReaderType.FlipPager, ReaderType.CurlPager)

internal fun ReaderType.nextReaderType(): ReaderType =
    ReaderTypeCycle[(ReaderTypeCycle.indexOf(this) + 1) % ReaderTypeCycle.size]

/** Window-level reader actions; null where the platform has no such thing (fullscreen and the shortcuts dialog are desktop only). */
internal class ReaderPlatformActions(
    val toggleFullscreen: (() -> Unit)?,
    /** Leaves fullscreen; false when it wasn't on. */
    val exitFullscreen: () -> Boolean,
    val openShortcuts: (() -> Unit)?,
    /** Desktop: pencil in the top bar, `E` and the right-click menu offer Copy image. */
    val showEditPageButton: Boolean,
    /**
     * Desktop: 文A sits in the top bar with its `T` hint and shows even with no translator set up,
     * so setup can link to the Translation page. Elsewhere it is in the bottom bar, only when available.
     */
    val translateInToolbar: Boolean = false,
    /** Devices whose bar layouts the platform offers: Android and iOS phone/tablet, desktop only desktop. */
    val barDevices: List<ReaderBarDevice>,
)

@Composable
internal expect fun rememberReaderPlatformActions(): ReaderPlatformActions

/** Devices whose bar layouts the platform offers; [ReaderPlatformActions.barDevices] without needing a reader window. */
internal expect val platformBarDevices: List<ReaderBarDevice>

/** The device whose bar layout applies at the current window size on this platform. */
@Composable
internal fun rememberCurrentReaderBarDevice(): ReaderBarDevice {
    val sizeClass = LocalWindowSizeClass.current
    return readerBarDevice(sizeClass.widthSizeClass, sizeClass.heightSizeClass, platformBarDevices)
}

/**
 * Whether the current device's bar layout holds Pages (bar or More), null until the layout loads, and a setter
 * that edits that layout.
 */
internal class PagesInBar(val shown: Boolean?, val set: (Boolean) -> Unit)

/** [onMessage] gets [BarFullMessage] when Pages can't be added (bar full, More off). */
@Composable
internal fun rememberPagesInBar(handling: MangaNewSettingsHandling, onMessage: (String) -> Unit): PagesInBar {
    val device = rememberCurrentReaderBarDevice()
    val layout by handling.rememberReaderBarLayout(device)
    val scope = rememberCoroutineScope()
    val shown = layout?.let { ReaderBarItem.Pages in it.items || ReaderBarItem.Pages in it.more }
    return PagesInBar(shown) { on ->
        scope.launch {
            var full = false
            handling.updateReaderBarLayout(device) { current -> ReaderBarEditor.setPages(current, on).also { full = it.full }.layout }
            if (full) onMessage(BarFullMessage)
        }
    }
}

/** The reader's key handling, off while [enabled] is false (a panel field is open). */
internal fun Modifier.readerKeys(enabled: () -> Boolean, onKey: (KeyEvent) -> Boolean): Modifier =
    onPreviewKeyEvent { enabled() && onKey(it) }
