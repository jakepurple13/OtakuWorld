package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.kmpuiviews.translation.packTimeoutMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ChapterTranslationRunTest {

    private class Translator(var detected: String? = "ja") : TranslationHandler {
        val calls = mutableListOf<String>()
        val pairs = mutableSetOf<Pair<String, String>>()
        val samples = mutableListOf<String>()
        var detectionFailure: Throwable? = null
        var reply: suspend (String) -> String = { "$it!" }

        override suspend fun translate(text: String, source: String, target: String): String {
            calls += text
            pairs += source to target
            return reply(text)
        }

        override suspend fun detectLanguage(text: String): String? {
            samples += text
            detectionFailure?.let { throw it }
            return detected
        }

        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) =
            error("Not used")

        override suspend fun translate(textToTranslate: String): String = error("Not used")
        override fun clear() = Unit
    }

    private class Packs(var missing: List<TranslatorPack> = emptyList()) : LanguagePacks {
        var checks = 0
        val downloads = mutableListOf<String>()
        var onDownload: suspend (onBytes: (Long) -> Unit) -> Unit = {}

        override suspend fun missing(source: String, target: String): List<TranslatorPack> {
            checks++
            return missing
        }

        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
            downloads += pack.id
            onDownload(onBytes)
            missing = missing - pack
        }
    }

    private class Store(private val memory: NovelTranslationStore = MemoryNovelTranslationStore()) : NovelTranslationStore by memory {
        val saves = mutableListOf<SavedChapter>()
        var failing = false

        override suspend fun save(chapter: SavedChapter) {
            if (failing) throw IllegalStateException("disk full")
            // Suspends like the disk does, so a cancelled caller doesn't get to write
            yield()
            saves += chapter
            memory.save(chapter)
        }

        suspend fun saved(target: String = "en") = memory.load("item", "c1", target)
    }

    private val translator = Translator()
    private val packs = Packs()
    private val store = Store()
    private var wifi: Boolean? = null
    private var position = ReadPosition(0, Int.MAX_VALUE)

    private fun blocks(vararg texts: String, from: Int = 0) =
        texts.mapIndexed { i, text -> TranslatableBlock(from + i, "$text#0", text) }

    private fun chapter(blocks: List<TranslatableBlock>) =
        ChapterTranslationRun("item", "c1", blocks, translator, packs, store, onWifi = { wifi })

    private suspend fun ChapterTranslationRun.start(source: String? = "ja", target: String = "en") =
        run(source, target) { position }

    private fun ChapterTranslationRun.state(index: Int) = block(index).value

    private fun done(text: String, edited: Boolean = false) = BlockState.Done(text, edited)

    private fun saved(vararg texts: Pair<String, SavedBlock>, source: String = "ja", complete: Boolean = false) = SavedChapter(
        itemUrl = "item",
        chapterUrl = "c1",
        source = source,
        target = "en",
        blocks = texts.associate { (key, block) -> "$key#0" to block },
        complete = complete,
    )

    /** Every status the run goes through. */
    private fun TestScope.statuses(run: ChapterTranslationRun): List<RunStatus?> = mutableListOf<RunStatus?>().also { seen ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { run.status.toList(seen) }
    }

    @Test
    fun `next block follows the reader`() {
        val pending = (0..9).toMutableList()
        val order = generateSequence { nextBlock(pending, ReadPosition(first = 4, limit = 8))?.also { pending -= it } }
        assertEquals(listOf(4, 5, 6, 7, 0, 1, 2, 3, 8, 9), order.toList())
        assertNull(nextBlock(emptyList(), ReadPosition(0, 0)))
    }

    @Test
    fun `the run moves with the reader and takes the title at minus one`() = runTest {
        translator.reply = { if (it == "b") position = ReadPosition(3, 10); it.uppercase() }
        position = ReadPosition(1, 10)
        val run = chapter(listOf(TranslatableBlock(-1, "title-1", "title")) + blocks("a", "b", "c", "d", "e"))

        run.start()

        assertEquals(listOf("b", "d", "e", "title", "a", "c"), translator.calls)
        assertEquals(done("TITLE"), run.state(-1))
        assertEquals("TITLE", store.saved()?.blocks?.get("title-1")?.text)
        assertNull(run.state(99))
    }

    @Test
    fun `blocks finish one by one and are saved`() = runTest {
        val gate = CompletableDeferred<Unit>()
        translator.reply = { if (it == "b") gate.await(); "$it!" }
        val run = chapter(blocks("a", "b"))
        val seen = statuses(run)

        val job = launch { run.start() }
        runCurrent()

        assertEquals(done("a!"), run.state(0))
        assertEquals(BlockState.Working, run.state(1))
        assertEquals(saved("a" to SavedBlock("a!")), store.saved())

        gate.complete(Unit)
        job.join()

        assertEquals(saved("a" to SavedBlock("a!"), "b" to SavedBlock("b!"), complete = true), store.saved())
        assertEquals(listOf(null, RunStatus.Translating(1, 2), RunStatus.Translating(2, 2), RunStatus.Finished), seen)
        assertNull(run.found.value)
        assertEquals(setOf("ja" to "en"), translator.pairs)
    }

    @Test
    fun `a second run only translates what is missing`() = runTest {
        store.save(saved("a" to SavedBlock("saved a"), "gone" to SavedBlock("old")))
        val run = chapter(blocks("a", "b", "c"))
        val seen = statuses(run)

        run.start()

        assertEquals(listOf("b", "c"), translator.calls)
        assertEquals(done("saved a"), run.state(0))
        assertEquals(listOf(null, RunStatus.Translating(2, 3), RunStatus.Translating(3, 3), RunStatus.Finished), seen)
        // The paragraph that is gone isn't written back
        assertEquals(setOf("a#0", "b#0", "c#0"), store.saved()?.blocks?.keys)

        run.start()
        assertEquals(2, translator.calls.size)
        assertEquals(RunStatus.Finished, run.status.value)
    }

    @Test
    fun `a fully saved chapter opens without a translator, packs or detection`() = runTest {
        val whole = saved("a" to SavedBlock("saved a"), complete = true).copy(detected = true)
        store.save(whole)
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack"))

        for (source in listOf(null, "ja")) {
            val run = chapter(blocks("a"))
            run.start(source)
            assertEquals(done("saved a"), run.state(0))
            assertEquals(RunStatus.Finished, run.status.value)
            assertEquals("ja".takeIf { source == null }, run.found.value)
        }

        assertEquals(emptyList(), translator.calls + translator.samples)
        assertEquals(0, packs.checks)
        assertEquals(listOf(whole), store.saves)
    }

    @Test
    fun `saved text shows before the packs are there`() = runTest {
        store.save(saved("a" to SavedBlock("saved a")))
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack"))
        packs.onDownload = { awaitCancellation() }
        val run = chapter(blocks("a", "b"))

        val job = launch { run.start(source = null) }
        runCurrent()

        assertEquals(done("saved a"), run.state(0))
        assertIs<RunStatus.DownloadingPack>(run.status.value)
        job.cancelAndJoin()
        assertNull(run.status.value)
    }

    @Test
    fun `cancelling keeps finished blocks and leaves none working`() = runTest {
        translator.reply = { if (it == "c") awaitCancellation(); delay(100); "$it!" }
        val run = chapter(blocks("a", "b", "c"))

        val job = launch { run.start() }
        advanceTimeBy(300)
        assertEquals(BlockState.Working, run.state(2))
        assertEquals(saved("a" to SavedBlock("a!")), store.saved())
        job.cancelAndJoin()

        assertEquals(done("b!"), run.state(1))
        assertNull(run.state(2))
        assertNull(run.status.value)
        // b wasn't saved yet when the run was cancelled
        assertEquals(saved("a" to SavedBlock("a!"), "b" to SavedBlock("b!")), store.saved())

        translator.reply = { "$it!" }
        run.start()
        assertEquals(RunStatus.Finished, run.status.value)
    }

    @Test
    fun `a run saves at most once a second and always at its end`() = runTest {
        translator.reply = { delay(130); "$it!" }
        val run = chapter(blocks(*Array(25) { "p$it" }))

        run.start()

        assertEquals(3_250, currentTime)
        assertEquals(listOf(1, 8, 16, 24, 25), store.saves.map { it.blocks.size })
        assertTrue(store.saves.last().complete)
    }

    @Test
    fun `a save that fails doesn't stop the run`() = runTest {
        store.failing = true
        val run = chapter(blocks("a", "b"))

        run.start()
        assertEquals(RunStatus.Finished, run.status.value)

        store.failing = false
        run.start()
        assertEquals(true, store.saved()?.complete)
    }

    @Test
    fun `one failure is marked and the rest carries on`() = runTest {
        translator.reply = { if (it == "b") error("no") else "$it!" }
        val run = chapter(blocks("a", "b", "c"))

        run.start()

        assertEquals(BlockState.Failed, run.state(1))
        assertEquals(done("c!"), run.state(2))
        assertEquals(RunStatus.Incomplete(1), run.status.value)
        assertEquals(saved("a" to SavedBlock("a!"), "c" to SavedBlock("c!")), store.saved())

        // Only clearFailures lets it run again
        translator.reply = { "$it!" }
        run.start()
        assertEquals(RunStatus.Incomplete(1), run.status.value)
        run.clearFailures()
        assertNull(run.state(1))
        run.start()
        assertEquals(listOf("a", "b", "c", "b"), translator.calls)
        assertEquals(RunStatus.Finished, run.status.value)
        assertEquals(true, store.saved()?.complete)
    }

    @Test
    fun `three failures in a row stop the run`() = runTest {
        translator.reply = { error("no") }
        val run = chapter(blocks("a", "b", "c", "d"))

        run.start()

        assertEquals(listOf("a", "b", "c"), translator.calls)
        assertEquals(true, assertIs<RunStatus.Stopped>(run.status.value).retryable)
        assertEquals(listOf(BlockState.Failed, BlockState.Failed, BlockState.Failed, null), (0..3).map { run.state(it) })
        assertNull(store.saved())
    }

    @Test
    fun `a success between failures resets the count`() = runTest {
        translator.reply = { if (it == "c") "$it!" else error("no") }
        val run = chapter(blocks("a", "b", "c", "d", "e"))

        run.start()

        assertEquals(5, translator.calls.size)
        assertEquals(RunStatus.Incomplete(4), run.status.value)
    }

    @Test
    fun `an unavailable translator stops at once with its message`() = runTest {
        translator.reply = { throw TranslatorUnavailable("Ollama isn't running", retryable = true) }
        val run = chapter(blocks("a", "b"))

        run.start()

        assertEquals(listOf("a"), translator.calls)
        assertEquals(RunStatus.Stopped("Ollama isn't running", retryable = true), run.status.value)
        // The block wasn't at fault, so a retry takes it again
        assertNull(run.state(0))
    }

    @Test
    fun `a translation that takes over 90 seconds is a failure`() = runTest {
        translator.reply = { if (it == "a") delay(91.seconds) else delay(89.seconds); "$it!" }
        val run = chapter(blocks("a", "b"))

        run.start()

        assertEquals(BlockState.Failed, run.state(0))
        assertEquals(done("b!"), run.state(1))
        assertEquals(179_000, currentTime)
        assertEquals(RunStatus.Incomplete(1), run.status.value)
    }

    @Test
    fun `the detected language is used once per chapter`() = runTest {
        translator.detected = "ja-JP"
        translator.reply = { if (it == "b") error("no") else "$it!" }
        val run = chapter(blocks("a", "b"))

        run.start(source = null)
        run.clearFailures()
        run.start(source = null)

        assertEquals(listOf("a\nb"), translator.samples)
        assertEquals(setOf("ja" to "en"), translator.pairs)
        assertEquals("ja", run.found.value)
    }

    @Test
    fun `another detected language drops unedited saved text`() = runTest {
        store.save(saved("a" to SavedBlock("saved a"), "b" to SavedBlock("mine", edited = true)))
        translator.detected = "zh"
        val run = chapter(blocks("a", "b", "c"))

        run.start(source = null)

        assertEquals(listOf("a", "c"), translator.calls)
        assertEquals(done("mine", edited = true), run.state(1))
        assertEquals("zh", store.saved()?.source)
    }

    @Test
    fun `auto-detect after a stated language checks a finished chapter`() = runTest {
        for (reopened in listOf(false, true)) {
            var run = chapter(blocks("a", "b"))
            run.start(source = "ko")
            run.edit(1, "mine")
            if (reopened) run = chapter(blocks("a", "b")).also { it.start(source = "ko") }
            translator.calls.clear()
            translator.samples.clear()

            run.start(source = null)

            assertEquals(1, translator.samples.size)
            assertEquals(listOf("a"), translator.calls)
            assertEquals("ja" to "en", translator.pairs.last())
            assertEquals(done("mine", edited = true), run.state(1))
            assertEquals("ja", store.saved()?.source)
            assertEquals(RunStatus.Finished, run.status.value)

            // Known now
            run.start(source = null)
            assertEquals(1, translator.samples.size)
            store.delete("item", "c1", "en")
        }
    }

    @Test
    fun `auto-detect finding the stated language changes nothing`() = runTest {
        val run = chapter(blocks("a"))
        run.start(source = "ja")
        val checks = packs.checks
        run.start(source = null)
        assertEquals(1, translator.samples.size)
        assertEquals(listOf("a"), translator.calls)
        assertEquals(checks, packs.checks)
        assertEquals(RunStatus.Finished, run.status.value)
    }

    @Test
    fun `auto-detect that fails on a finished chapter says so`() = runTest {
        val run = chapter(blocks("a"))
        run.start(source = "ko")
        translator.detectionFailure = IllegalStateException("no")
        run.start(source = null)
        assertIs<RunStatus.Stopped>(run.status.value)
        assertEquals(done("a!"), run.state(0))
        translator.detectionFailure = null
        run.start(source = null)
        assertEquals(listOf("a", "a"), translator.calls)
        assertEquals("ja", store.saved()?.source)
    }

    @Test
    fun `an Error stops the run with a message`() = runTest {
        translator.reply = { if (it == "b") throw OutOfMemoryError("no") else "$it!" }
        val run = chapter(blocks("a", "b", "c"))
        run.start()
        assertEquals(true, assertIs<RunStatus.Stopped>(run.status.value).retryable)
        assertEquals(listOf("a", "b"), translator.calls)
        assertEquals(done("a!"), run.state(0))
        assertNull(run.state(1))

        val undetected = chapter(blocks("d"))
        translator.detectionFailure = OutOfMemoryError("no")
        undetected.start(source = null)
        assertIs<RunStatus.Stopped>(undetected.status.value)
    }

    @Test
    fun `another source or target on the same run starts from what is usable`() = runTest {
        val run = chapter(blocks("a", "b"))
        run.start()
        run.edit(1, "mine")

        run.start(source = "zh")
        assertEquals(listOf("a", "b", "a"), translator.calls)
        assertEquals(done("mine", edited = true), run.state(1))

        run.start(source = "zh", target = "fr")
        assertEquals(done("b!"), run.state(1))
        assertEquals("mine", store.saved("en")?.blocks?.get("b#0")?.text)
        assertEquals("b!", store.saved("fr")?.blocks?.get("b#0")?.text)
    }

    @Test
    fun `edits of text that isn't there stay with their target and through another source`() = runTest {
        val mine = "gone" to SavedBlock("mine", edited = true)
        store.save(saved("a" to SavedBlock("saved a"), "old" to SavedBlock("old"), mine, complete = true))
        val run = chapter(blocks("a"))

        run.start()
        assertEquals(saved("a" to SavedBlock("saved a"), mine, complete = true), store.saved())

        run.start(source = "zh")
        assertEquals(saved("a" to SavedBlock("a!"), mine, source = "zh", complete = true), store.saved())

        run.start(source = "zh", target = "fr")
        assertEquals(setOf("a#0"), store.saved("fr")?.blocks?.keys)
        run.start(source = "zh")
        assertEquals(setOf("a#0", "gone#0"), store.saved()?.blocks?.keys)
    }

    @Test
    fun `the target language is left alone`() = runTest {
        translator.detected = "en-US"
        val run = chapter(blocks("a"))

        run.start(source = null)
        assertEquals(RunStatus.SameLanguage, run.status.value)
        run.start(source = "en")
        assertEquals(RunStatus.SameLanguage, run.status.value)

        assertEquals(emptyList(), translator.calls)
        assertEquals(0, packs.checks)
        assertEquals(emptyList(), store.saves)
    }

    @Test
    fun `an unknown language asks`() = runTest {
        translator.detected = null
        val run = chapter(blocks("a"))

        run.start(source = null)

        assertEquals(RunStatus.UnknownLanguage, run.status.value)
        assertEquals(emptyList(), translator.calls)
    }

    @Test
    fun `packs download before the first block, with progress when sized`() = runTest {
        packs.missing = listOf(TranslatorPack("lib", "Offline translator", bytes = 100), TranslatorPack("ja", "Japanese pack"))
        packs.onDownload = { onBytes ->
            assertEquals(emptyList(), translator.calls)
            onBytes(50)
            delay(1.seconds)
        }
        val run = chapter(blocks("a"))
        val seen = statuses(run)

        run.start()

        assertEquals(listOf("lib", "ja"), packs.downloads)
        assertEquals(
            listOf(
                null,
                RunStatus.DownloadingPack("Offline translator", 0f),
                RunStatus.DownloadingPack("Offline translator", 0.5f),
                RunStatus.DownloadingPack("Japanese pack", null),
                RunStatus.Translating(1, 1),
                RunStatus.Finished,
            ),
            seen,
        )
    }

    @Test
    fun `a pack that can't be had stops the run with its message`() = runTest {
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack", bytes = 10))
        packs.onDownload = { throw TranslatorPackUnavailable("No route", retryable = false) }
        val run = chapter(blocks("a"))

        run.start()

        assertEquals(RunStatus.Stopped("No route", retryable = false), run.status.value)
        assertEquals(emptyList(), translator.calls)
    }

    @Test
    fun `no Wi-Fi waits and says so`() = runTest {
        wifi = false
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack"))
        val run = chapter(blocks("a"))

        val job = launch { run.start() }
        advanceTimeBy(10.minutes)
        assertEquals(RunStatus.WaitingForWifi("Japanese pack"), run.status.value)
        assertEquals(emptyList(), packs.downloads)

        wifi = true
        job.join()
        assertEquals(RunStatus.Finished, run.status.value)
    }

    @Test
    fun `a sized pack doesn't wait for Wi-Fi`() = runTest {
        wifi = false
        packs.missing = listOf(TranslatorPack("lib", "Offline translator", bytes = 100))
        val run = chapter(blocks("a"))

        run.start()

        assertEquals(RunStatus.Finished, run.status.value)
    }

    @Test
    fun `a pack that never arrives stops after three minutes`() = runTest {
        val pack = TranslatorPack("ja", "Japanese pack")
        packs.missing = listOf(pack)
        packs.onDownload = { awaitCancellation() }
        val run = chapter(blocks("a"))

        run.start()

        assertEquals(3.minutes.inWholeMilliseconds, currentTime)
        assertEquals(RunStatus.Stopped(packTimeoutMessage(pack), retryable = true), run.status.value)
    }

    @Test
    fun `a pack that keeps reporting may take longer than three minutes`() = runTest {
        packs.missing = listOf(TranslatorPack("lib", "Offline translator", bytes = 100))
        packs.onDownload = { onBytes -> repeat(5) { delay(2.minutes); onBytes(it * 20L) } }
        val run = chapter(blocks("a"))

        run.start()

        assertEquals(RunStatus.Finished, run.status.value)
    }

    @Test
    fun `a long block is sent in parts and joined`() = runTest {
        val sentence = "x".repeat(1_500) + "."
        translator.reply = { " " + it.takeLast(3) + " " }
        val run = chapter(blocks("$sentence $sentence", "${"字".repeat(1_500)}。${"字".repeat(1_500)}。"))

        run.start()
        assertEquals(listOf(sentence, sentence), translator.calls.take(2))
        assertEquals(done("xx. xx."), run.state(0))
        assertEquals(done("字字。 字字。"), run.state(1))

        // Chinese and Japanese put no space between sentences
        run.start(target = "zh")
        assertEquals(done("字字。字字。"), run.state(1))
    }

    @Test
    fun `a part that fails fails the whole block`() = runTest {
        translator.reply = { if (it.startsWith("y")) "" else it }
        val run = chapter(blocks("x".repeat(1_500) + ". " + "y".repeat(1_500) + "."))

        run.start()

        assertEquals(BlockState.Failed, run.state(0))
    }

    @Test
    fun `an edit is kept by retry and dropped by retranslate`() = runTest {
        translator.reply = { if (it == "b") error("no") else "$it!" }
        val run = chapter(blocks("a", "b"))
        run.start()

        run.edit(0, "mine")
        assertEquals("mine", store.saved()?.blocks?.get("a#0")?.text)

        translator.reply = { "$it?" }
        run.clearFailures()
        run.start()
        assertEquals(done("mine", edited = true), run.state(0))

        assertNull(run.retranslate(0))
        assertEquals(done("a?"), run.state(0))
        assertEquals(SavedBlock("a?"), store.saved()?.blocks?.get("a#0"))
    }

    @Test
    fun `an edit of a failed block completes the chapter`() = runTest {
        translator.reply = { if (it == "b") error("no") else "$it!" }
        val run = chapter(blocks("a", "b"))
        run.start()

        run.edit(1, "mine")

        assertEquals(RunStatus.Finished, run.status.value)
        assertEquals(true, store.saved()?.complete)
    }

    @Test
    fun `a retranslation that fails keeps the text and says why`() = runTest {
        val run = chapter(blocks("a"))
        run.start()
        run.edit(0, "mine")

        translator.reply = { throw TranslatorUnavailable("Ollama isn't running", retryable = true) }
        assertEquals(RunStatus.Stopped("Ollama isn't running", retryable = true), run.retranslate(0))
        assertEquals(done("mine", edited = true), run.state(0))
        assertEquals(SavedBlock("mine", edited = true), store.saved()?.blocks?.get("a#0"))
        assertEquals(RunStatus.Finished, run.status.value)

        translator.reply = { awaitCancellation() }
        val job = launch { run.retranslate(0) }
        runCurrent()
        assertEquals(BlockState.Working, run.state(0))
        job.cancelAndJoin()
        assertEquals(done("mine", edited = true), run.state(0))
    }

    @Test
    fun `retranslating fetches a pack that is gone`() = runTest {
        store.save(saved("a" to SavedBlock("saved a"), complete = true))
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack"))
        packs.onDownload = { delay(1.seconds) }
        val run = chapter(blocks("a"))
        run.start()
        val seen = statuses(run)

        assertNull(run.retranslate(0))

        assertEquals(done("a!"), run.state(0))
        assertEquals(listOf(RunStatus.Finished, RunStatus.DownloadingPack("Japanese pack", null), RunStatus.Finished), seen)
    }

    @Test
    fun `an edit made while its block is translated wins`() = runTest {
        val gate = CompletableDeferred<Unit>()
        translator.reply = { gate.await(); "$it!" }
        val run = chapter(blocks("a", "b"))
        val job = launch { run.start() }
        runCurrent()

        run.edit(0, "mine")
        gate.complete(Unit)
        job.join()

        assertEquals(done("mine", edited = true), run.state(0))
        assertEquals(done("b!"), run.state(1))
        assertEquals(SavedBlock("mine", edited = true), store.saved()?.blocks?.get("a#0"))
    }

    @Test
    fun `retranslate waits for the block in progress, not the run`() = runTest {
        translator.reply = { delay(1.seconds); "$it${translator.calls.size}" }
        val run = chapter(blocks("a", "b", "c", "d"))
        val job = launch { run.start() }
        advanceTimeBy(1_500)

        run.retranslate(0)

        assertEquals(3_000, currentTime)
        assertEquals(listOf("a", "b", "a"), translator.calls.take(3))
        assertEquals(done("a3"), run.state(0))
        job.join()
        assertEquals(RunStatus.Finished, run.status.value)
        assertEquals("a3", store.saved()?.blocks?.get("a#0")?.text)
    }

    @Test
    fun `a save while a block is retranslated keeps its text`() = runTest {
        val run = chapter(blocks("a", "b"))
        run.start()
        run.edit(0, "mine")
        translator.reply = { awaitCancellation() }
        val job = launch { run.retranslate(0) }
        runCurrent()
        assertEquals(BlockState.Working, run.state(0))

        run.edit(1, "mine too")

        assertEquals(
            saved("a" to SavedBlock("mine", edited = true), "b" to SavedBlock("mine too", edited = true), complete = true),
            store.saved(),
        )
        assertEquals(RunStatus.Finished, run.status.value)
        job.cancelAndJoin()
        assertEquals(done("mine", edited = true), run.state(0))
    }

    @Test
    fun `the same language as the new target shows nothing and leaves the other target's file`() = runTest {
        val run = chapter(blocks("a", "b"))
        run.start()
        run.edit(0, "mine")
        val english = store.saved("en")

        run.start(source = "ja", target = "ja")
        assertEquals(RunStatus.SameLanguage, run.status.value)
        assertNull(run.state(0))
        run.edit(0, "not shown, so not kept")
        assertEquals(english, store.saved("en"))
        assertNull(store.saved("ja"))

        run.start()
        assertEquals(done("mine", edited = true), run.state(0))
        assertEquals(listOf("a", "b"), translator.calls)
    }

    @Test
    fun `a wrong From that is the target loses nothing`() = runTest {
        val run = chapter(blocks("a"))
        run.start()

        run.start(source = "en")
        assertNull(run.state(0))
        run.start(source = "ja")

        assertEquals(done("a!"), run.state(0))
        assertEquals(listOf("a"), translator.calls)
        assertEquals(1, store.saves.size)
    }

    @Test
    fun `finishing a stopped chapter by hand finishes it`() = runTest {
        translator.reply = { error("no") }
        val run = chapter(blocks("a", "b", "c"))
        run.start()
        assertIs<RunStatus.Stopped>(run.status.value)

        run.edit(0, "mine")
        run.edit(1, "mine")
        assertIs<RunStatus.Stopped>(run.status.value)
        translator.reply = { "$it!" }
        run.retranslate(2)

        assertEquals(RunStatus.Finished, run.status.value)
        assertEquals(true, store.saved()?.complete)
    }

    @Test
    fun `calls from many threads leave a whole chapter`() = runTest {
        val names = Array(500) { "p$it" }
        val run = chapter(blocks(*names))
        translator.reply = { yield(); "$it!" }

        withContext(Dispatchers.Default) {
            val scope: CoroutineScope = this
            val jobs = mutableListOf(scope.launch { run.start() })
            // Edits need the first load
            run.block(0).first { it is BlockState.Done }
            jobs += scope.launch { run.start() }
            repeat(50) { i ->
                jobs += scope.launch { run.retranslate(i) }
                jobs += scope.launch { run.edit(100 + i, "mine $i") }
            }
            jobs.forEach { it.join() }
        }

        assertEquals(RunStatus.Finished, run.status.value)
        val chapter = assertNotNull(store.saved())
        assertTrue(chapter.complete)
        names.forEachIndexed { i, name ->
            val state = assertIs<BlockState.Done>(run.state(i))
            assertEquals(if (i in 100..149) "mine ${i - 100}" else "$name!", state.text)
            assertEquals(state.text, chapter.blocks["$name#0"]?.text)
        }
    }
}
