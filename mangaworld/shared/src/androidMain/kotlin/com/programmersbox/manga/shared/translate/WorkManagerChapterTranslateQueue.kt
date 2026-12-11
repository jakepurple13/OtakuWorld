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
import kotlinx.coroutines.Dispatchers
import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Android: each request downloads in the chapter's unique download queue (when it isn't
 * downloaded), then [MarkChapterReadyWorker] puts it in the [ChapterTranslateStore] FIFO, which
 * one [TranslateChapterWorker] runner drains. The runner is started at [enqueue], so its
 * foreground service starts while the app is in the foreground. Rows come from the FIFO, with the request's
 * download state while it downloads.
 */
class WorkManagerChapterTranslateQueue(
    private val context: Context,
    private val store: ChapterTranslateStore,
    private val downloads: MangaDownloadManager,
    private val settings: NewSettingsHandling,
) : ChapterTranslateQueue {

    private val workManager = WorkManager.getInstance(context)
    private val notifications = NotificationManagerCompat.from(context)
    private val scope = chapterTranslateScope(TAG, Dispatchers.IO)

    private val workFacts: Flow<Map<String, DownloadFact>> =
        workManager.getWorkInfosByTagFlow(TranslateChapterWorker.TRANSLATE_TAG).map(::factsOf)

    // Requests in the FIFO whose work isn't in WorkManager yet: not lost, just being queued.
    private val settingUp = MutableStateFlow<Set<String>>(emptySet())

    private val downloadFacts: Flow<Map<String, DownloadFact>> =
        workFacts.combine(settingUp) { facts, pending -> pending.associateWith { DownloadFact(running = false) } + facts }

    // The latest WorkManager facts, so the runner can read them inside a FIFO edit.
    private val latestWorkFacts = workFacts.stateIn(scope, SharingStarted.Eagerly, null)

    /** The values [downloadFactsNow] returns, as they change; the runner waits on them. */
    internal val downloadFactsChanges: Flow<Map<String, DownloadFact>?> =
        latestWorkFacts.combine(settingUp) { facts, pending -> facts?.let { pending.associateWith { DownloadFact(running = false) } + it } }

    /** Suspends until WorkManager has answered once, so [downloadFactsNow] isn't null. */
    internal suspend fun awaitDownloadFacts() {
        latestWorkFacts.first { it != null }
    }

    /**
     * [downloadFacts] as of now, for a decision made under the FIFO lock. [settingUp] is read
     * first: an id leaves it only once [latestWorkFacts] lists its work, so a new request is
     * never missing from both. Null until WorkManager has answered once.
     */
    internal fun downloadFactsNow(): Map<String, DownloadFact>? {
        val pending = settingUp.value
        val facts = latestWorkFacts.value ?: return null
        return pending.associateWith { DownloadFact(running = false) } + facts
    }

    init {
        scope.launch {
            store.load()
            // A download failure is saved in its entry, so it stays after WorkManager prunes the work.
            workFacts.collect { facts ->
                if (facts.values.any { it.failure != null }) store.edit { entries = entries.withDownloadFailures(facts) }
            }
        }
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
            var startRunner = false
            // Marked before the FIFO write, so the new entries never read as lost.
            val acceptedIds = settingUp.holdWhile(requests.map { it.runId }.toSet()) {
                store.edit {
                    entries = entries.withEnqueued(requests, facts)
                    startRunner = !runnerActive
                    entries.map { it.runId }.toSet()
                }
            }
            val accepted = requests.filter { it.runId in acceptedIds }
            // Started now, while the app is in the foreground, so its foreground service is allowed;
            // it waits there for the downloads. A runner already draining the FIFO sees the new entries.
            if (accepted.isNotEmpty() && startRunner) {
                TranslateChapterWorker.enqueueRunner(context, unmetered = false, requiresCharging = requiresCharging)
            }
            for (request in accepted) {
                val chapter = chapters.first { it.url == request.chapterUrl }
                val tags = listOf(TranslateChapterWorker.TRANSLATE_TAG, TranslateChapterWorker.runTag(request.runId))
                val queued = runCatching {
                    downloads.enqueueChain(
                        chapter = chapter,
                        mangaTitle = mangaTitle,
                        itemUrl = itemUrl,
                        then = MarkChapterReadyWorker.request(request.runId, requiresCharging, tags + MARK_READY_TAG),
                        downloadTags = tags,
                    )
                }.onFailure { e ->
                    store.edit { update(request.runId) { copy(phase = QueuePhase.Failed, error = e.message ?: "Couldn't load the chapter's pages.") } }
                }.isSuccess
                scope.launch {
                    // Until WorkManager lists the request's work; if it never does, the request reads as lost (retryable).
                    if (queued && withTimeoutOrNull(SETUP_WAIT_MS) { latestWorkFacts.first { it != null && request.runId in it } } == null) {
                        Log.w(TAG, "Translate request ${request.runId} has no work")
                    }
                    settingUp.update { it - request.runId }
                }
            }
        }
    }

    override fun cancel(chapterUrl: String) {
        scope.launch { cancelNow(chapterUrl) }
    }

    /** [cancel], returning once the chapter is out of the FIFO, its work is cancelled and its running translation has ended. */
    override suspend fun cancelNow(chapterUrl: String) {
        notifications.cancel(TranslateChapterWorker.resultNotificationId(chapterUrl))
        val (removed, stopped) = store.edit {
            val entry = entries.find { it.chapterUrl == chapterUrl }
            entries = entries.withoutChapter(chapterUrl)
            entry to stopCurrent(chapterUrl)
        }
        // This request's download and mark-ready work; a separate download of the chapter stays.
        removed?.let { workManager.cancelAllWorkByTag(TranslateChapterWorker.runTag(it.runId)) }
        // Outside the store lock: the stopping chapter writes its end through the store.
        stopped?.join()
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
        const val TAG = "ChapterTranslateQueue"
        const val SETUP_WAIT_MS = 30_000L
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
