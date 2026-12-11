package com.programmersbox.manga.shared.downloads

import androidx.compose.runtime.Composable

/** The desktop menu's translate item: Cancel while [running], else Translate. */
internal data class ChapterTranslateMenu(val running: Boolean, val onClick: () -> Unit)

/**
 * Right-click menu on a downloaded chapter on desktop; Android and iOS just show [content].
 * [read] is null when the chapter can't be tracked, which leaves out the read item.
 */
@Composable
internal expect fun DownloadChapterMenu(
    read: Boolean?,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    translate: ChapterTranslateMenu?,
    content: @Composable () -> Unit,
)
