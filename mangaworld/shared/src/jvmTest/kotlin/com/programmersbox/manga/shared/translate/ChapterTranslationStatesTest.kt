package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Failed
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.None
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Queued
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Translated
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Translating
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.sharedcomponents.notifier.BannerKind
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChapterTranslationStatesTest {

    // ---- mergeTranslationStates (pure) ----

    @Test
    fun mergeTranslationStates_queueBeatsStored() {
        val states = mergeTranslationStates(
            chapters = listOf("a", "b", "c"),
            queue = mapOf("a" to Translating(3, 10), "b" to Queued(downloading = true), "c" to Failed("Nope")),
            stored = mapOf("a" to "en", "b" to "en", "c" to "en"),
        )
        assertEquals(mapOf("a" to Translating(3, 10), "b" to Queued(true), "c" to Failed("Nope")), states)
    }

    @Test
    fun mergeTranslationStates_storedTranslatedShownForDownloaded() {
        val states = mergeTranslationStates(listOf("a", "b"), queue = emptyMap(), stored = mapOf("b" to "es"))
        assertEquals(None, states["a"])
        assertEquals(Translated("es"), states["b"])
    }

    @Test
    fun mergeTranslationStates_notDownloaded_none() {
        val states = mergeTranslationStates(listOf("a"), queue = emptyMap(), stored = emptyMap())
        assertEquals(mapOf<String, ChapterTranslationUiState>("a" to None), states)
    }

    @Test
    fun mergeTranslationStates_finishedQueueRow_defersToTheStore() {
        // A finished run whose download was deleted shows nothing; one stored in "es" shows ES.
        val states = mergeTranslationStates(
            chapters = listOf("gone", "kept"),
            queue = mapOf("gone" to Translated("en"), "kept" to Translated("en")),
            stored = mapOf("kept" to "es"),
        )
        assertEquals(None, states["gone"])
        assertEquals(Translated("es"), states["kept"])
    }

    @Test
    fun storedTargets_completeStoresOnly() {
        val root = createTempDirectory("stored").toFile().apply { deleteOnExit() }
        fun store(name: String, complete: Boolean) = File(root, name).also {
            it.mkdirs()
            ChapterStore(it.path).run {
                begin(ChapterTranslationInfo(chapterUrl = name, itemUrl = "i", source = "ja", target = "en-us", pages = 2))
                if (complete) finish(emptyList())
            }
        }
        val done = store("done", complete = true)
        val half = store("half", complete = false)
        val bare = File(root, "bare").apply { mkdirs() }
        assertEquals(
            mapOf("u1" to "en-us"),
            storedTargets(mapOf("u1" to done.path, "u2" to half.path, "u3" to bare.path)),
        )
    }

    // ---- ChapterTranslateRequests ----

    private class Rig(scope: TestScope, val setup: FakeChapterSetup = FakeChapterSetup()) {
        val queue = FakeChapterQueue()
        val notifier = DefaultInAppNotifier(scope.backgroundScope)
        val requests = ChapterTranslateRequests(
            queue = queue,
            setup = setup,
            notifier = notifier,
            scope = scope.backgroundScope,
            io = StandardTestDispatcher(scope.testScheduler),
        )

        fun banners() = notifier.banners.value.map { it.title }

        fun successes() = notifier.banners.value.filter { it.kind == BannerKind.Success }.map { it.title to it.subtitle }
    }

    @Test
    fun request_ready_enqueuesAtOnce_skippingQueuedRunningAndTranslated() = runTest {
        val rig = Rig(this, FakeChapterSetup(stored = mapOf(chapter(3).url to "en", chapter(4).url to "es")))
        rig.queue.rows.value = listOf(
            ChapterTranslateProgress(chapter(1).url, "Chapter 1", "M", Translating(1, 5)),
            ChapterTranslateProgress(chapter(2).url, "Chapter 2", "M", Failed("x")),
        )
        rig.requests.request((1..5).map(::chapter), "M", "https://m")
        runCurrent()

        // 1 is running, 3 is already in English; 2 (failed) and 4 (stored in Spanish) go again.
        assertEquals(listOf(listOf(chapter(2).url, chapter(4).url, chapter(5).url) to jaEn), rig.queue.enqueued)
        assertNull(rig.requests.prompt.value)
        assertEquals(listOf("Translating 3 chapters" to "Japanese → English · skipped 2"), rig.successes())
    }

    @Test
    fun request_everyChapterAlreadyInTarget_bannerOnly() = runTest {
        val rig = Rig(this, FakeChapterSetup(stored = mapOf(chapter(22).url to "en", chapter(23).url to "en")))
        rig.requests.request(listOf(chapter(22)), "M", "https://m")
        runCurrent()
        rig.requests.request(listOf(chapter(22), chapter(23)), "M", "https://m")
        runCurrent()

        assertTrue(rig.queue.enqueued.isEmpty())
        assertNull(rig.requests.prompt.value)
        assertEquals(setOf("Chapter 22 is already in English", "2 chapters are already in English"), rig.banners().toSet())
    }

    @Test
    fun request_allRunning_nothingHappens() = runTest {
        val rig = Rig(this)
        rig.queue.rows.value = listOf(ChapterTranslateProgress(chapter(1).url, "Chapter 1", "M", Queued()))
        rig.requests.request(listOf(chapter(1)), "M", "https://m")
        runCurrent()
        assertTrue(rig.queue.enqueued.isEmpty())
        assertNull(rig.requests.prompt.value)
        assertTrue(rig.banners().isEmpty())
    }

    @Test
    fun request_runningAndTranslated_nothingLeft_noBanner() = runTest {
        // Not every requested chapter is done (one is running), so the skip stays silent.
        val rig = Rig(this, FakeChapterSetup(stored = mapOf(chapter(2).url to "en")))
        rig.queue.rows.value = listOf(ChapterTranslateProgress(chapter(1).url, "Chapter 1", "M", Translating(1, 5)))
        rig.requests.request(listOf(chapter(1), chapter(2)), "M", "https://m")
        runCurrent()
        assertTrue(rig.queue.enqueued.isEmpty())
        assertTrue(rig.banners().isEmpty(), "${rig.banners()}")
    }

    @Test
    fun request_firstTime_holdsPrompt_confirmEnqueuesAndMarksSeen() = runTest {
        val rig = Rig(this, FakeChapterSetup(seen = false))
        rig.requests.request(listOf(chapter(1), chapter(2)), "M", "https://m")
        runCurrent()

        val prompt = assertNotNull(rig.requests.prompt.value)
        assertEquals(listOf(ChapterGroup(listOf(chapter(1), chapter(2)), "M", "https://m")), prompt.groups)
        assertEquals(jaEn, prompt.pair)
        assertTrue(prompt.ready)
        assertTrue(rig.queue.enqueued.isEmpty())

        rig.requests.confirm()
        runCurrent()
        assertNull(rig.requests.prompt.value)
        assertEquals(listOf(listOf(chapter(1).url, chapter(2).url) to jaEn), rig.queue.enqueued)
        assertTrue(rig.setup.seen)

        // Seen and ready: the next request skips the prompt.
        rig.requests.request(listOf(chapter(3)), "M", "https://m")
        runCurrent()
        assertNull(rig.requests.prompt.value)
        assertEquals(2, rig.queue.enqueued.size)
    }

    @Test
    fun request_seenButSomethingMissing_promptsAgain() = runTest {
        val setup = FakeChapterSetup(missing = listOf(modelFile("det.onnx")))
        val rig = Rig(this, setup)
        rig.requests.request(listOf(chapter(1)), "M", "https://m")
        runCurrent()
        assertFalse(assertNotNull(rig.requests.prompt.value).ready)

        rig.requests.dismiss()
        setup.missing = emptyList()
        setup.engine = false
        rig.requests.request(listOf(chapter(1)), "M", "https://m")
        runCurrent()
        assertFalse(assertNotNull(rig.requests.prompt.value).engineReady)

        rig.requests.confirm()
        assertTrue(rig.queue.enqueued.isEmpty(), "Translate does nothing while something is missing")
    }

    @Test
    fun download_progressThenMissingRechecked_promptBecomesReady() = runTest {
        val det = modelFile("det.onnx")
        val setup = FakeChapterSetup(missing = listOf(det), seen = false)
        val rig = Rig(this, setup)
        rig.requests.request(listOf(chapter(1)), "M", "https://m")
        runCurrent()

        rig.requests.download(det)
        runCurrent()
        assertEquals(0f, rig.requests.modelProgress.value[det.name])
        setup.downloads.emit(ModelDownload.Progress(det.name, 0.5f))
        runCurrent()
        assertEquals(0.5f, rig.requests.modelProgress.value[det.name])

        setup.missing = emptyList()
        setup.downloads.emit(ModelDownload.Done)
        runCurrent()
        assertTrue(assertNotNull(rig.requests.prompt.value).ready)
        assertTrue(rig.requests.modelProgress.value.isEmpty())
    }

    @Test
    fun download_failed_rowCanStartAgain_withMessage() = runTest {
        val det = modelFile("det.onnx")
        val setup = FakeChapterSetup(missing = listOf(det))
        val rig = Rig(this, setup)
        rig.requests.request(listOf(chapter(1)), "M", "https://m")
        runCurrent()
        rig.requests.download(det)
        runCurrent()
        setup.downloads.emit(ModelDownload.Failed(det.name, "HTTP 503"))
        runCurrent()

        assertEquals("Couldn't download det.onnx: HTTP 503", rig.requests.modelError.value)
        assertTrue(rig.requests.modelProgress.value.isEmpty())
        assertFalse(assertNotNull(rig.requests.prompt.value).ready)
    }

    @Test
    fun download_throws_clearsProgress_showsError() = runTest {
        val det = modelFile("det.onnx")
        val setup = FakeChapterSetup(missing = listOf(det)).apply { downloadThrows = IllegalStateException("disk full") }
        val rig = Rig(this, setup)
        rig.requests.request(listOf(chapter(1)), "M", "https://m")
        runCurrent()
        rig.requests.download(det)
        runCurrent()

        assertEquals("Couldn't download det.onnx: disk full", rig.requests.modelError.value)
        assertTrue(rig.requests.modelProgress.value.isEmpty())
    }

    @Test
    fun modelError_clearedOnDismiss_andOnANewPrompt() = runTest {
        val det = modelFile("det.onnx")
        val setup = FakeChapterSetup(missing = listOf(det))
        val rig = Rig(this, setup)
        suspend fun failDownload() {
            rig.requests.request(listOf(chapter(1)), "M", "https://m")
            runCurrent()
            rig.requests.download(det)
            runCurrent()
            setup.downloads.emit(ModelDownload.Failed(det.name, "HTTP 503"))
            runCurrent()
            assertNotNull(rig.requests.modelError.value)
        }

        failDownload()
        rig.requests.dismiss()
        assertNull(rig.requests.modelError.value)

        failDownload()
        rig.requests.request(listOf(chapter(2)), "M", "https://m")
        runCurrent()
        assertEquals(listOf(chapter(2)), assertNotNull(rig.requests.prompt.value).groups.single().chapters)
        assertNull(rig.requests.modelError.value)
    }

    @Test
    fun setLanguages_notReadyUntilModelsChecked() = runTest {
        val ko = listOf(modelFile("ko"))
        val rig = Rig(this, FakeChapterSetup(pair = autoEn, missingBySource = mapOf("ko" to ko)))
        rig.requests.request(listOf(chapter(1)), "M", "https://m", pick = true)
        runCurrent()
        assertTrue(assertNotNull(rig.requests.prompt.value).ready)

        rig.requests.setLanguages("KO", "en")
        val checking = assertNotNull(rig.requests.prompt.value)
        assertEquals(ChapterPair("ko", "en", LetterStyle()), checking.pair)
        assertFalse(checking.ready, "not ready before the models are checked again")
        rig.requests.confirm()
        assertTrue(rig.queue.enqueued.isEmpty())

        runCurrent()
        val checked = assertNotNull(rig.requests.prompt.value)
        assertFalse(checked.checking)
        assertEquals(ko, checked.missing)
        assertFalse(checked.ready)
    }

    @Test
    fun setLanguages_checkFails_clearsChecking_andSurfacesError() = runTest {
        val setup = FakeChapterSetup(pair = autoEn)
        val rig = Rig(this, setup)
        rig.requests.request(listOf(chapter(1)), "M", "https://m", pick = true)
        runCurrent()
        setup.missingThrows = IllegalStateException("offline")

        rig.requests.setLanguages("ko", "en")
        assertTrue(assertNotNull(rig.requests.prompt.value).checking)
        runCurrent()

        assertFalse(assertNotNull(rig.requests.prompt.value).checking)
        assertEquals("Couldn't check the models: offline", rig.requests.modelError.value)
    }

    @Test
    fun setLanguages_autoDetectSource_isNull_andReadyAfterCheck() = runTest {
        val rig = Rig(this, FakeChapterSetup(pair = autoEn))
        rig.requests.request(listOf(chapter(1)), "M", "https://m", pick = true)
        runCurrent()
        rig.requests.setLanguages("all", "ES_mx")
        runCurrent()
        val prompt = assertNotNull(rig.requests.prompt.value)
        assertEquals(ChapterPair(null, "es-mx", LetterStyle()), prompt.pair)
        assertTrue(prompt.ready)
    }

    @Test
    fun confirm_reSkipsAgainstPickedTarget() = runTest {
        val rig = Rig(this, FakeChapterSetup(pair = autoEn, stored = mapOf(chapter(1).url to "es")))
        rig.requests.request(listOf(chapter(1), chapter(2)), "M", "https://m", pick = true)
        runCurrent()
        rig.requests.setLanguages(null, "es")
        runCurrent()
        rig.requests.confirm()
        runCurrent()

        val picked = ChapterPair(null, "es", LetterStyle())
        assertEquals(listOf(listOf(chapter(2).url) to picked), rig.queue.enqueued)
        val (title, subtitle) = rig.successes().single()
        assertEquals("Translating 1 chapter", title)
        assertTrue(subtitle.orEmpty().endsWith("· skipped 1"), "$subtitle")
    }

    @Test
    fun chapterTranslateScope_failureIsLogged_scopeKeepsWorking() = runTest {
        val scope = chapterTranslateScope("test")
        scope.launch { error("boom") }.join()
        assertTrue(scope.isActive)
        assertEquals(1, scope.async { 1 }.await())
        scope.cancel()
    }

    @Test
    fun observeStates_queueRowsAndStores_readAgainOnlyOnDiskOrStateKindChange() = runTest {
        val setup = FakeChapterSetup(stored = mapOf(chapter(2).url to "en"))
        val rig = Rig(this, setup)
        val disk = MutableStateFlow<Any>(0)
        var latest: Map<String, ChapterTranslationUiState> = emptyMap()
        rig.requests.observeStates(listOf(chapter(1), chapter(2)), "M", disk)
            .onEach { latest = it }
            .launchIn(backgroundScope)
        runCurrent()
        assertEquals(mapOf(chapter(1).url to None, chapter(2).url to Translated("en")), latest)
        assertEquals(1, setup.storedReads)

        rig.queue.rows.value = listOf(ChapterTranslateProgress(chapter(1).url, "Chapter 1", "M", Translating(1, 4)))
        runCurrent()
        rig.queue.rows.value = listOf(ChapterTranslateProgress(chapter(1).url, "Chapter 1", "M", Translating(2, 4)))
        runCurrent()
        assertEquals(Translating(2, 4), latest[chapter(1).url])
        assertEquals(2, setup.storedReads, "a page tick doesn't read the stores")

        setup.stored += chapter(1).url to "en"
        rig.queue.rows.value = listOf(ChapterTranslateProgress(chapter(1).url, "Chapter 1", "M", Translated("en")))
        runCurrent()
        assertEquals(Translated("en"), latest[chapter(1).url])

        disk.value = 1
        runCurrent()
        assertEquals(4, setup.storedReads)
    }

    @Test
    fun cancel_goesToTheQueue() = runTest {
        val rig = Rig(this)
        rig.requests.cancel(chapter(1).url)
        assertEquals(listOf(chapter(1).url), rig.queue.cancelled)
    }
}

