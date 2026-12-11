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
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_DONE
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_ERROR
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_FINISHED_AT
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_PACK
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_PHASE
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_TARGET
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.KEY_TOTAL
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.PHASE_DONE
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.PHASE_TRANSLATING
import com.programmersbox.manga.shared.translate.TranslateChapterWorker.Companion.PHASE_WAITING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Android: each chapter is a [TranslateChapterWorker] in the chapter's unique download queue,
 * after a download when it isn't downloaded yet. Rows come from WorkManager, so they outlive the
 * app; per chapter the unfinished work wins, else the last to finish.
 */
class WorkManagerChapterTranslateQueue(
    context: Context,
    private val downloads: MangaDownloadManager,
    private val settings: NewSettingsHandling,
) : ChapterTranslateQueue {

    private val workManager = WorkManager.getInstance(context)
    private val notifications = NotificationManagerCompat.from(context)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val cleared = MutableStateFlow<Set<UUID>>(emptySet())

    override fun enqueue(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pair: ChapterPair) {
        scope.launch {
            val requiresCharging = settings.mediaCheckerSettings.get().requiresCharging
            val unfinished = workManager.getWorkInfosByTagFlow(TranslateChapterWorker.TRANSLATE_WORK_TAG).first()
                .filterNot { it.state.isFinished }
                .mapNotNullTo(mutableSetOf()) { it.tags.chapterUrl() }
            for (chapter in chapters) {
                if (chapter.url in unfinished) continue
                val tags = TranslateChapterWorker.chapterTags(chapter.url, chapter.name, mangaTitle)
                val translate = TranslateChapterWorker.buildRequest(
                    input = TranslateChapterWorker.input(chapter.url, chapter.name, mangaTitle, itemUrl, pair),
                    requiresCharging = requiresCharging,
                    chapterTags = tags,
                )
                runCatching {
                    downloads.enqueueChain(chapter, mangaTitle, itemUrl, then = translate, downloadTags = tags + TranslateChapterWorker.TRANSLATE_TAG)
                }.onFailure { it.printStackTrace() }
            }
        }
    }

    override fun cancel(chapterUrl: String) {
        // The chapter's translate work and the download chained before it; a separate download stays.
        workManager.cancelAllWorkByTag(TranslateChapterWorker.urlTag(chapterUrl))
        notifications.cancel(TranslateChapterWorker.resultNotificationId(chapterUrl))
    }

    override fun clearFinished() {
        scope.launch {
            val finished = workManager.getWorkInfosByTagFlow(TranslateChapterWorker.TRANSLATE_WORK_TAG).first()
                .filter { it.state == WorkInfo.State.SUCCEEDED }
                .map { it.id }
            cleared.update { it + finished }
        }
    }

    override fun observe(): Flow<List<ChapterTranslateProgress>> =
        workManager.getWorkInfosByTagFlow(TranslateChapterWorker.TRANSLATE_TAG)
            .combine(cleared) { infos, cleared ->
                infos
                    .groupBy { it.tags.chapterUrl() }
                    .mapNotNull { (url, group) -> url?.let { row(it, group, cleared) } }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    private fun row(url: String, group: List<WorkInfo>, cleared: Set<UUID>): ChapterTranslateProgress? {
        val (downloadWork, translateWork) = group.partition { DownloadChapterWorker.DOWNLOAD_TAG in it.tags }
        val info = translateWork.firstOrNull { !it.state.isFinished }
            ?: translateWork
                .filter { it.id !in cleared && it.state != WorkInfo.State.CANCELLED }
                .maxByOrNull { it.outputData.getLong(KEY_FINISHED_AT, 0) }
            ?: return null
        val data = if (info.state == WorkInfo.State.RUNNING) info.progress else info.outputData
        var done = data.getInt(KEY_DONE, 0)
        var total = data.getInt(KEY_TOTAL, 0)
        val phase = when (info.state) {
            WorkInfo.State.RUNNING ->
                // Running but waiting its turn: no progress yet.
                if (info.progress.getString(KEY_PHASE) == PHASE_TRANSLATING) QueuePhase.Translating else QueuePhase.Queued

            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                val wifi = info.tags.firstOrNull { it.startsWith(TranslateChapterWorker.WIFI_TAG_PREFIX) }
                when {
                    downloadWork.any { it.state == WorkInfo.State.RUNNING } -> QueuePhase.Downloading
                    wifi != null && info.state == WorkInfo.State.ENQUEUED -> {
                        val kept = wifi.removePrefix(TranslateChapterWorker.WIFI_TAG_PREFIX).split('/')
                        done = kept.getOrNull(0)?.toIntOrNull() ?: 0
                        total = kept.getOrNull(1)?.toIntOrNull() ?: 0
                        QueuePhase.WaitingForWifi
                    }

                    else -> QueuePhase.Queued
                }
            }

            WorkInfo.State.SUCCEEDED -> when (info.outputData.getString(KEY_PHASE)) {
                PHASE_DONE -> QueuePhase.Succeeded
                PHASE_WAITING -> QueuePhase.WaitingForWifi
                else -> QueuePhase.Failed
            }

            WorkInfo.State.FAILED -> QueuePhase.Failed
            WorkInfo.State.CANCELLED -> QueuePhase.Cancelled
        }
        // A translate work that failed with no output never ran: the download before it failed.
        val error = info.outputData.getString(KEY_ERROR)
            ?: downloadWork.lastOrNull { it.state == WorkInfo.State.FAILED }
                ?.outputData?.getString(DownloadChapterWorker.KEY_ERROR)
                ?.let { "Download failed: $it" }
            ?: "The download failed."
        return ChapterTranslateProgress(
            chapterUrl = url,
            chapterName = info.tags.tagValue(TranslateChapterWorker.NAME_TAG_PREFIX).orEmpty(),
            mangaTitle = info.tags.tagValue(TranslateChapterWorker.TITLE_TAG_PREFIX).orEmpty(),
            state = chapterTranslateState(
                phase = phase,
                done = done,
                total = total,
                waitingPack = info.outputData.getString(KEY_PACK),
                error = error,
                target = info.outputData.getString(KEY_TARGET),
            ),
            done = done,
            total = total,
        )
    }

    private fun Set<String>.chapterUrl() = tagValue(TranslateChapterWorker.URL_TAG_PREFIX)

    private fun Set<String>.tagValue(prefix: String) = firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)
}
