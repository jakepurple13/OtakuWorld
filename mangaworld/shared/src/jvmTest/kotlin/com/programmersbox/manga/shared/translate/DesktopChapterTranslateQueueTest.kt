package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.chapter.ChapterProgress
import com.programmersbox.manga.pagetranslate.chapter.ChapterRequest
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopChapterTranslateQueueTest {

    private val source = FakeApiService()
    private val pair = ChapterPair(source = "ja", target = "en", style = LetterStyle())

    private fun chapter(n: Int) = KmpChapterModel("Chapter $n", "https://m/$n", "", "https://m", source)

    /** Scripted fakes: every step is logged, and each chapter's download and translation wait for their gate. */
    private class Fakes {
        val log = mutableListOf<String>()
        val downloaded = mutableSetOf<String>()
        val downloadGates = mutableMapOf<String, CompletableDeferred<String?>>()
        val translateGates = mutableMapOf<String, CompletableDeferred<ChapterProgress>>()
        val requests = mutableListOf<ChapterRequest>()

        suspend fun download(c: KmpChapterModel): String? {
            log += "download:${c.name}"
            val error = downloadGates.getOrPut(c.url) { CompletableDeferred() }.await()
            if (error == null) downloaded += c.url
            return error
        }

        fun folderOf(c: KmpChapterModel): String? = if (c.url in downloaded) "/dl/${c.name}" else null

        fun translate(request: ChapterRequest): Flow<ChapterProgress> = flow {
            requests += request
            log += "translate:${request.folder}"
            emit(ChapterProgress.Pages(1, 2))
            emit(translateGates.getOrPut(request.chapterUrl) { CompletableDeferred() }.await())
        }

        fun finishDownload(c: KmpChapterModel, error: String? = null) =
            downloadGates.getOrPut(c.url) { CompletableDeferred() }.complete(error)

        fun finishTranslate(c: KmpChapterModel, end: ChapterProgress = ChapterProgress.Done("en", emptyList())) =
            translateGates.getOrPut(c.url) { CompletableDeferred() }.complete(end)
    }

    private fun TestScope.queue(fakes: Fakes) = DesktopChapterTranslateQueue(
        scope = backgroundScope,
        download = { c, _, _ -> fakes.download(c) },
        folderOf = { c, _ -> fakes.folderOf(c) },
        translate = { request, _ -> fakes.translate(request) },
        pagesOf = { folder -> listOf("file://$folder/000.png", "file://$folder/001.png") },
        io = StandardTestDispatcher(testScheduler),
    )

    private suspend fun DesktopChapterTranslateQueue.states() = observe().first().associate { it.chapterName to it.state }

    @Test
    fun downloadsThenTranslates_inOrder_oneAtATime() = runTest {
        val fakes = Fakes()
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1), chapter(2)), "Starlight Witch", "https://m", pair)
        runCurrent()

        assertEquals(listOf("download:Chapter 1"), fakes.log)
        assertEquals(
            mapOf("Chapter 1" to ChapterTranslationUiState.Queued(downloading = true), "Chapter 2" to ChapterTranslationUiState.Queued()),
            queue.states(),
        )

        fakes.finishDownload(chapter(1))
        runCurrent()
        assertEquals(listOf("download:Chapter 1", "translate:/dl/Chapter 1"), fakes.log)
        assertEquals(ChapterTranslationUiState.Translating(1, 2), queue.states()["Chapter 1"])
        // The second chapter doesn't start downloading while the first translates.
        assertEquals(ChapterTranslationUiState.Queued(), queue.states()["Chapter 2"])
        val request = fakes.requests.single()
        assertEquals(listOf("file:///dl/Chapter 1/000.png", "file:///dl/Chapter 1/001.png"), request.pages)
        assertEquals("https://m/1", request.chapterUrl)
        assertEquals("https://m", request.itemUrl)

        fakes.finishTranslate(chapter(1))
        runCurrent()
        assertEquals(ChapterTranslationUiState.Translated("en"), queue.states()["Chapter 1"])
        assertEquals(listOf("download:Chapter 1", "translate:/dl/Chapter 1", "download:Chapter 2"), fakes.log)

        fakes.finishDownload(chapter(2))
        fakes.finishTranslate(chapter(2))
        runCurrent()
        assertEquals(
            listOf("download:Chapter 1", "translate:/dl/Chapter 1", "download:Chapter 2", "translate:/dl/Chapter 2"),
            fakes.log,
        )
        val rows = queue.observe().first()
        assertEquals(listOf("Chapter 1", "Chapter 2"), rows.map { it.chapterName })
        assertTrue(rows.all { it.state == ChapterTranslationUiState.Translated("en") && it.done == 2 && it.total == 2 })
        assertEquals("Starlight Witch", rows.first().mangaTitle)
    }

    @Test
    fun alreadyDownloaded_skipsDownload() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/3" }
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(3)), "Starlight Witch", "https://m", pair)
        fakes.finishTranslate(chapter(3))
        runCurrent()

        assertEquals(listOf("translate:/dl/Chapter 3"), fakes.log)
        assertEquals(ChapterTranslationUiState.Translated("en"), queue.states()["Chapter 3"])
    }

    @Test
    fun downloadFails_rowFails_nextRuns() = runTest {
        val fakes = Fakes()
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1), chapter(2)), "Starlight Witch", "https://m", pair)
        fakes.finishDownload(chapter(1), error = "HTTP 404")
        runCurrent()

        assertEquals(ChapterTranslationUiState.Failed("HTTP 404"), queue.states()["Chapter 1"])
        assertEquals(ChapterTranslationUiState.Queued(downloading = true), queue.states()["Chapter 2"])
        assertEquals(listOf("download:Chapter 1", "download:Chapter 2"), fakes.log)
    }

    @Test
    fun translationFails_retry_resumesWithKeptPages() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/1" }
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1)), "Starlight Witch", "https://m", pair)
        fakes.finishTranslate(chapter(1), ChapterProgress.Failed("Network timeout on page 2", 1))
        runCurrent()

        val failed = queue.observe().first().single()
        assertEquals(ChapterTranslationUiState.Failed("Network timeout on page 2"), failed.state)
        assertEquals(1, failed.done)

        fakes.translateGates.remove(chapter(1).url)
        queue.retry(chapter(1).url)
        runCurrent()
        // Back in line with its finished page kept, in the same place.
        assertEquals(ChapterTranslationUiState.Translating(1, 2), queue.states()["Chapter 1"])
        fakes.finishTranslate(chapter(1))
        runCurrent()
        assertEquals(ChapterTranslationUiState.Translated("en"), queue.states()["Chapter 1"])
        assertEquals(2, fakes.requests.size)
    }

    @Test
    fun cancel_running_stopsAndRemoves() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/1"; downloaded += "https://m/2" }
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1), chapter(2)), "Starlight Witch", "https://m", pair)
        runCurrent()
        assertEquals(ChapterTranslationUiState.Translating(1, 2), queue.states()["Chapter 1"])

        queue.cancel(chapter(1).url)
        runCurrent()
        // The next chapter starts at once: the cancelled job no longer holds the turn.
        assertEquals(listOf("translate:/dl/Chapter 1", "translate:/dl/Chapter 2"), fakes.log)
        assertEquals(listOf("Chapter 2"), queue.observe().first().map { it.chapterName })
        assertEquals(ChapterTranslationUiState.Translating(1, 2), queue.states()["Chapter 2"])

        // Finishing the cancelled job's gate changes nothing: it was stopped.
        fakes.finishTranslate(chapter(1))
        runCurrent()
        assertEquals(listOf("Chapter 2"), queue.observe().first().map { it.chapterName })
    }

    @Test
    fun errorThrown_chapterFails_queueContinues() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/1"; downloaded += "https://m/2" }
        val queue = DesktopChapterTranslateQueue(
            scope = backgroundScope,
            download = { c, _, _ -> fakes.download(c) },
            folderOf = { c, _ -> fakes.folderOf(c) },
            translate = { request, _ ->
                if (request.chapterUrl == "https://m/1") flow { throw OutOfMemoryError("Java heap space") } else fakes.translate(request)
            },
            pagesOf = { folder -> listOf("file://$folder/000.png") },
            io = StandardTestDispatcher(testScheduler),
        )
        queue.enqueue(listOf(chapter(1), chapter(2)), "Starlight Witch", "https://m", pair)
        fakes.finishTranslate(chapter(2))
        runCurrent()

        assertEquals(ChapterTranslationUiState.Failed("Java heap space"), queue.states()["Chapter 1"])
        assertEquals(ChapterTranslationUiState.Translated("en"), queue.states()["Chapter 2"])
    }

    @Test
    fun cancel_queued_neverRuns() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/1"; downloaded += "https://m/2" }
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1), chapter(2)), "Starlight Witch", "https://m", pair)
        runCurrent()
        queue.cancel(chapter(2).url)
        fakes.finishTranslate(chapter(1))
        runCurrent()

        assertEquals(listOf("translate:/dl/Chapter 1"), fakes.log)
        assertEquals(listOf("Chapter 1"), queue.observe().first().map { it.chapterName })
    }

    @Test
    fun clearFinished_keepsRunning() = runTest {
        val fakes = Fakes().apply { listOf(1, 2, 3, 4).forEach { downloaded += "https://m/$it" } }
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1), chapter(2), chapter(3), chapter(4)), "Starlight Witch", "https://m", pair)
        fakes.finishTranslate(chapter(1))
        fakes.finishTranslate(chapter(2), ChapterProgress.Failed("Network timeout", 1))
        runCurrent()

        queue.clearFinished()
        val rows = queue.observe().first()
        // Failed rows stay for Retry; only translated ones are cleared.
        assertEquals(listOf("Chapter 2", "Chapter 3", "Chapter 4"), rows.map { it.chapterName })
        assertEquals(ChapterTranslationUiState.Translating(1, 2), queue.states()["Chapter 3"])
        assertEquals(ChapterTranslationUiState.Queued(), queue.states()["Chapter 4"])
    }

    @Test
    fun enqueue_runningChapterAgain_isIgnored_finishedOneQueuesAgain() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/1" }
        val queue = queue(fakes)
        queue.enqueue(listOf(chapter(1)), "Starlight Witch", "https://m", pair)
        runCurrent()
        queue.enqueue(listOf(chapter(1)), "Starlight Witch", "https://m", pair)
        runCurrent()
        assertEquals(1, queue.observe().first().size)

        fakes.finishTranslate(chapter(1))
        runCurrent()
        fakes.translateGates.remove(chapter(1).url)
        queue.enqueue(listOf(chapter(1)), "Starlight Witch", "https://m", pair)
        runCurrent()
        assertEquals(listOf(ChapterTranslationUiState.Translating(1, 2)), queue.observe().first().map { it.state })
        assertEquals(2, fakes.requests.size)
    }

    @Test
    fun cancelNow_returnsAfterTheRunningTranslateHasEnded() = runTest {
        val fakes = Fakes().apply { downloaded += "https://m/1" }
        val log = mutableListOf<String>()
        val queue = DesktopChapterTranslateQueue(
            scope = backgroundScope,
            download = { c, _, _ -> fakes.download(c) },
            folderOf = { c, _ -> fakes.folderOf(c) },
            translate = { _, _ ->
                flow {
                    emit(ChapterProgress.Pages(0, 1))
                    try {
                        awaitCancellation()
                    } finally {
                        // Cleanup that suspends, like a store write: cancelNow must wait it out.
                        withContext(NonCancellable) { delay(1_000) }
                        log += "translate ended"
                    }
                }
            },
            pagesOf = { folder -> listOf("file://$folder/000.png") },
            io = StandardTestDispatcher(testScheduler),
        )
        queue.enqueue(listOf(chapter(1)), "Starlight Witch", "https://m", pair)
        runCurrent()
        assertEquals(ChapterTranslationUiState.Translating(0, 1), queue.states()["Chapter 1"])

        queue.cancelNow(chapter(1).url)
        log += "cancelNow returned"

        assertEquals(listOf("translate ended", "cancelNow returned"), log)
        assertTrue(queue.observe().first().isEmpty())
    }
}
