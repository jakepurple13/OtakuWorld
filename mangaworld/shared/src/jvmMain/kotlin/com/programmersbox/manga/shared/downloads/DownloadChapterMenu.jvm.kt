package com.programmersbox.manga.shared.downloads

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.runtime.Composable

@Composable
internal actual fun DownloadChapterMenu(
    read: Boolean?,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    ContextMenuArea(
        items = {
            listOfNotNull(
                read?.let { ContextMenuItem(if (it) "Mark as unread" else "Mark as read", onToggleRead) },
                ContextMenuItem("Delete", onDelete),
            )
        },
        content = content,
    )
}
