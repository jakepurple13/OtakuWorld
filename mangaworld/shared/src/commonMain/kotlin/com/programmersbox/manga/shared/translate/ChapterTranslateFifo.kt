package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import kotlinx.serialization.Serializable

/**
 * One chapter in a persisted translation FIFO (Android). [runId] names this request's download
 * work, so facts about an older request for the chapter never reach its row. [phase] is
 * Downloading until the chapter is downloaded, then Queued, Translating, WaitingForWifi
 * (parked until an unmetered network), Succeeded or Failed.
 */
@Serializable
data class QueuedChapter(
    val runId: String,
    val chapterUrl: String,
    val chapterName: String,
    val mangaTitle: String,
    val itemUrl: String,
    val source: String?,
    val target: String,
    val style: LetterStyle = LetterStyle(),
    val phase: QueuePhase = QueuePhase.Downloading,
    val done: Int = 0,
    val total: Int = 0,
    val error: String? = null,
    val translatedTarget: String? = null,
) {
    val pair: ChapterPair get() = ChapterPair(source, target, style)
}

/** What WorkManager says about a request's download: still [running], or ended without the chapter ([failure]). */
data class DownloadFact(val running: Boolean, val failure: String? = null)

/**
 * Pure: the queue's rows. A row exists only while its chapter is in the FIFO, so a cancelled
 * chapter has none; [downloads] is keyed by [QueuedChapter.runId].
 */
fun queueRows(entries: List<QueuedChapter>, downloads: Map<String, DownloadFact>): List<ChapterTranslateProgress> =
    entries.map { e ->
        val download = downloads[e.runId]
        val state = if (e.phase == QueuePhase.Downloading && download?.failure != null) {
            ChapterTranslationUiState.Failed(download.failure)
        } else {
            val phase = if (e.phase == QueuePhase.Downloading && download?.running != true) QueuePhase.Queued else e.phase
            chapterTranslateState(phase, e.done, e.total, waitingPack = null, error = e.error, target = e.translatedTarget)
        }
        ChapterTranslateProgress(e.chapterUrl, e.chapterName, e.mangaTitle, state, e.done, e.total)
    }

/** True while the chapter still needs the runner (or its download): enqueueing it again changes nothing. */
fun QueuedChapter.isActive(downloads: Map<String, DownloadFact>): Boolean = when (phase) {
    QueuePhase.Downloading -> downloads[runId]?.failure == null
    QueuePhase.Queued, QueuePhase.Translating, QueuePhase.WaitingForWifi -> true
    QueuePhase.Succeeded, QueuePhase.Failed, QueuePhase.Cancelled -> false
}

/** Pure: [added] go to the end; an active chapter is left as it is, a finished or failed one is replaced. */
fun List<QueuedChapter>.withEnqueued(added: List<QueuedChapter>, downloads: Map<String, DownloadFact>): List<QueuedChapter> =
    added.fold(this) { list, new ->
        val old = list.find { it.chapterUrl == new.chapterUrl }
        when {
            old == null -> list + new
            old.isActive(downloads) -> list
            else -> list.filterNot { it.chapterUrl == new.chapterUrl } + new
        }
    }

/** Pure: the FIFO after cancelling [chapterUrl]; whatever state it was in, its row is gone. */
fun List<QueuedChapter>.withoutChapter(chapterUrl: String): List<QueuedChapter> = filterNot { it.chapterUrl == chapterUrl }

/**
 * Pure: the chapter the runner translates next, in FIFO order. A Translating entry at the start
 * of a run was left by a stopped run and goes again. Chapters parked for Wi-Fi go only when
 * [packsAllowed].
 */
fun nextChapter(entries: List<QueuedChapter>, packsAllowed: Boolean): QueuedChapter? =
    entries.firstOrNull {
        it.phase == QueuePhase.Queued || it.phase == QueuePhase.Translating ||
            (packsAllowed && it.phase == QueuePhase.WaitingForWifi)
    }

/**
 * Pure: whether a run may download language packs. A run started under the unmetered constraint
 * may, whatever ConnectivityManager says; otherwise only when the active network isn't reported
 * metered (unknown counts as not metered, so a parked chapter can't loop).
 */
fun canDownloadPacks(startedUnmetered: Boolean, activeNetworkMetered: Boolean?): Boolean =
    startedUnmetered || activeNetworkMetered != true
