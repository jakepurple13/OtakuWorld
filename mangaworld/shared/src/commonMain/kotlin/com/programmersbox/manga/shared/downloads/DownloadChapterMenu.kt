package com.programmersbox.manga.shared.downloads

import androidx.compose.runtime.Composable

/**
 * Right-click menu on a downloaded chapter on desktop; Android and iOS just show [content].
 * [read] is null when the chapter can't be tracked, which leaves out the read item.
 */
@Composable
internal expect fun DownloadChapterMenu(
    read: Boolean?,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
)
