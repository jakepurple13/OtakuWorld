package com.programmersbox.kmpuiviews.downloads

import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.flow.first

class DownloadReadMarker(
    private val favoritesRepository: FavoritesRepository,
    private val settings: NewSettingsHandling,
) {
    /** Marks read without a read time, so a download never counts as reading that day. */
    suspend fun onDownloadFinished(sidecar: DownloadSidecar) {
        if (!settings.markReadOnDownload.get()) return
        if (favoritesRepository.isIncognito(sidecar.source)) return
        val alreadyRead = favoritesRepository.getChaptersLocal(sidecar.itemUrl).first()
            .any { it.url == sidecar.chapterUrl }
        if (alreadyRead) return
        favoritesRepository.addWatched(sidecar.toChapterWatched(), stampReadTime = false)
    }

    suspend fun onFinishedReading(sidecar: DownloadSidecar) {
        if (favoritesRepository.isIncognito(sidecar.source)) return
        favoritesRepository.addWatched(sidecar.toChapterWatched(), stampReadTime = true)
    }

    private fun DownloadSidecar.toChapterWatched() = ChapterWatched(chapterUrl, chapterName, itemUrl)
}
