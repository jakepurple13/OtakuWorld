package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

/**
 * Whole-chapter translation in the background: each chapter downloads first when it isn't yet,
 * then translates into its chapter store. One chapter translates at a time, in order.
 */
interface ChapterTranslateQueue {
    /** Queues [chapters] in order for [pair]. A chapter already queued or running is left as it is. */
    fun enqueue(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String, pair: ChapterPair)

    /** Stops a queued or running chapter (finished pages stay in its store) and drops its row. */
    fun cancel(chapterUrl: String)

    /** [cancel], returning once the chapter is out of the queue. */
    suspend fun cancelNow(chapterUrl: String) = cancel(chapterUrl)

    /** Drops the rows of chapters that finished translating. */
    fun clearFinished()

    fun observe(): Flow<List<ChapterTranslateProgress>>
}

/** One chapter in the queue. [done] of [total] pages are translated; 0 / 0 until the pages are known. */
data class ChapterTranslateProgress(
    val chapterUrl: String,
    val chapterName: String,
    val mangaTitle: String,
    val state: ChapterTranslationUiState,
    val done: Int = 0,
    val total: Int = 0,
)

enum class QueuePhase { Queued, Downloading, Translating, WaitingForWifi, Succeeded, Failed, Cancelled }

internal const val CHAPTER_TRANSLATE_FAILED = "Couldn't translate this chapter."

/**
 * Pure: WorkManager / queue facts to a row state. [waitingPack] is the language pack a
 * [QueuePhase.WaitingForWifi] chapter waits for; the row doesn't name it. A finished chapter with
 * no [target] and a cancelled one show nothing.
 */
@Suppress("UNUSED_PARAMETER")
fun chapterTranslateState(
    phase: QueuePhase,
    done: Int,
    total: Int,
    waitingPack: String?,
    error: String?,
    target: String?,
): ChapterTranslationUiState = when (phase) {
    QueuePhase.Queued -> ChapterTranslationUiState.Queued(downloading = false)
    QueuePhase.Downloading -> ChapterTranslationUiState.Queued(downloading = true)
    QueuePhase.Translating -> ChapterTranslationUiState.Translating(done, total)
    QueuePhase.WaitingForWifi -> ChapterTranslationUiState.WaitingForWifi(done, total)
    QueuePhase.Succeeded -> target?.let { ChapterTranslationUiState.Translated(it) } ?: ChapterTranslationUiState.None
    QueuePhase.Failed -> ChapterTranslationUiState.Failed(error ?: CHAPTER_TRANSLATE_FAILED)
    QueuePhase.Cancelled -> ChapterTranslationUiState.None
}

/**
 * An app-lifetime scope for chapter translation work: a failed job is logged under [name] and
 * never crashes the process. Cancellation isn't a failure; it never reaches the handler.
 */
internal fun chapterTranslateScope(name: String, dispatcher: CoroutineDispatcher = Dispatchers.Default): CoroutineScope =
    CoroutineScope(SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> println("$name: background job failed: $e") })
