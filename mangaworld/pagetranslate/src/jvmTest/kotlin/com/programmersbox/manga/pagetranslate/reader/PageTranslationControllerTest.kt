package com.programmersbox.manga.pagetranslate.reader

import androidx.datastore.core.DataStore
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.manga.pagetranslate.LanguagePacks
import com.programmersbox.manga.pagetranslate.NoLanguagePacks
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import kotlin.test.assertNotNull
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageTranslationControllerTest {
    private val urls = (0..5).map { "p$it" }

    // One byte "a" per file; its SHA-256 is fixed.
    private val shaA = "ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb"
    private fun file(name: String) = ModelFile(name, 1, shaA, "test")
    private val manifest = ModelManifestSpec(
        detector = listOf(file("det.onnx")),
        bubbles = listOf(file("bub.onnx")),
        japaneseReader = listOf(file("ja.onnx")),
        paddleReader = listOf(file("paddle.onnx")),
        cleaner = listOf(file("clean.onnx")),
    )

    private fun tmp() = createTempDirectory("ptc").toFile().also { it.deleteOnExit() }

    private class MemoryStore(target: String) : DataStore<Settings> {
        private val state = MutableStateFlow(Settings(translationTargetLanguage = target))
        override val data: Flow<Settings> = state
        override suspend fun updateData(transform: suspend (t: Settings) -> Settings): Settings =
            transform(state.value).also { state.value = it }
    }

    /** Fake pipeline: emits Finding, then Done (or waits for the page's gate when [hold]). */
    private class Runner {
        val started = mutableListOf<String>()
        val sources = mutableListOf<String?>()
        val gates = mutableMapOf<String, CompletableDeferred<PageStage>>()
        var hold = false
        var throwCancel = false
        var throwOom = false
        var dir = "/tmp"
        var lang = "ja" // the language Done says the page was in

        /** When set, each page emits whatever is sent here after Finding, until a Done. */
        var feed: Channel<PageStage>? = null

        fun done(url: String, target: String = "en") =
            PageStage.Done(
                PageResult(url, 1, 1, lang, target, emptyList()),
                if (target == "en") "$dir/r-$url.png" else "$dir/r-$url-$target.png",
                "$dir/c-$url.png",
            )

        fun reletter(url: String, source: String?, target: String): Flow<PageStage>? {
            if (url !in cachedReadings) return null
            return flow {
                reletters += url to target
                emit(PageStage.Translating(emptyList(), 1, 1, done = 0, total = 0))
                emit(done(url, target))
            }
        }

        val chapterLangs = mutableListOf<String?>()

        /** Per page: the language its Found stage reports, and whether it was really detected. Pages not listed emit no Found. */
        val found = mutableMapOf<String, Pair<String, Boolean>>()

        val targets = mutableListOf<String>()
        val freshRuns = mutableListOf<String>()

        /** Pages re-lettered from their cached reading, and the target each got. */
        val reletters = mutableListOf<Pair<String, String>>()

        /** Pages with a cached reading, so [reletter] can re-letter them. */
        val cachedReadings = mutableSetOf<String>()

        fun run(url: String, image: PixelImage, source: String?, chapterLang: String?, target: String, fresh: Boolean): Flow<PageStage> = flow {
            started += url
            targets += target
            if (fresh) freshRuns += url
            sources += source
            chapterLangs += chapterLang
            emit(PageStage.Finding)
            if (source == null) found[url]?.let { (l, d) -> emit(PageStage.Found(emptyList(), 1, 1, l, d)) }
            if (throwCancel) throw CancellationException("foreign")
            if (throwOom) throw OutOfMemoryError("page too big")
            feed?.let { stages ->
                for (stage in stages) {
                    emit(stage)
                    if (stage is PageStage.Done) return@flow
                }
            }
            emit(if (hold) gates.getOrPut(url) { CompletableDeferred() }.await() else done(url, target))
        }
    }

    private var requests = 0

    /** Prefs where the test titles were already confirmed, so the first toggle skips the first-run step. */
    private fun seenPrefs(vararg titles: String = arrayOf("item", "item2", "A", "B")) =
        TitlePrefs(File(tmp(), "prefs.json").absolutePath).apply {
            runBlocking { titles.forEach { set(it, TitleTranslation(enabled = false, source = null, target = null)) } }
        }

    private fun TestScope.controller(
        runner: Runner,
        modelsDir: File = tmp().also { dir -> listOf("det", "bub", "ja", "paddle", "clean").forEach { File(dir, "$it.onnx").writeText("a") } },
        prefs: TitlePrefs = seenPrefs(),
        available: Boolean = true,
        target: String = "en",
        engineReady: suspend () -> Boolean = { available },
        packs: LanguagePacks = NoLanguagePacks,
    ): PageTranslationController {
        val client = HttpClient(MockEngine {
            requests++
            respond("a", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "1"))
        })
        return PageTranslationController(
            runPage = runner::run,
            reletterPage = runner::reletter,
            editPage = { _, _, _ -> null },
            retranslatePage = { _, _ -> null },
            packs = packs,
            models = ModelStore(client, modelsDir.absolutePath, manifest, "https://example.invalid/"),
            prefs = prefs,
            settings = NewSettingsHandling(MemoryStore(target)),
            scope = backgroundScope,
            available = available,
            engineReady = engineReady,
            loadImage = { PixelImage(1, 1, IntArray(1)) },
            io = StandardTestDispatcher(testScheduler),
        )
    }

    @Test
    fun toggleOn_runsVisibleAndNext2() = runTest {
        val runner = Runner()
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertTrue(c.enabled.value)
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
        assertIs<PageStage.Done>(c.pageState("p2").value)
        assertNull(c.pageState("p3").value)
    }

    @Test
    fun progressStages_reachPageStateUnchanged() = runTest {
        val feed = Channel<PageStage>(Channel.UNLIMITED)
        val runner = Runner().apply { this.feed = feed }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls.take(1), 0)
        c.toggle()
        runCurrent()
        assertEquals(PageStage.Finding, c.pageState("p0").value)
        val bubbles = listOf(Bubble(0, Box(0f, 0f, 1f, 1f), null, isSfx = false, vertical = false, source = "x"))
        val stages = listOf(
            PageStage.Found(bubbles, 4, 4),
            PageStage.Translating(bubbles, 4, 4, done = 0, total = 1),
            PageStage.Translating(bubbles, 4, 4, done = 1, total = 1),
            PageStage.Lettering,
        )
        for (stage in stages) {
            feed.send(stage)
            runCurrent()
            assertEquals(stage, c.pageState("p0").value)
        }
        feed.send(runner.done("p0"))
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p0").value)
    }

    @Test
    fun autoDetect_laterPagesOfTheChapter_getTheDetectedLanguage() = runTest {
        val runner = Runner().apply { hold = true; lang = "es"; found["p0"] = "es" to true }
        val c = controller(runner)
        c.open("item", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        // p1 and p2 are queued before p0 finishes, but look the language up when they start.
        runner.gates.getValue("p0").complete(runner.done("p0"))
        runCurrent()
        runner.gates.getValue("p1").complete(runner.done("p1"))
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
        assertEquals(listOf(null, "es", "es"), runner.chapterLangs)

        // Another chapter (different first page) starts unknown.
        c.onPageVisible(listOf("q0", "q1"), 0)
        runner.gates.getValue("p2").complete(runner.done("p2"))
        runCurrent()
        assertEquals("q0", runner.started.last())
        assertNull(runner.chapterLangs.last())

        // A new title forgets every chapter.
        runner.gates.clear()
        c.open("item", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals("p0", runner.started.last())
        assertNull(runner.chapterLangs.last())
    }

    @Test
    fun fallbackLanguage_isNeverRemembered_butRealDetectionReplacesIt() = runTest {
        val runner = Runner().apply {
            found["p0"] = "es" to true // really detected: remembered
            found["p1"] = "xx" to false // fell back; must not be written back
            found["p2"] = "xx" to false
            found["p3"] = "fr" to true // really detected: replaces es
        }
        val c = controller(runner)
        c.open("item", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        for (i in 1..4) { c.onPageVisible(urls, i); runCurrent() }
        assertEquals(listOf("p0", "p1", "p2", "p3", "p4"), runner.started.take(5))
        assertEquals(listOf(null, "es", "es", "es", "fr"), runner.chapterLangs.take(5))
    }

    @Test
    fun statedSource_isNeverRememberedAsChapterLanguage() = runTest {
        val runner = Runner().apply { lang = "es" }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(listOf<String?>(null, null, null), runner.chapterLangs)
    }

    @Test
    fun movingOn_cancelsPagesOutsideWindow() = runTest {
        val runner = Runner().apply { hold = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(listOf("p0"), runner.started)
        assertEquals(PageStage.Finding, c.pageState("p0").value)

        c.onPageVisible(urls, 3)
        runCurrent()
        assertEquals(listOf("p0", "p3"), runner.started)
        assertNull(c.pageState("p0").value)

        runner.gates.getValue("p3").complete(runner.done("p3"))
        runCurrent()
        assertEquals(listOf("p0", "p3", "p4"), runner.started)
    }

    @Test
    fun movingBack_visibleRunsBeforeQueuedPrefetch() = runTest {
        val runner = Runner().apply { hold = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 3)
        c.toggle()
        runCurrent()
        assertEquals(listOf("p3"), runner.started)

        // p4 is queued; going back puts p2 on screen and it must run next.
        c.onPageVisible(urls, 2)
        runCurrent()
        runner.gates.getValue("p3").complete(runner.done("p3"))
        runCurrent()
        assertEquals(listOf("p3", "p2"), runner.started)

        runner.gates.getValue("p2").complete(runner.done("p2"))
        runCurrent()
        assertEquals(listOf("p3", "p2", "p4"), runner.started)
    }

    @Test
    fun visiblePageAlreadyRunning_isNotStartedTwice() = runTest {
        val runner = Runner().apply { hold = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        c.onPageVisible(urls, 0)
        c.onPageVisible(urls.take(2), 0)
        runCurrent()
        assertEquals(listOf("p0"), runner.started)
    }

    @Test
    fun toggleOff_cancelsAndRestoresOriginals() = runTest {
        val runner = Runner().apply { hold = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        runner.gates.getValue("p0").complete(runner.done("p0"))
        runCurrent()
        assertEquals("file:///tmp/r-p0.png", c.displayUrl("p0"))
        assertEquals(PageStage.Finding, c.pageState("p1").value)

        c.toggle()
        runCurrent()
        assertFalse(c.enabled.value)
        assertEquals("p0", c.displayUrl("p0"))
        assertNull(c.pageState("p1").value)

        runner.gates.getValue("p1").complete(runner.done("p1"))
        runCurrent()
        assertNull(c.pageState("p1").value)
        assertEquals(listOf("p0", "p1"), runner.started)
    }

    @Test
    fun close_dropsLateResults() = runTest {
        val runner = Runner().apply { hold = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        c.close()
        runner.gates.getValue("p0").complete(runner.done("p0"))
        runCurrent()
        assertFalse(c.pageState("p0").value is PageStage.Done)
        assertEquals("p0", c.displayUrl("p0"))

        c.onPageVisible(urls, 2)
        c.toggle()
        runCurrent()
        assertEquals(listOf("p0"), runner.started)
    }

    @Test
    fun foreignCancellation_marksPageFailed() = runTest {
        val runner = Runner().apply { throwCancel = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls.take(1), 0)
        c.toggle()
        runCurrent()
        assertEquals(PageStage.Failed("Couldn't translate this page."), c.pageState("p0").value)
        // A failed page is not rerun just because it is visible again.
        c.onPageVisible(urls.take(1), 0)
        runCurrent()
        assertEquals(listOf("p0"), runner.started)
    }

    @Test
    fun sourceAll_isAutoDetect() = runTest {
        // Mihon uses "all", "other" and "multi" for sources without one language.
        for (lang in listOf("all", "other", "Multi")) {
            val runner = Runner()
            val c = controller(runner)
            c.open("item", lang)
            c.onPageVisible(urls.take(1), 0)
            c.toggle()
            runCurrent()
            assertEquals(listOf<String?>(null), runner.sources, lang)
        }

        val runner2 = Runner()
        val c2 = controller(runner2)
        c2.open("item2", " JA_jp ")
        c2.onPageVisible(urls.take(1), 0)
        c2.toggle()
        runCurrent()
        assertEquals(listOf<String?>("ja-jp"), runner2.sources)
    }

    @Test
    fun firstToggle_withMissingModels_emitsSetupNeed() = runTest {
        val runner = Runner()
        val c = controller(runner, modelsDir = tmp())
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertFalse(c.enabled.value)
        assertEquals(
            SetupNeed.Models(listOf("det.onnx", "bub.onnx", "ja.onnx", "clean.onnx").map(::file)),
            c.needsSetup.value,
        )
        assertTrue(runner.started.isEmpty())

        // Auto-detect needs both readers.
        val c2 = controller(Runner(), modelsDir = tmp())
        c2.open("item", null)
        c2.toggle()
        runCurrent()
        assertEquals(
            SetupNeed.Models(listOf("det.onnx", "bub.onnx", "ja.onnx", "clean.onnx", "paddle.onnx").map(::file)),
            c2.needsSetup.value,
        )
    }

    @Test
    fun noEngine_andBlankTarget_areSetupNeeds() = runTest {
        val c = controller(Runner(), available = false)
        c.open("item", "ja")
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.NoEngine, c.needsSetup.value)
        assertFalse(c.enabled.value)

        val c2 = controller(Runner(), target = "  ")
        c2.open("item", "ja")
        c2.toggle()
        runCurrent()
        // NewSettingsHandling maps a blank stored target to "en", so blank never reaches us.
        assertTrue(c2.enabled.value)
    }

    @Test
    fun engineConfiguredAfterNoEngine_nextToggleProceeds() = runTest {
        var configured = false
        val c = controller(Runner(), available = true, engineReady = { configured })
        c.open("item", "ja")
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.NoEngine, c.needsSetup.value)
        assertFalse(c.enabled.value)

        // The user sets up a translator in settings and comes back to the same reader.
        configured = true
        c.dismissSetup()
        c.toggle()
        runCurrent()
        assertNull(c.needsSetup.value)
        assertTrue(c.enabled.value)
    }

    @Test
    fun outOfMemory_marksPageFailed() = runTest {
        val runner = Runner().apply { throwOom = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls.take(1), 0)
        c.toggle()
        runCurrent()
        assertIs<PageStage.Failed>(c.pageState("p0").value)
    }

    @Test
    fun downloadModels_isSerialized_andClearsSetupNeed() = runTest {
        val dir = tmp()
        val c = controller(Runner(), modelsDir = dir)
        c.open("item", "ja")
        c.toggle()
        runCurrent()
        assertIs<SetupNeed.Models>(c.needsSetup.value)

        val a = launch { c.downloadModels().toList() }
        val b = launch { c.downloadModels().toList() }
        a.join()
        b.join()
        assertEquals(4, requests)
        assertNull(c.needsSetup.value)
        assertEquals(ModelDownload.Done, c.downloadModels().toList().last())
    }

    @Test
    fun enabledIsRememberedPerTitle() = runTest {
        val prefs = seenPrefs()
        val c = controller(Runner(), prefs = prefs)
        c.open("A", "ja")
        c.toggle()
        runCurrent()
        assertTrue(c.enabled.value)
        c.close()

        val c2 = controller(Runner(), prefs = prefs)
        c2.open("A", "ja")
        runCurrent()
        assertTrue(c2.enabled.value)
        c2.open("B", "ja")
        runCurrent()
        assertFalse(c2.enabled.value)
    }

    @Test
    fun firstToggle_withoutSavedTitle_asksToConfirm_thenStartEnables() = runTest {
        val runner = Runner()
        val prefs = seenPrefs()
        val c = controller(runner, prefs = prefs)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.FirstRun(source = "ja", target = "en", missing = emptyList()), c.needsSetup.value)
        assertFalse(c.enabled.value)
        assertTrue(runner.started.isEmpty())

        c.start()
        runCurrent()
        assertNull(c.needsSetup.value)
        assertTrue(c.enabled.value)
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
        assertNotNull(prefs.get("new"))
    }

    @Test
    fun firstRun_fromPickedInTheSheet_thenStart_runsAndRemembersThePick() = runTest {
        val runner = Runner()
        val prefs = seenPrefs()
        val c = controller(runner, prefs = prefs)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()

        // The sheet's Start: the held From pick, then start, in the same frame.
        c.setLanguages("zh", "en", remember = true)
        c.start()
        runCurrent()
        assertTrue(c.enabled.value)
        assertEquals(listOf<String?>("zh", "zh", "zh"), runner.sources)
        assertEquals(TitleTranslation(enabled = true, source = "zh", target = "en"), prefs.get("new"))
    }

    @Test
    fun firstRun_withMissingModels_startMovesToModels_andIsAskedOnce() = runTest {
        val prefs = seenPrefs()
        val c = controller(Runner(), modelsDir = tmp(), prefs = prefs, available = true)
        c.open("new", null)
        c.toggle()
        runCurrent()
        val missing = listOf("det.onnx", "bub.onnx", "ja.onnx", "clean.onnx", "paddle.onnx").map(::file)
        assertEquals(SetupNeed.FirstRun(source = null, target = "en", missing = missing), c.needsSetup.value)

        c.start()
        runCurrent()
        assertEquals(SetupNeed.Models(missing), c.needsSetup.value)
        assertFalse(c.enabled.value)
        assertNotNull(prefs.get("new"))

        c.dismissSetup()
        assertNull(c.needsSetup.value)
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.Models(missing), c.needsSetup.value)
    }

    @Test
    fun firstRun_noEngineComesFirst() = runTest {
        val c = controller(Runner(), prefs = seenPrefs(), available = false)
        c.open("new", "ja")
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.NoEngine, c.needsSetup.value)
    }

    @Test
    fun retry_rerunsFailedPageInWindow_only() = runTest {
        val runner = Runner().apply { throwCancel = true }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls.take(1), 0)
        c.toggle()
        runCurrent()
        assertIs<PageStage.Failed>(c.pageState("p0").value)

        runner.throwCancel = false
        c.retry("p0")
        runCurrent()
        assertEquals(listOf("p0", "p0"), runner.started)
        assertIs<PageStage.Done>(c.pageState("p0").value)

        // Outside the window: reset, but not run until it is visible.
        runner.throwCancel = true
        c.onPageVisible(urls, 4)
        runCurrent()
        assertIs<PageStage.Failed>(c.pageState("p4").value)
        runner.throwCancel = false
        c.onPageVisible(urls, 0)
        c.retry("p4")
        runCurrent()
        assertNull(c.pageState("p4").value)
        assertEquals(1, runner.started.count { it == "p4" })
    }

    @Test
    fun displayUrl_encodesSpaces() = runTest {
        val runner = Runner().apply { dir = "/Users/me/Library/Application Support" }
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls.take(1), 0)
        c.toggle()
        runCurrent()
        assertEquals("file:///Users/me/Library/Application%20Support/r-p0.png", c.displayUrl("p0"))
    }

    @Test
    fun downloadDone_fromSetup_turnsTranslationOn_evenIfCollectorStopsAtDone() = runTest {
        val runner = Runner()
        val c = controller(runner, modelsDir = tmp())
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertIs<SetupNeed.Models>(c.needsSetup.value)

        // The setup sheet's scope goes away as soon as Done arrives.
        c.downloadModels().first { it == ModelDownload.Done }
        runCurrent()
        assertNull(c.needsSetup.value)
        assertTrue(c.enabled.value)
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
    }

    @Test
    fun downloadDone_withoutSetup_doesNotTurnOn() = runTest {
        val c = controller(Runner(), modelsDir = tmp())
        c.open("item", "ja")
        runCurrent()
        c.downloadModels().toList()
        runCurrent()
        assertFalse(c.enabled.value)
    }

    // --- From / To popover (setLanguages) ---

    /** Turns translation on for "item" (source ja, target en) and lets p0..p2 finish. */
    private fun TestScope.translatedWindow(runner: Runner, prefs: TitlePrefs = seenPrefs()): PageTranslationController {
        val c = controller(runner, prefs = prefs)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        return c
    }

    @Test
    fun newTarget_reletterDonePages_fromCache_withoutReadingAgain() = runTest {
        val runner = Runner().apply { cachedReadings += listOf("p0", "p1", "p2") }
        val c = translatedWindow(runner)
        assertEquals(listOf("p0", "p1", "p2"), runner.started)

        c.setLanguages("ja", "es", remember = true)
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2"), runner.started) // no detect or read
        assertEquals(listOf("p0" to "es", "p1" to "es", "p2" to "es"), runner.reletters)
        assertEquals("es", assertIs<PageStage.Done>(c.pageState("p0").value).result.targetLang)
        assertEquals("file:///tmp/r-p0-es.png", c.displayUrl("p0"))
        assertTrue(c.enabled.value)
    }

    @Test
    fun newTarget_keepsOldLettering_untilThePageIsReletteredWhenVisible() = runTest {
        val runner = Runner().apply { cachedReadings += urls }
        val c = translatedWindow(runner)
        c.onPageVisible(urls, 3)
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2", "p3", "p4", "p5"), runner.started)

        c.setLanguages("ja", "es", remember = false)
        runCurrent()
        // p0 is out of the window: it keeps the English page until it is visible again.
        assertEquals("file:///tmp/r-p0.png", c.displayUrl("p0"))
        assertEquals(listOf("p3", "p4", "p5"), runner.reletters.map { it.first })

        c.onPageVisible(urls, 0)
        runCurrent()
        assertEquals(listOf("p3", "p4", "p5", "p0", "p1", "p2"), runner.reletters.map { it.first })
        assertEquals("file:///tmp/r-p0-es.png", c.displayUrl("p0"))
    }

    @Test
    fun newTarget_withoutCachedReading_runsThePageAgain() = runTest {
        val runner = Runner()
        val c = translatedWindow(runner)
        c.setLanguages("ja", "es", remember = true)
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2", "p0", "p1", "p2"), runner.started)
        assertEquals(listOf("en", "en", "en", "es", "es", "es"), runner.targets)
        assertEquals(emptyList(), runner.freshRuns)
    }

    @Test
    fun newSource_cancelsAndRereadsTheWindow_withoutTheCache() = runTest {
        val runner = Runner().apply { hold = true; cachedReadings += urls }
        val c = translatedWindow(runner)
        assertEquals(listOf("p0"), runner.started)
        assertEquals(PageStage.Finding, c.pageState("p0").value)

        c.setLanguages("ko", "en", remember = true)
        runCurrent()
        assertEquals(listOf("p0", "p0"), runner.started)
        assertEquals(listOf<String?>("ja", "ko"), runner.sources)
        assertEquals(listOf("p0"), runner.freshRuns)
        assertEquals(emptyList(), runner.reletters)

        runner.gates.getValue("p0").complete(runner.done("p0"))
        runCurrent()
        runner.gates.getValue("p1").complete(runner.done("p1"))
        runCurrent()
        assertEquals(listOf("p0", "p0", "p1", "p2"), runner.started)
        assertEquals(listOf("p0", "p1", "p2"), runner.freshRuns)
    }

    @Test
    fun fromChangedToAuto_pagesBeyondTheWindow_areReadAgainToo() = runTest {
        val runner = Runner().apply { cachedReadings += urls }
        val c = translatedWindow(runner)
        assertEquals(emptyList(), runner.freshRuns)

        c.setLanguages(null, "en", remember = true)
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2"), runner.freshRuns)

        // p3..p5 were cached (read as Japanese, the old From) but never in the window: read again too.
        c.onPageVisible(urls, 3)
        runCurrent()
        assertEquals(urls, runner.freshRuns)

        // A target-only change after that re-letters from the cached reading, so edits are kept.
        c.setLanguages(null, "es", remember = true)
        runCurrent()
        assertEquals(urls, runner.freshRuns)
        assertEquals(listOf("p3", "p4", "p5"), runner.reletters.map { it.first })
    }

    @Test
    fun fromChangedToAuto_isForgotten_whenAnotherTitleOpens() = runTest {
        val runner = Runner()
        val c = translatedWindow(runner)
        c.setLanguages(null, "en", remember = true)
        runCurrent()
        val freshRuns = runner.freshRuns.toList()

        c.open("item2", null)
        c.onPageVisible(urls, 3)
        c.toggle()
        runCurrent()
        assertEquals(freshRuns, runner.freshRuns)
    }

    @Test
    fun remember_writesTitlePrefs_andSessionPickDoesNot() = runTest {
        val prefs = seenPrefs()
        val c = translatedWindow(Runner(), prefs)

        c.setLanguages("ko", "es", remember = false)
        runCurrent()
        assertEquals(TitleTranslation(enabled = true, source = null, target = null), prefs.get("item"))
        assertEquals("es", c.languages.value?.target)
        assertEquals(false, c.languages.value?.remember)

        c.setLanguages(null, "de", remember = true)
        runCurrent()
        assertEquals(TitleTranslation(enabled = true, source = TitleTranslation.AUTO_DETECT, target = "de"), prefs.get("item"))
        assertNull(c.languages.value?.source)
        assertEquals("de", c.languages.value?.target)
        assertEquals(listOf("de", "es"), c.recentTargets())
    }

    @Test
    fun explicitFrom_clearsTheChaptersDetectedLanguage() = runTest {
        val runner = Runner().apply { lang = "es"; found["p0"] = "es" to true }
        val c = controller(runner)
        c.open("item", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(listOf(null, "es", "es"), runner.chapterLangs)
        assertEquals("es", c.languages.value?.detected)

        c.setLanguages("fr", "en", remember = false)
        runCurrent()
        // Back to auto-detect: detection starts over instead of reusing "es".
        runner.found.clear()
        c.setLanguages(null, "en", remember = false)
        runCurrent()
        assertEquals(listOf(null, null, null, "fr", "fr", "fr", null, null, null), runner.sources)
        assertEquals(listOf<String?>(null, null, null), runner.chapterLangs.takeLast(3))
    }

    @Test
    fun languagePrecedence_pick_thenTitle_thenSource_thenAutoDetect() = runTest {
        val prefs = TitlePrefs(File(tmp(), "prefs.json").absolutePath).apply {
            runBlocking {
                set("saved", TitleTranslation(enabled = false, source = "ko", target = "de"))
                set("plain", TitleTranslation(enabled = false, source = null, target = null))
            }
        }
        val c = controller(Runner(), prefs = prefs, target = "en")

        c.open("plain", null)
        runCurrent()
        assertEquals(PageLanguages(null, "en", "en", null, true), c.languages.value) // auto-detect, global target

        c.open("plain", "ja")
        runCurrent()
        assertEquals("ja", c.languages.value?.source) // the source's language

        c.open("saved", "ja")
        runCurrent()
        assertEquals("ko" to "de", c.languages.value?.let { it.source to it.target }) // the title's prefs

        c.setLanguages("zh", "fr", remember = false)
        runCurrent()
        assertEquals("zh" to "fr", c.languages.value?.let { it.source to it.target }) // the pick
        assertEquals("en", c.languages.value?.globalTarget)
        assertEquals(TitleTranslation(enabled = false, source = "ko", target = "de"), prefs.get("saved"))
    }

    @Test
    fun packsNeeded_asksTheTranslatorsPacks() = runTest {
        val packs = object : LanguagePacks {
            override suspend fun missing(source: String, target: String) = listOf(source).filter { it == "es" }
            override suspend fun download(code: String) = Unit
        }
        val c = controller(Runner(), packs = packs)
        assertEquals(setOf("es"), c.packsNeeded(listOf("en", "es", "de")))
    }

    @Test
    fun pickWhileTurningOn_isNotOverriddenByTheToggle() = runTest {
        val engine = CompletableDeferred<Boolean>()
        val runner = Runner()
        val c = controller(runner, engineReady = { engine.await() })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle() // resolves en, then waits on the engine check
        runCurrent()
        c.setLanguages("ja", "es", remember = false)
        runCurrent()
        engine.complete(true)
        runCurrent()

        assertTrue(c.enabled.value)
        assertEquals("es", c.languages.value?.target)
        for (url in urls.take(3)) {
            assertEquals("es", assertIs<PageStage.Done>(c.pageState(url).value).result.targetLang)
        }
    }
}
