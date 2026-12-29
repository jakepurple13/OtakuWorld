package com.programmersbox.manga.shared.downloads

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

actual class DownloadedMediaHandler {
    actual fun init(folderLocation: String) {
    }

    actual fun listenToUpdates(): Flow<List<DownloadedChapters>> = flowOf(emptyList())

    actual fun delete(downloadedChapters: DownloadedChapters) {
    }

    actual fun clear() {
    }

    actual fun refresh() {
    }
}