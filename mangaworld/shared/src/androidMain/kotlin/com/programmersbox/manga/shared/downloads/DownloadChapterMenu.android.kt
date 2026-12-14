package com.programmersbox.manga.shared.downloads

import androidx.compose.runtime.Composable

@Composable
internal actual fun DownloadChapterMenu(
    read: Boolean?,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    translate: ChapterTranslateMenu?,
    content: @Composable () -> Unit,
) = content()
