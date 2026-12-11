package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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

/** A Downloading request with no work behind it: its work was pruned or never queued (process died). */
internal const val DOWNLOAD_LOST = "The download didn't finish. Try again."

/** Why a Downloading request can't go on: its download failed, or nothing is known about its work. Null while it can. */
private fun QueuedChapter.downloadFailure(downloads: Map<String, DownloadFact>): String? {
    if (phase != QueuePhase.Downloading) return null
    val fact = downloads[runId] ?: return DOWNLOAD_LOST
    return fact.failure
}

/**
 * Pure: the queue's rows. A row exists only while its chapter is in the FIFO, so a cancelled
 * chapter has none; [downloads] is keyed by [QueuedChapter.runId]. A request still being queued
 * needs a fact too (running = false), else it reads as lost.
 */
fun queueRows(entries: List<QueuedChapter>, downloads: Map<String, DownloadFact>): List<ChapterTranslateProgress> =
    entries.map { e ->
        val failure = e.downloadFailure(downloads)
        val state = when {
            failure != null -> ChapterTranslationUiState.Failed(failure)
            e.phase == QueuePhase.Downloading -> ChapterTranslationUiState.Queued(downloading = downloads[e.runId]?.running == true)
            else -> chapterTranslateState(e.phase, e.done, e.total, waitingPack = null, error = e.error, target = e.translatedTarget)
        }
        ChapterTranslateProgress(e.chapterUrl, e.chapterName, e.mangaTitle, state, e.done, e.total)
    }

/** True while the chapter still needs the runner (or its download): enqueueing it again changes nothing. */
fun QueuedChapter.isActive(downloads: Map<String, DownloadFact>): Boolean = when (phase) {
    QueuePhase.Downloading -> downloadFailure(downloads) == null
    QueuePhase.Queued, QueuePhase.Translating, QueuePhase.WaitingForWifi -> true
    QueuePhase.Succeeded, QueuePhase.Failed, QueuePhase.Cancelled -> false
}

/**
 * Pure: Downloading requests whose download failed become Failed, so the failure outlives
 * WorkManager's pruning. A request with no facts is left alone: the facts may be older than it.
 */
fun List<QueuedChapter>.withDownloadFailures(downloads: Map<String, DownloadFact>): List<QueuedChapter> =
    map { e ->
        val failure = downloads[e.runId]?.failure
        if (e.phase == QueuePhase.Downloading && failure != null) e.copy(phase = QueuePhase.Failed, error = failure) else e
    }

/** Terminal entries kept in the FIFO; older ones are dropped on each write. */
const val KEPT_FINISHED_CHAPTERS = 50

/** Pure: keeps every unfinished entry and only the last [keep] Succeeded or Failed ones (FIFO order). */
fun List<QueuedChapter>.prunedFinished(keep: Int = KEPT_FINISHED_CHAPTERS): List<QueuedChapter> {
    val terminal = filter { it.phase == QueuePhase.Succeeded || it.phase == QueuePhase.Failed }
    if (terminal.size <= keep) return this
    val dropped = terminal.take(terminal.size - keep).mapTo(mutableSetOf()) { it.runId }
    return filterNot { it.runId in dropped }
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

/** What the runner does next: translate [Run.chapter], [Wait] in its foreground service for [Wait.chapter]'s download, or [Exit]. */
sealed interface RunnerStep {
    data class Run(val chapter: QueuedChapter) : RunnerStep
    data class Wait(val chapter: QueuedChapter) : RunnerStep
    data object Exit : RunnerStep
}

/** How long the runner waits with no download running and no download fact changing before it exits. */
const val RUNNER_WAIT_IDLE_MS = 120_000L

/** While the runner waits: the facts of the Downloading requests, and when a download last ran or a fact last changed. */
data class WaitActivity(val facts: Map<String, DownloadFact?>, val at: Long)

/**
 * Pure: the wait's activity at [now]. It starts a wait (null), and moves to [now] when a
 * Downloading request's download is running or the facts changed (a request joined, left,
 * started or failed).
 */
fun WaitActivity?.withWaitActivity(entries: List<QueuedChapter>, downloads: Map<String, DownloadFact>, now: Long): WaitActivity {
    val tracked = entries.filter { it.phase == QueuePhase.Downloading }.associate { it.runId to downloads[it.runId] }
    if (this != null && tracked == facts && tracked.values.none { it?.running == true }) return this
    return WaitActivity(tracked, now)
}

/**
 * Pure: the runner's next step. It translates [nextChapter] when there is one; else it waits
 * while a Downloading request is still active (its download failed, or has no work past the
 * set-up grace, means it isn't); else it exits. It also exits when the wait has been idle for
 * [RUNNER_WAIT_IDLE_MS] (a download held by its network constraint): the entry stays
 * Downloading, and MarkChapterReadyWorker starts a runner once its download finishes.
 */
fun runnerStep(
    entries: List<QueuedChapter>,
    downloads: Map<String, DownloadFact>,
    packsAllowed: Boolean,
    activity: WaitActivity? = null,
    now: Long = 0,
): RunnerStep {
    nextChapter(entries, packsAllowed)?.let { return RunnerStep.Run(it) }
    val downloading = entries.firstOrNull { it.phase == QueuePhase.Downloading && it.downloadFailure(downloads) == null }
    val idle = activity != null && now - activity.at >= RUNNER_WAIT_IDLE_MS
    return if (downloading != null && !idle) RunnerStep.Wait(downloading) else RunnerStep.Exit
}

/**
 * Pure: whether a run may download language packs. A run started under the unmetered constraint
 * may, whatever ConnectivityManager says; otherwise only when the active network isn't reported
 * metered (unknown counts as not metered, so a parked chapter can't loop).
 */
fun canDownloadPacks(startedUnmetered: Boolean, activeNetworkMetered: Boolean?): Boolean =
    startedUnmetered || activeNetworkMetered != true

/**
 * Holds [ids] in this set while [write] runs, then keeps only the ids [write] returns (the
 * accepted requests, still being set up). All of them are released when [write] throws.
 */
internal suspend fun MutableStateFlow<Set<String>>.holdWhile(ids: Set<String>, write: suspend () -> Set<String>): Set<String> {
    update { it + ids }
    var kept = emptySet<String>()
    try {
        kept = write() intersect ids
        return kept
    } finally {
        update { it - (ids - kept) }
    }
}
