package com.programmersbox.manga.shared.downloads

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

actual class MangaDownloadManager {
    actual fun downloadChapter(chapter: KmpChapterModel, mangaTitle: String, itemUrl: String) {
    }

    actual fun downloadChapters(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String) {
    }

    actual fun cancelDownload(chapterUrl: String) {
    }

    actual fun cancelAll() {
    }

    actual fun getDownloadedChapterPath(chapter: KmpChapterModel, mangaTitle: String): String? = null

    actual fun downloadedChapterPaths(chapters: List<KmpChapterModel>, mangaTitle: String): Map<String, String> = emptyMap()

    actual fun observeDownloads(): Flow<List<ChapterDownloadProgress>> = flowOf(emptyList())

    actual fun deleteChapter(chapter: KmpChapterModel, mangaTitle: String) {
    }

    actual suspend fun readSidecar(chapterFolder: String): DownloadSidecar? = null
}