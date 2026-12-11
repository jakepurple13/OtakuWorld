package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.chapter.ChapterProgress
import com.programmersbox.manga.pagetranslate.chapter.ChapterRequest
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The desktop queue: in memory only (not kept after quit), one chapter at a time over a [Channel].
 * A chapter that isn't downloaded is downloaded first through [download] (null = done, else why
 * it failed). Finished and failed rows stay until removed; [retry] resumes a failed one.
 */
class DesktopChapterTranslateQueue(
    scope: CoroutineScope,
    private val download: suspend (chapter: KmpChapterModel, mangaTitle: String, itemUrl: String) -> String?,
    private val folderOf: suspend (chapter: KmpChapterModel, mangaTitle: String) -> String?,
    private val translate: (ChapterRequest, ChapterPair) -> Flow<ChapterProgress>,
    private val pagesOf: (folder: String) -> List<String> = ::chapterPageUrls,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ChapterTranslateQueue {

    private data class Row(
        val id: Long,
        val chapter: KmpChapterModel,
        val mangaTitle: String,
        val itemUrl: String,
        val pair: ChapterPair,
        val phase: QueuePhase = QueuePhase.Queued,
        val done: Int = 0,
        val total: Int = 0,
        val error: String? = null,
        val target: String? = null,
    )

    private val rows = MutableStateFlow<List<Row>>(emptyList())
    private val turns = Channel<Long>(Channel.UNLIMITED)

    // Guards row membership against the running job, so a cancel either stops the job or keeps it from starting.
    private val lock = Any()
    private var nextId = 0L
    private var running: Pair<Long, Job>? = null

    init {
        scope.launch {
            for (id in turns) {
                val job = synchronized(lock) {
                    val row = rows.value.find { it.id == id && it.phase == QueuePhase.Queued } ?: return@synchronized null
                    launch(start = CoroutineStart.LAZY) { run(row) }.also { running = id to it }
                } ?: continue
                job.join()
                synchronized(lock) { if (running?.first == id) running = null }
            }
        }
    }

    override fun enqueue(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pair: ChapterPair) {
        synchronized(lock) {
            for (chapter in chapters) {
                val existing = rows.value.find { it.chapter.url == chapter.url }
                if (existing != null && existing.phase !in FINISHED) continue
                val row = Row(nextId++, chapter, mangaTitle, itemUrl, pair)
                rows.update { list -> list.filterNot { it.chapter.url == chapter.url } + row }
                turns.trySend(row.id)
            }
        }
    }

    override fun cancel(chapterUrl: String) {
        cancelRow(chapterUrl)
    }

    /** [cancel], returning once the chapter's running translation has ended. */
    override suspend fun cancelNow(chapterUrl: String) {
        cancelRow(chapterUrl)?.join()
    }

    /** Drops [chapterUrl]'s row; returns its job when it was running, now cancelled. */
    private fun cancelRow(chapterUrl: String): Job? = synchronized(lock) {
        val row = rows.value.find { it.chapter.url == chapterUrl } ?: return null
        val job = running?.takeIf { it.first == row.id }?.second?.also { it.cancel() }
        rows.update { list -> list.filterNot { it.id == row.id } }
        job
    }

    /** Puts a failed chapter back in line; its finished pages are store hits, so it resumes. */
    fun retry(chapterUrl: String) {
        synchronized(lock) {
            val row = rows.value.find { it.chapter.url == chapterUrl && it.phase == QueuePhase.Failed } ?: return
            update(row.id) { copy(phase = QueuePhase.Queued, error = null) }
            turns.trySend(row.id)
        }
    }

    override fun clearFinished() {
        rows.update { list -> list.filterNot { it.phase == QueuePhase.Succeeded } }
    }

    override fun observe(): Flow<List<ChapterTranslateProgress>> = rows.map { list ->
        list.map { r ->
            ChapterTranslateProgress(
                chapterUrl = r.chapter.url,
                chapterName = r.chapter.name,
                mangaTitle = r.mangaTitle,
                state = chapterTranslateState(r.phase, r.done, r.total, waitingPack = null, error = r.error, target = r.target),
                done = r.done,
                total = r.total,
            )
        }
    }

    private suspend fun run(row: Row) {
        val id = row.id
        try {
            var folder = withContext(io) { folderOf(row.chapter, row.mangaTitle) }
            if (folder == null) {
                update(id) { copy(phase = QueuePhase.Downloading) }
                val error = download(row.chapter, row.mangaTitle, row.itemUrl)
                if (error != null) return update(id) { copy(phase = QueuePhase.Failed, error = error) }
                folder = withContext(io) { folderOf(row.chapter, row.mangaTitle) }
                    ?: return update(id) { copy(phase = QueuePhase.Failed, error = "The download wasn't found.") }
            }
            val pages = withContext(io) { pagesOf(folder) }
            update(id) { copy(phase = QueuePhase.Translating, total = pages.size, done = done.coerceAtMost(pages.size)) }
            var ended = false
            translate(ChapterRequest(folder, pages, row.chapter.url, row.itemUrl, row.pair.source), row.pair).collect { p ->
                when (p) {
                    // A resumed chapter counts its stored pages again; the bar doesn't step back.
                    is ChapterProgress.Pages -> update(id) { copy(done = maxOf(done, p.done), total = p.total) }
                    is ChapterProgress.Done -> update(id) { copy(phase = QueuePhase.Succeeded, done = total, target = p.target) }
                    is ChapterProgress.Failed -> update(id) { copy(phase = QueuePhase.Failed, error = p.message) }
                    // Desktop always downloads packs, so this only comes from an engine with packs.
                    is ChapterProgress.WaitingForWifi -> update(id) { copy(phase = QueuePhase.Failed, error = "The ${p.pack} language pack isn't downloaded.") }
                }
                if (p !is ChapterProgress.Pages) ended = true
            }
            if (!ended) update(id) { copy(phase = QueuePhase.Failed, error = CHAPTER_TRANSLATE_FAILED) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Errors too (e.g. out of memory): an uncaught one would end the single consumer and the queue with it.
            update(id) { copy(phase = QueuePhase.Failed, error = e.message ?: CHAPTER_TRANSLATE_FAILED) }
        }
    }

    // A removed row stays removed: its late updates are dropped.
    private fun update(id: Long, transform: Row.() -> Row) {
        rows.update { list -> list.map { if (it.id == id) it.transform() else it } }
    }

    private companion object {
        val FINISHED = setOf(QueuePhase.Succeeded, QueuePhase.Failed, QueuePhase.Cancelled)
    }
}

/** The app's desktop queue: downloads through [manager], translates through [translator] (packs always allowed). */
fun desktopChapterTranslateQueue(
    scope: CoroutineScope,
    manager: MangaDownloadManager,
    translator: ChapterTranslator,
) = DesktopChapterTranslateQueue(
    scope = scope,
    download = { chapter, mangaTitle, itemUrl -> manager.downloadAndAwait(chapter, mangaTitle, itemUrl) },
    folderOf = { chapter, mangaTitle -> manager.getDownloadedChapterPath(chapter, mangaTitle) },
    translate = { request, pair -> translator.translate(request, pair, canDownloadPacks = { true }) },
)
