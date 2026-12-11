package com.programmersbox.manga.shared.translate

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.shared.downloads.DownloadChapterWorker
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Android: each request downloads in the chapter's unique download queue (when it isn't
 * downloaded), then [MarkChapterReadyWorker] puts it in the [ChapterTranslateStore] FIFO, which
 * one [TranslateChapterWorker] runner drains. Rows come from the FIFO, with the request's
 * download state while it downloads.
 */
class WorkManagerChapterTranslateQueue(
    context: Context,
    private val store: ChapterTranslateStore,
    private val downloads: MangaDownloadManager,
    private val settings: NewSettingsHandling,
) : ChapterTranslateQueue {

    private val workManager = WorkManager.getInstance(context)
    private val notifications = NotificationManagerCompat.from(context)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val downloadFacts: Flow<Map<String, DownloadFact>> =
        workManager.getWorkInfosByTagFlow(TranslateChapterWorker.TRANSLATE_TAG).map(::factsOf)

    init {
        scope.launch { store.load() }
    }

    override fun enqueue(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pair: ChapterPair) {
        scope.launch {
            val requiresCharging = settings.mediaCheckerSettings.get().requiresCharging
            val facts = downloadFacts.first()
            val requests = chapters.map { c ->
                QueuedChapter(
                    runId = UUID.randomUUID().toString(),
                    chapterUrl = c.url,
                    chapterName = c.name,
                    mangaTitle = mangaTitle,
                    itemUrl = itemUrl,
                    source = pair.source,
                    target = pair.target,
                    style = pair.style,
                )
            }
            val accepted = store.edit {
                entries = entries.withEnqueued(requests, facts)
                requests.filter { r -> entries.any { it.runId == r.runId } }
            }
            for (request in accepted) {
                val chapter = chapters.first { it.url == request.chapterUrl }
                val tags = listOf(TranslateChapterWorker.TRANSLATE_TAG, TranslateChapterWorker.runTag(request.runId))
                runCatching {
                    downloads.enqueueChain(
                        chapter = chapter,
                        mangaTitle = mangaTitle,
                        itemUrl = itemUrl,
                        then = MarkChapterReadyWorker.request(request.runId, requiresCharging, tags + MARK_READY_TAG),
                        downloadTags = tags,
                    )
                }.onFailure { e ->
                    store.edit { update(request.runId) { copy(phase = QueuePhase.Failed, error = e.message ?: "Couldn't load the chapter's pages.") } }
                }
            }
        }
    }

    override fun cancel(chapterUrl: String) {
        notifications.cancel(TranslateChapterWorker.resultNotificationId(chapterUrl))
        scope.launch {
            val removed = store.edit {
                val entry = entries.find { it.chapterUrl == chapterUrl }
                entries = entries.withoutChapter(chapterUrl)
                stopCurrent(chapterUrl)
                entry
            }
            // This request's download and mark-ready work; a separate download of the chapter stays.
            removed?.let { workManager.cancelAllWorkByTag(TranslateChapterWorker.runTag(it.runId)) }
        }
    }

    override fun clearFinished() {
        scope.launch { store.edit { entries = entries.filterNot { it.phase == QueuePhase.Succeeded } } }
    }

    override fun observe(): Flow<List<ChapterTranslateProgress>> =
        store.entries
            .combine(downloadFacts, ::queueRows)
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    private companion object {
        const val MARK_READY_TAG = "manga_chapter_translate_ready"

        /** Per request (run tag): its download running, or how it ended without the chapter. */
        fun factsOf(infos: List<WorkInfo>): Map<String, DownloadFact> =
            infos
                .groupBy { info -> info.tags.firstOrNull { it.startsWith(TranslateChapterWorker.runTag("")) }?.removePrefix(TranslateChapterWorker.runTag("")) }
                .mapNotNull { (runId, group) ->
                    runId ?: return@mapNotNull null
                    val download = group.filter { DownloadChapterWorker.DOWNLOAD_TAG in it.tags }
                    val ready = group.filter { MARK_READY_TAG in it.tags }
                    val failure = download.firstOrNull { it.state == WorkInfo.State.FAILED }
                        ?.let { "Download failed: ${it.outputData.getString(DownloadChapterWorker.KEY_ERROR) ?: "unknown error"}" }
                        ?: download.firstOrNull { it.state == WorkInfo.State.CANCELLED }?.let { "The download was cancelled." }
                        // No download of ours: the chapter's own download before it failed or was cancelled.
                        ?: ready.firstOrNull { it.state == WorkInfo.State.FAILED || it.state == WorkInfo.State.CANCELLED }
                            ?.let { "The download failed." }
                    runId to DownloadFact(running = download.any { it.state == WorkInfo.State.RUNNING }, failure = failure)
                }
                .toMap()
    }
}
