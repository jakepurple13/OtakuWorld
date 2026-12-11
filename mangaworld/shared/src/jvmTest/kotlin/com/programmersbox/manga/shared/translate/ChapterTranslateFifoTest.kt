package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterTranslateFifoTest {

    private fun entry(n: Int, phase: QueuePhase, run: String = "run$n", done: Int = 0, total: Int = 0, error: String? = null, translated: String? = null) =
        QueuedChapter(
            runId = run, chapterUrl = "https://m/$n", chapterName = "Chapter $n", mangaTitle = "Starlight Witch", itemUrl = "https://m",
            source = "ja", target = "en", phase = phase, done = done, total = total, error = error, translatedTarget = translated,
        )

    private fun states(entries: List<QueuedChapter>, downloads: Map<String, DownloadFact> = emptyMap()) =
        queueRows(entries, downloads).associate { it.chapterName to it.state }

    @Test
    fun rows_mapEveryPhase_downloadFromItsOwnRequest() {
        val entries = listOf(
            entry(1, QueuePhase.Downloading),
            entry(2, QueuePhase.Downloading),
            entry(3, QueuePhase.Downloading),
            entry(4, QueuePhase.Queued),
            entry(5, QueuePhase.Translating, done = 7, total = 20),
            entry(6, QueuePhase.WaitingForWifi, done = 6, total = 19),
            entry(7, QueuePhase.Succeeded, done = 20, total = 20, translated = "en"),
            entry(8, QueuePhase.Failed, error = "Network timeout"),
        )
        val downloads = mapOf(
            "run1" to DownloadFact(running = true),
            "run2" to DownloadFact(running = false, failure = "Download failed: HTTP 404"),
            "run3" to DownloadFact(running = false),
        )
        assertEquals(
            mapOf(
                "Chapter 1" to ChapterTranslationUiState.Queued(downloading = true),
                "Chapter 2" to ChapterTranslationUiState.Failed("Download failed: HTTP 404"),
                // Its download hasn't started (3 at a time): waiting, not downloading.
                "Chapter 3" to ChapterTranslationUiState.Queued(downloading = false),
                "Chapter 4" to ChapterTranslationUiState.Queued(),
                "Chapter 5" to ChapterTranslationUiState.Translating(7, 20),
                "Chapter 6" to ChapterTranslationUiState.WaitingForWifi(6, 19),
                "Chapter 7" to ChapterTranslationUiState.Translated("en"),
                "Chapter 8" to ChapterTranslationUiState.Failed("Network timeout"),
            ),
            states(entries, downloads),
        )
        // A download failure only matters while the chapter waits for it.
        assertEquals(
            ChapterTranslationUiState.Queued(),
            states(listOf(entry(1, QueuePhase.Queued)), mapOf("run1" to DownloadFact(false, "gone")))["Chapter 1"],
        )
    }

    @Test
    fun cancelOfWaiting_dropsRow() {
        val entries = listOf(entry(1, QueuePhase.WaitingForWifi, done = 6, total = 19), entry(2, QueuePhase.Queued))
        val after = entries.withoutChapter("https://m/1")
        assertEquals(listOf("Chapter 2"), queueRows(after, emptyMap()).map { it.chapterName })
    }

    @Test
    fun cancelOfRetranslate_noOlderRunResurfaces() {
        // Chapter 1 was translated (run "old"), and its old download ended failed.
        val translated = listOf(entry(1, QueuePhase.Succeeded, run = "old", total = 20, translated = "en"))
        val downloads = mapOf("old" to DownloadFact(running = false, failure = "Download failed: HTTP 500"), "new" to DownloadFact(running = false))
        val again = translated.withEnqueued(listOf(entry(1, QueuePhase.Downloading, run = "new")), downloads)

        assertEquals(listOf("new"), again.map { it.runId })
        // The new request is waiting, not failed by the old run's download.
        assertEquals(mapOf("Chapter 1" to ChapterTranslationUiState.Queued()), states(again, downloads))
        // Cancelled: no row, not the old Translated one either.
        assertEquals(emptyList(), queueRows(again.withoutChapter("https://m/1"), downloads))
    }

    @Test
    fun enqueue_keepsActive_replacesFinishedOrFailedAtTheEnd() {
        val entries = listOf(
            entry(1, QueuePhase.Translating),
            entry(2, QueuePhase.Succeeded, translated = "en"),
            entry(3, QueuePhase.Downloading),
            entry(4, QueuePhase.Downloading),
            entry(5, QueuePhase.Failed),
        )
        val downloads = mapOf("run3" to DownloadFact(false), "run4" to DownloadFact(false, "The download was cancelled."))
        val added = listOf(1, 2, 3, 4, 5, 6).map { entry(it, QueuePhase.Downloading, run = "new$it") }
        val after = entries.withEnqueued(added, downloads)
        assertEquals(listOf("run1", "run3", "new2", "new4", "new5", "new6"), after.map { it.runId })
    }

    @Test
    fun downloadingWithNoWork_isFailedAndInactive_reEnqueueWorks() {
        // WorkManager pruned the request's finished work, or the process died before it was queued.
        val stuck = listOf(entry(1, QueuePhase.Downloading, run = "lost"))
        assertEquals(mapOf("Chapter 1" to ChapterTranslationUiState.Failed("The download didn't finish. Try again.")), states(stuck))
        assertFalse(stuck.single().isActive(emptyMap()))

        val again = stuck.withEnqueued(listOf(entry(1, QueuePhase.Downloading, run = "retry")), emptyMap())
        assertEquals(listOf("retry"), again.map { it.runId })
        assertEquals(
            mapOf("Chapter 1" to ChapterTranslationUiState.Queued(downloading = true)),
            states(again, mapOf("retry" to DownloadFact(running = true))),
        )
    }

    @Test
    fun downloadFailure_isSavedInTheEntry_andOutlivesTheFacts() {
        val entries = listOf(entry(1, QueuePhase.Downloading), entry(2, QueuePhase.Downloading), entry(3, QueuePhase.Queued))
        val saved = entries.withDownloadFailures(
            mapOf("run1" to DownloadFact(false, "Download failed: HTTP 404"), "run3" to DownloadFact(false, "old")),
        )
        assertEquals(listOf(QueuePhase.Failed, QueuePhase.Downloading, QueuePhase.Queued), saved.map { it.phase })
        // After pruning (no facts) the row still says why.
        assertEquals(ChapterTranslationUiState.Failed("Download failed: HTTP 404"), states(saved)["Chapter 1"])
        assertFalse(saved.first().isActive(emptyMap()))
    }

    @Test
    fun prunedFinished_keepsUnfinished_andTheLastFinished() {
        val entries = listOf(
            entry(1, QueuePhase.Succeeded),
            entry(2, QueuePhase.Translating),
            entry(3, QueuePhase.Failed),
            entry(4, QueuePhase.WaitingForWifi),
            entry(5, QueuePhase.Succeeded),
            entry(6, QueuePhase.Downloading),
        )
        assertEquals(listOf(2, 4, 5, 6), entries.prunedFinished(keep = 1).map { it.chapterName.removePrefix("Chapter ").toInt() })
        assertEquals(entries, entries.prunedFinished(keep = 3))
        assertEquals(50, KEPT_FINISHED_CHAPTERS)
    }

    @Test
    fun nextChapter_fifo_staleRunningFirst_parkedOnlyWhenPacksAllowed() {
        val parkedFirst = listOf(entry(1, QueuePhase.WaitingForWifi), entry(2, QueuePhase.Downloading), entry(3, QueuePhase.Queued))
        assertEquals("Chapter 3", nextChapter(parkedFirst, packsAllowed = false)?.chapterName)
        assertEquals("Chapter 1", nextChapter(parkedFirst, packsAllowed = true)?.chapterName)
        assertEquals("Chapter 2", nextChapter(listOf(entry(1, QueuePhase.Succeeded), entry(2, QueuePhase.Translating)), false)?.chapterName)
        assertNull(nextChapter(listOf(entry(1, QueuePhase.WaitingForWifi), entry(2, QueuePhase.Failed)), packsAllowed = false))
    }

    @Test
    fun canDownloadPacks_unmeteredRunAlways_elseUnlessReportedMetered() {
        assertTrue(canDownloadPacks(startedUnmetered = true, activeNetworkMetered = true))
        assertTrue(canDownloadPacks(startedUnmetered = true, activeNetworkMetered = null))
        assertTrue(canDownloadPacks(startedUnmetered = false, activeNetworkMetered = false))
        // No ConnectivityManager: not treated as metered, so a parked chapter can't loop.
        assertTrue(canDownloadPacks(startedUnmetered = false, activeNetworkMetered = null))
        assertFalse(canDownloadPacks(startedUnmetered = false, activeNetworkMetered = true))
    }

    @Test
    fun runnerStep_runsQueuedFirst_waitsForActiveDownloads_elseExits() {
        val downloading = entry(1, QueuePhase.Downloading)
        val queued = entry(2, QueuePhase.Queued)
        val running = mapOf("run1" to DownloadFact(running = true))

        // Something to translate goes first, even with a download still running before it.
        assertEquals(RunnerStep.Run(queued), runnerStep(listOf(downloading, queued), running, packsAllowed = false))
        // Only a download left: the runner waits for it, inside its foreground service.
        assertEquals(RunnerStep.Wait(downloading), runnerStep(listOf(downloading), running, packsAllowed = false))
        // A download that hasn't started yet (3 at a time) is still active.
        assertEquals(
            RunnerStep.Wait(downloading),
            runnerStep(listOf(downloading), mapOf("run1" to DownloadFact(running = false)), packsAllowed = false),
        )
        // The first waiting chapter in FIFO order is the one shown.
        val later = entry(3, QueuePhase.Downloading)
        assertEquals(
            RunnerStep.Wait(downloading),
            runnerStep(listOf(downloading, later), running + ("run3" to DownloadFact(running = true)), packsAllowed = false),
        )
        assertEquals(RunnerStep.Exit, runnerStep(emptyList(), emptyMap(), packsAllowed = true))
    }

    @Test
    fun runnerStep_failedOrLostDownloads_andFinishedOrParkedChapters_exit() {
        val failed = entry(1, QueuePhase.Downloading)
        val lost = entry(2, QueuePhase.Downloading)
        val finished = listOf(
            entry(3, QueuePhase.Succeeded, translated = "en"),
            entry(4, QueuePhase.Failed, error = "x"),
            entry(5, QueuePhase.WaitingForWifi),
        )
        val downloads = mapOf("run1" to DownloadFact(running = false, failure = "Download failed: HTTP 404"))
        // A failed download, and one with no work past the set-up grace, are not active.
        assertEquals(RunnerStep.Exit, runnerStep(listOf(failed, lost) + finished, downloads, packsAllowed = false))
        // A waiting download behind them still holds the runner.
        val active = entry(6, QueuePhase.Downloading)
        assertEquals(
            RunnerStep.Wait(active),
            runnerStep(listOf(failed, lost, active) + finished, downloads + ("run6" to DownloadFact(running = true)), packsAllowed = false),
        )
        // Parked chapters run once packs are allowed.
        assertEquals(RunnerStep.Run(finished[2]), runnerStep(listOf(failed, lost) + finished, downloads, packsAllowed = true))
    }

    @Test
    fun runnerStep_waitWithNoDownloadActivityForTwoMinutes_exitsAndKeepsTheEntry() {
        val held = entry(1, QueuePhase.Downloading)
        val entries = listOf(held)
        // Held by its network constraint: enqueued, never running.
        val enqueued = mapOf("run1" to DownloadFact(running = false))

        val start = null.withWaitActivity(entries, enqueued, now = 1_000)
        assertEquals(WaitActivity(mapOf("run1" to DownloadFact(running = false)), at = 1_000), start)
        // Nothing changed: the activity time stays.
        val later = start.withWaitActivity(entries, enqueued, now = 1_000 + RUNNER_WAIT_IDLE_MS - 1)
        assertEquals(start, later)
        assertEquals(RunnerStep.Wait(held), runnerStep(entries, enqueued, packsAllowed = false, later, now = 1_000 + RUNNER_WAIT_IDLE_MS - 1))
        // Two minutes idle: exit. The entry is left as it is, for MarkChapterReady to bring the runner back.
        assertEquals(RunnerStep.Exit, runnerStep(entries, enqueued, packsAllowed = false, later, now = 1_000 + RUNNER_WAIT_IDLE_MS))

        // A running download keeps resetting the clock.
        val running = mapOf("run1" to DownloadFact(running = true))
        val busy = start.withWaitActivity(entries, running, now = 500_000)
        assertEquals(500_000, busy.at)
        assertEquals(900_000, busy.withWaitActivity(entries, running, now = 900_000).at)
        // A changed fact resets it too (a new request joins, or one fails or starts).
        val joined = listOf(held, entry(2, QueuePhase.Downloading))
        val withNew = enqueued + ("run2" to DownloadFact(running = false))
        assertEquals(700_000, start.withWaitActivity(joined, withNew, now = 700_000).at)
        // Without a wait in progress there is no idle exit.
        assertEquals(RunnerStep.Wait(held), runnerStep(entries, enqueued, packsAllowed = false, activity = null, now = Long.MAX_VALUE))
    }

    @Test
    fun holdWhile_keepsAccepted_releasesTheRest() = runTest {
        val held = MutableStateFlow(setOf("old"))
        val kept = held.holdWhile(setOf("a", "b")) {
            assertEquals(setOf("old", "a", "b"), held.value) // held while the FIFO is written
            setOf("a", "other")
        }
        assertEquals(setOf("a"), kept)
        assertEquals(setOf("old", "a"), held.value)
    }

    @Test
    fun holdWhile_writeThrows_releasesAll() = runTest {
        val held = MutableStateFlow(setOf("old"))
        assertFailsWith<IllegalStateException> { held.holdWhile(setOf("a", "b")) { error("disk full") } }
        assertEquals(setOf("old"), held.value)
    }
}
