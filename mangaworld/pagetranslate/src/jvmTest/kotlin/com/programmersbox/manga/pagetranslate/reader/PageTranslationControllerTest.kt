package com.programmersbox.manga.pagetranslate.reader

import androidx.datastore.core.DataStore
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import kotlin.test.assertNotNull
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.UserReader
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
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

        /** When set, each page ends with NoReader for this language after Finding. */
        var noReader: String? = null

        /** When set, each page emits whatever is sent here after Finding, until a Done. */
        var feed: Channel<PageStage>? = null

        fun done(url: String, target: String = "en", style: LetterStyle = LetterStyle()) =
            PageStage.Done(
                PageResult(url, 1, 1, lang, target, emptyList(), style = style),
                if (target == "en") "$dir/r-$url.png" else "$dir/r-$url-$target.png",
                "$dir/c-$url.png",
            )

        /** Pages whose only text is outside balloons: with the SFX switch off, re-lettering leaves nothing. */
        val onlySfx = mutableSetOf<String>()

        /** The style each [reletter] was asked for, in order. */
        val reletterStyles = mutableListOf<LetterStyle>()

        fun reletter(url: String, source: String?, target: String, style: LetterStyle): Flow<PageStage>? {
            if (url !in cachedReadings) return null
            return flow {
                reletters += url to target
                reletterStyles += style
                emit(PageStage.Translating(emptyList(), 1, 1, done = 0, total = 0))
                emit(if (!style.sfx && url in onlySfx) PageStage.NoText else done(url, target, style))
            }
        }

        val chapterLangs = mutableListOf<String?>()

        /** Per page: the language its Found stage reports, and whether it was really detected. Pages not listed emit no Found. */
        val found = mutableMapOf<String, Pair<String, Boolean>>()

        val targets = mutableListOf<String>()
        val runStyles = mutableListOf<LetterStyle>()
        val freshRuns = mutableListOf<String>()

        /** Pages re-lettered from their cached reading, and the target each got. */
        val reletters = mutableListOf<Pair<String, String>>()

        /** Pages with a cached reading, so [reletter] can re-letter them. */
        val cachedReadings = mutableSetOf<String>()

        fun run(url: String, image: PixelImage, source: String?, chapterLang: String?, target: String, style: LetterStyle, fresh: Boolean): Flow<PageStage> = flow {
            started += url
            runStyles += style
            targets += target
            if (fresh) freshRuns += url
            sources += source
            chapterLangs += chapterLang
            emit(PageStage.Finding)
            noReader?.let {
                emit(PageStage.NoReader(it))
                return@flow
            }
            if (source == null) found[url]?.let { (l, d) -> emit(PageStage.Found(emptyList(), 1, 1, l, d)) }
            if (throwCancel) throw CancellationException("foreign")
            if (throwOom) throw OutOfMemoryError("page too big")
            feed?.let { stages ->
                for (stage in stages) {
                    emit(stage)
                    if (stage is PageStage.Done) return@flow
                }
            }
            emit(if (hold) gates.getOrPut(url) { CompletableDeferred() }.await() else done(url, target, style))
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
        isTranslatedChapterPage: suspend (String) -> Boolean = { false },
        trimCache: suspend () -> Unit = {},
        lookup: ReaderLookup = ReaderLookup(UserReaderStore(tmp().absolutePath)),
        settings: NewSettingsHandling = NewSettingsHandling(MemoryStore(target)),
    ): PageTranslationController {
        val client = HttpClient(MockEngine {
            requests++
            respond("a", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "1"))
        })
        return PageTranslationController(
            runPage = runner::run,
            reletterPage = runner::reletter,
            editPage = { _, _, _, _ -> null },
            retranslateBubbleAt = { _, _, _ -> null },
            packs = packs,
            models = ModelStore(client, modelsDir.absolutePath, manifest, "https://example.invalid/"),
            lookup = lookup,
            prefs = prefs,
            settings = settings,
            scope = backgroundScope,
            available = available,
            engineReady = engineReady,
            loadImage = { PixelImage(1, 1, IntArray(1)) },
            io = StandardTestDispatcher(testScheduler),
            isTranslatedChapterPage = isTranslatedChapterPage,
            trimCache = trimCache,
            trimScope = backgroundScope,
        )
    }

    @Test
    fun translatedChapterPage_turnsOnForTheSession_notSaved() = runTest {
        val runner = Runner()
        val prefs = seenPrefs("another") // "item" has no saved title yet
        val c = controller(runner, prefs = prefs, isTranslatedChapterPage = { it == "p0" })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        assertTrue(c.enabled.value)
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
        assertNull(runBlocking { prefs.get("item") })
        // Saving the pair for the title does not save "on" either.
        c.setLanguages("ja", "en", remember = true)
        runCurrent()
        assertFalse(runBlocking { prefs.get("item") }!!.enabled)
    }

    @Test
    fun autoOn_endsInAnUntranslatedChapter_andComesBackInAnotherTranslatedOne() = runTest {
        val runner = Runner()
        val prefs = seenPrefs()
        val c = controller(runner, prefs = prefs, isTranslatedChapterPage = { it == "p0" || it == "r0" })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        assertTrue(c.enabled.value)
        runner.started.clear()
        c.onPageVisible(listOf("q0", "q1"), 0) // untranslated
        runCurrent()
        assertFalse(c.enabled.value)
        assertTrue(runner.started.isEmpty())
        assertNull(c.pageState("q0").value)
        assertFalse(runBlocking { prefs.get("item") }!!.enabled)
        c.onPageVisible(listOf("r0", "r1"), 0) // another translated chapter
        runCurrent()
        assertTrue(c.enabled.value)
        assertEquals(listOf("r0", "r1"), runner.started)
    }

    @Test
    fun autoOn_staysOnInAnotherTranslatedChapter() = runTest {
        val runner = Runner()
        val c = controller(runner, isTranslatedChapterPage = { it == "p0" || it == "r0" })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        c.onPageVisible(listOf("r0", "r1"), 0)
        runCurrent()
        assertTrue(c.enabled.value)
        assertEquals(listOf("p0", "p1", "p2", "r0", "r1"), runner.started)
    }

    @Test
    fun userToggledOn_staysOnAcrossChapters() = runTest {
        val runner = Runner()
        val c = controller(runner) // no chapter is translated
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        c.onPageVisible(listOf("q0", "q1"), 0)
        runCurrent()
        assertTrue(c.enabled.value)
        assertEquals("q1", runner.started.last())
    }

    @Test
    fun translatedChapterPage_isAskedOncePerChapter() = runTest {
        val asked = mutableListOf<String>()
        val c = controller(Runner(), isTranslatedChapterPage = { asked += it; false })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        c.onPageVisible(urls, 1)
        c.onPageVisible(urls, 2)
        runCurrent()
        assertEquals(listOf("p0"), asked)
        c.onPageVisible(listOf("q0", "q1"), 0)
        runCurrent()
        assertEquals(listOf("p0", "q0"), asked)
    }

    @Test
    fun translatedChapterPage_afterUserToggledOff_staysOff() = runTest {
        val runner = Runner()
        val c = controller(runner, isTranslatedChapterPage = { it == "p0" || it == "q0" })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        assertTrue(c.enabled.value)
        c.toggle()
        runCurrent()
        assertFalse(c.enabled.value)
        c.onPageVisible(listOf("q0", "q1"), 0) // another translated chapter
        runCurrent()
        assertFalse(c.enabled.value)
    }

    @Test
    fun translatedChapterPage_setupNeeded_staysOff() = runTest {
        val noModels = tmp() // no model files: they would have to be downloaded
        val runner = Runner()
        val c = controller(runner, modelsDir = noModels, isTranslatedChapterPage = { true })
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        assertFalse(c.enabled.value)
        assertTrue(runner.started.isEmpty())
    }

    @Test
    fun ordinaryPage_neverTurnsOn() = runTest {
        val runner = Runner()
        val c = controller(runner)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        assertFalse(c.enabled.value)
        assertTrue(runner.started.isEmpty())
        assertNull(c.pageState("p0").value)
    }

    @Test
    fun close_trimsCache() = runTest {
        var trims = 0
        val c = controller(Runner(), trimCache = { trims++ })
        c.open("item", "ja")
        runCurrent()
        assertEquals(0, trims)
        c.close()
        runCurrent()
        assertEquals(1, trims)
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
    fun controllerSetupNeedNoReader() = runTest {
        val runner = Runner()
        val c = controller(runner)
        c.open("item", "ko")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertFalse(c.enabled.value)
        assertEquals(SetupNeed.NoReader("ko"), c.needsSetup.value)
        assertTrue(runner.started.isEmpty())
    }

    @Test
    fun setupNeedNoReader_beforeTheFirstRunStep() = runTest {
        val c = controller(Runner(), prefs = TitlePrefs(File(tmp(), "prefs.json").absolutePath))
        c.open("item", "ko")
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.NoReader("ko"), c.needsSetup.value)
    }

    @Test
    fun setupNeedNoReader_filesMissing_whenTheUserReadersFilesAreMissing() = runTest {
        val store = UserReaderStore(tmp().absolutePath)
        store.save(
            UserReader(
                id = "r", name = "Mine", languages = listOf("ko"), model = "readers/r/m.onnx", dictionary = "readers/r/d.txt",
                modelBytes = 1, dictionaryBytes = 1, modelSha256 = "0123456789abcdef", source = ReaderSource.Files,
                addedAt = 1, updatedAt = 1,
            ),
        )
        val c = controller(Runner(), lookup = ReaderLookup(store))
        c.open("item", "ko")
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.NoReader("ko", filesMissing = true), c.needsSetup.value)
        assertEquals(0, requests)
    }

    /** Sources state Filipino and Norwegian Bokmål/Nynorsk; the built-in reader reads them as tl and no. */
    @Test
    fun statedAliases_areCoveredByTheBuiltInReader() = runTest {
        for ((stated, lang) in listOf("fil" to "tl", "nb" to "no", "nn-NO" to "no")) {
            val c = controller(Runner())
            c.open("item", stated)
            c.toggle()
            runCurrent()
            assertFalse(c.needsSetup.value is SetupNeed.NoReader, "stated $stated")
            assertEquals(lang, c.languages.value?.titleSource, "stated $stated")
            c.close()
        }
    }

    /** A reader for [languages] whose files are on the disk under [dir]. */
    private fun savedReader(store: UserReaderStore, dir: File, id: String, vararg languages: String) {
        File(dir, "readers/$id").mkdirs()
        File(dir, "readers/$id/m.onnx").writeText("a")
        File(dir, "readers/$id/d.txt").writeText("a")
        store.save(
            UserReader(
                id = id, name = "Reader $id", languages = languages.toList(), model = "readers/$id/m.onnx",
                dictionary = "readers/$id/d.txt", modelBytes = 1, dictionaryBytes = 1, modelSha256 = "0123456789abcdef",
                source = ReaderSource.Files, addedAt = 1, updatedAt = 1,
            ),
        )
    }

    @Test
    fun readerAdded_noReaderPagesForItsLanguage_readAgain() = runTest {
        val dir = tmp()
        val store = UserReaderStore(dir.absolutePath)
        val runner = Runner().apply { noReader = "ko" }
        val c = controller(runner, lookup = ReaderLookup(store))
        c.open("item", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(PageStage.NoReader("ko"), c.pageState("p0").value)
        val firstRuns = runner.started.size
        runner.noReader = null

        // A reader for another language changes nothing.
        savedReader(store, dir, "ru", "ru")
        runCurrent()
        assertEquals(PageStage.NoReader("ko"), c.pageState("p0").value)
        assertEquals(firstRuns, runner.started.size)

        // Adding Korean to a reader's languages reads the window again, with no retry.
        store.setLanguages("ru", listOf("ru", "ko"))
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p0").value)
        assertEquals(2, runner.started.count { it == "p0" })
        assertEquals("Reader ru", c.fromRows.value.single { it.code == "ko" }.readerName)
    }

    @Test
    fun readerAdded_whileOff_noReaderPageRunsAtTheNextToggle() = runTest {
        val dir = tmp()
        val store = UserReaderStore(dir.absolutePath)
        val runner = Runner().apply { noReader = "ko" }
        val c = controller(runner, lookup = ReaderLookup(store))
        c.open("item", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        c.toggle()
        runCurrent()
        runner.noReader = null
        val runs = runner.started.size

        savedReader(store, dir, "k", "ko")
        runCurrent()
        assertEquals(runs, runner.started.size)
        c.toggle()
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p0").value)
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
    fun firstRun_listsTheTranslatorsPacks_andNoneWhenTheyFail() = runTest {
        val wanted = listOf(TranslatorPack("library", "Offline translator", 7_700_000), TranslatorPack("ja-en", "Japanese → English model", 30_000_000))
        var fail = false
        val packs = object : LanguagePacks {
            override suspend fun missing(source: String, target: String): List<TranslatorPack> {
                if (fail) throw TranslatorPackUnavailable("Couldn't load the offline model list. Check your connection and retry.", retryable = true)
                return if (source == "ja" && target == "en") wanted else emptyList()
            }

            override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
        }
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.FirstRun(source = "ja", target = "en", missing = emptyList(), packs = wanted), c.needsSetup.value)

        c.dismissSetup()
        fail = true
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.FirstRun(source = "ja", target = "en", missing = emptyList()), c.needsSetup.value)
    }

    /** Packs keyed "source>target"; a source in [gates] waits for its gate, even when cancelled. */
    private class GatedPacks(private val library: TranslatorPack? = null) : LanguagePacks {
        val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
        val asked = mutableListOf<String>()

        fun pack(source: String, target: String) = TranslatorPack("$source-$target", "$source → $target model", 1)

        override suspend fun missing(source: String, target: String): List<TranslatorPack> {
            asked += "$source>$target"
            gates[source]?.let { gate -> kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { gate.await() } }
            return listOfNotNull(library, pack(source, target))
        }

        override suspend fun missingForAnyLanguage(target: String): List<TranslatorPack>? {
            asked += "any>$target"
            return listOfNotNull(library)
        }

        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
    }

    @Test
    fun firstRun_sheetShowsBeforeThePacksArrive() = runTest {
        val packs = GatedPacks().apply { gates["ja"] = CompletableDeferred() }
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.FirstRun(source = "ja", target = "en", missing = emptyList()), c.needsSetup.value)

        packs.gates.getValue("ja").complete(Unit)
        runCurrent()
        assertEquals(listOf(packs.pack("ja", "en")), (c.needsSetup.value as SetupNeed.FirstRun).packs)
    }

    @Test
    fun firstRun_changingFromOrTo_recomputesThePacks() = runTest {
        val packs = GatedPacks()
        val settings = NewSettingsHandling(MemoryStore("en"))
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs, settings = settings)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(listOf(packs.pack("ja", "en")), (c.needsSetup.value as SetupNeed.FirstRun).packs)

        c.pickFirstRunSource("zh")
        runCurrent()
        val picked = c.needsSetup.value as SetupNeed.FirstRun
        assertEquals("ja", picked.source, "the pick is held by the sheet until Start")
        assertEquals(listOf(packs.pack("zh", "en")), picked.packs)

        settings.translationTargetLanguage.set("es")
        runCurrent()
        val retargeted = c.needsSetup.value as SetupNeed.FirstRun
        assertEquals("es", retargeted.target)
        assertEquals(listOf(packs.pack("zh", "es")), retargeted.packs)
    }

    @Test
    fun firstRun_autoDetect_listsOnlyWhatAnyLanguageNeeds_withANote() = runTest {
        val library = TranslatorPack("library", "Offline translator", 7_000_000)
        val packs = GatedPacks(library)
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs)
        c.open("new", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(
            SetupNeed.FirstRun(source = null, target = "en", missing = emptyList(), packs = listOf(library), detectedLanguagePacks = true),
            c.needsSetup.value,
        )
        assertEquals(listOf("any>en"), packs.asked)

        // Picking a language lists its models; going back to Auto-detect drops them again.
        c.pickFirstRunSource("ja")
        runCurrent()
        assertEquals(listOf(library, packs.pack("ja", "en")), (c.needsSetup.value as SetupNeed.FirstRun).packs)
        assertFalse((c.needsSetup.value as SetupNeed.FirstRun).detectedLanguagePacks)
        c.pickFirstRunSource(null)
        runCurrent()
        assertEquals(listOf(library), (c.needsSetup.value as SetupNeed.FirstRun).packs)
        assertTrue((c.needsSetup.value as SetupNeed.FirstRun).detectedLanguagePacks)
    }

    @Test
    fun firstRun_autoDetect_withoutPerLanguageListing_showsNoPacksOrNote() = runTest {
        val packs = object : LanguagePacks {
            override suspend fun missing(source: String, target: String) = listOf(TranslatorPack(source, "$source pack"))
            override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
        }
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs)
        c.open("new", null)
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(SetupNeed.FirstRun(source = null, target = "en", missing = emptyList()), c.needsSetup.value)
    }

    @Test
    fun firstRun_aStaleResultIsDropped() = runTest {
        val packs = GatedPacks().apply { gates["ja"] = CompletableDeferred() }
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()

        c.pickFirstRunSource("zh")
        runCurrent()
        assertEquals(listOf(packs.pack("zh", "en")), (c.needsSetup.value as SetupNeed.FirstRun).packs)

        packs.gates.getValue("ja").complete(Unit)
        runCurrent()
        assertEquals(listOf(packs.pack("zh", "en")), (c.needsSetup.value as SetupNeed.FirstRun).packs)
        assertEquals(listOf("ja>en", "zh>en"), packs.asked)
    }

    @Test
    fun firstRun_dismissOrStart_stopsTheListing() = runTest {
        var cancelled = 0
        val packs = object : LanguagePacks {
            override suspend fun missing(source: String, target: String): List<TranslatorPack> {
                try {
                    CompletableDeferred<Unit>().await()
                } finally {
                    cancelled++
                }
                return emptyList()
            }

            override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
        }
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        c.dismissSetup()
        runCurrent()
        assertEquals(1, cancelled, "dismiss")

        c.toggle()
        runCurrent()
        assertIs<SetupNeed.FirstRun>(c.needsSetup.value)
        c.start()
        runCurrent()
        assertEquals(2, cancelled, "start")
    }

    @Test
    fun firstRun_targetChangedWhileTurningOn_showsTheNewTarget() = runTest {
        val packs = GatedPacks()
        val settings = NewSettingsHandling(MemoryStore("en"))
        var changed = false
        // Changes the global target after the languages were resolved, before the sheet shows.
        val engineReady: suspend () -> Boolean = {
            if (!changed) {
                changed = true
                settings.translationTargetLanguage.set("es")
            }
            true
        }
        val c = controller(Runner(), prefs = seenPrefs(), packs = packs, settings = settings, engineReady = engineReady)
        c.open("new", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        val need = c.needsSetup.value as SetupNeed.FirstRun
        assertEquals("es", need.target)
        assertEquals(listOf(packs.pack("ja", "es")), need.packs)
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
            override suspend fun missing(source: String, target: String) = listOf(source).filter { it == "es" }.map { TranslatorPack(it, "$it pack") }
            override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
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

    // --- Lettering style, Remember, Show original, Retranslate page ---

    @Test
    fun setStyle_size_reLettersWindowFromCache_noRunPage() = runTest {
        val runner = Runner().apply { cachedReadings += urls }
        val c = translatedWindow(runner)
        c.onPageVisible(urls, 1) // p3 is translated too
        runCurrent()
        c.onPageVisible(urls, 0)
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2", "p3"), runner.started)

        c.setStyle(LetterStyle(size = 0.6f))
        runCurrent()
        assertEquals(0.6f, c.style.value?.size)
        assertEquals(listOf("p0", "p1", "p2", "p3"), runner.started) // nothing read again
        assertEquals(listOf("p0", "p1", "p2"), runner.reletters.map { it.first })
        assertEquals(List(3) { LetterStyle(size = 0.6f) }, runner.reletterStyles)
        for (url in urls.take(3)) assertEquals(0.6f, assertIs<PageStage.Done>(c.pageState(url).value).result.style.size)
        // p3 is out of the window: it keeps its old lettering until it is visible.
        assertEquals(LetterStyle(), assertIs<PageStage.Done>(c.pageState("p3").value).result.style)

        c.onPageVisible(urls, 1)
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2", "p3"), runner.reletters.map { it.first })
        assertEquals(0.6f, assertIs<PageStage.Done>(c.pageState("p3").value).result.style.size)
        assertEquals(listOf("p0", "p1", "p2", "p3"), runner.started)
    }

    @Test
    fun setStyle_keepsSameLanguagePages_noNewRun() = runTest {
        val runner = Runner().apply { hold = true; cachedReadings += urls }
        val c = translatedWindow(runner)
        runner.gates.getValue("p0").complete(PageStage.SameLanguage)
        runCurrent()
        runner.gates.getValue("p1").complete(runner.done("p1"))
        runCurrent()
        runner.gates.getValue("p2").complete(runner.done("p2"))
        runCurrent()
        assertEquals(PageStage.SameLanguage, c.pageState("p0").value)

        c.setStyle(LetterStyle(size = 0.6f))
        runCurrent()
        assertEquals(PageStage.SameLanguage, c.pageState("p0").value)
        assertEquals(listOf("p0", "p1", "p2"), runner.started) // nothing read again
        assertEquals(listOf("p1", "p2"), runner.reletters.map { it.first })
    }

    @Test
    fun setStyle_newPagesAreRunWithIt() = runTest {
        val runner = Runner()
        val c = translatedWindow(runner)
        c.setStyle(LetterStyle(size = 0.5f, sfx = false))
        runCurrent()
        c.onPageVisible(urls, 3)
        runCurrent()
        assertEquals(List(3) { LetterStyle(size = 0.5f, sfx = false) }, runner.runStyles.takeLast(3))
    }

    @Test
    fun setStyle_isSavedForTheTitle_andLoadedOnOpen() = runTest {
        val prefs = seenPrefs()
        val c = controller(Runner(), prefs = prefs)
        assertNull(c.style.value)
        c.open("item", "ja")
        runCurrent()
        assertEquals(LetterStyle(), c.style.value)
        c.setStyle(LetterStyle(size = 0.6f, sfx = false))
        runCurrent()
        assertEquals(LetterStyle(size = 0.6f, sfx = false), prefs.get("item")?.style)

        val reopened = controller(Runner(), prefs = prefs)
        reopened.open("item", "ja")
        runCurrent()
        assertEquals(0.6f, reopened.style.value?.size)
        assertEquals(false, reopened.style.value?.sfx)

        // Another title has its own style.
        reopened.open("item2", "ja")
        runCurrent()
        assertEquals(LetterStyle(), reopened.style.value)
    }

    @Test
    fun setStyle_whileOff_savesButRunsNothing() = runTest {
        val prefs = seenPrefs()
        val runner = Runner().apply { cachedReadings += urls }
        val c = translatedWindow(runner, prefs)
        c.toggle()
        runCurrent()
        assertFalse(c.enabled.value)

        c.setStyle(LetterStyle(size = 0.6f))
        runCurrent()
        assertEquals(0.6f, prefs.get("item")?.style?.size)
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
        assertEquals(emptyList(), runner.reletters)

        // Turned back on, the window is re-lettered in the new size.
        c.toggle()
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2"), runner.reletters.map { it.first })
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
    }

    @Test
    fun setStyle_sfxOff_pageWithNothingLeftToLetter_showsTheOriginal() = runTest {
        val runner = Runner().apply { cachedReadings += urls; onlySfx += "p0" }
        val c = translatedWindow(runner)
        assertEquals("file:///tmp/r-p0.png", c.displayUrl("p0"))

        c.setStyle(LetterStyle(sfx = false))
        runCurrent()
        assertEquals(PageStage.NoText, c.pageState("p0").value)
        assertEquals("p0", c.displayUrl("p0")) // not the old lettering

        // Moving away and back doesn't bring the old lettering back either.
        c.onPageVisible(urls, 3)
        runCurrent()
        c.onPageVisible(urls, 0)
        runCurrent()
        assertEquals(PageStage.NoText, c.pageState("p0").value)
        assertEquals("p0", c.displayUrl("p0"))

        // SFX back on: the page has text to letter again.
        c.setStyle(LetterStyle(sfx = true))
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p0").value)
        assertEquals("file:///tmp/r-p0.png", c.displayUrl("p0"))
    }

    @Test
    fun remember_off_clearsTheTitlesPair_keepsTheSessionPair() = runTest {
        val prefs = TitlePrefs(File(tmp(), "prefs.json").absolutePath).apply {
            runBlocking { set("item", TitleTranslation(enabled = true, source = "es", target = "de")) }
        }
        val runner = Runner()
        val c = controller(runner, prefs = prefs)
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        val started = runner.started.toList()

        c.setRemember(false)
        runCurrent()
        assertEquals(TitleTranslation(enabled = true, source = null, target = null, remember = false), prefs.get("item"))
        assertEquals(PageLanguages("es", "de", "en", "ja", false, titleSource = "ja"), c.languages.value) // p0 was read as Japanese
        assertEquals(started, runner.started) // nothing on screen changes

        // Reopened: back to the source's language and the global target.
        val reopened = controller(Runner(), prefs = prefs)
        reopened.open("item", "ja")
        runCurrent()
        assertEquals(PageLanguages("ja", "en", "en", null, false, titleSource = "ja"), reopened.languages.value)
    }

    @Test
    fun remember_on_savesTheCurrentPair() = runTest {
        val prefs = seenPrefs()
        val c = controller(Runner(), prefs = prefs)
        c.open("item", "ja")
        runCurrent()
        c.setLanguages(null, "es", remember = false)
        runCurrent()
        assertEquals(TitleTranslation(enabled = false, source = null, target = null), prefs.get("item"))

        c.setRemember(true)
        runCurrent()
        assertEquals(TitleTranslation(enabled = false, source = TitleTranslation.AUTO_DETECT, target = "es", remember = true), prefs.get("item"))
        assertEquals(PageLanguages(null, "es", "en", null, true, titleSource = "ja"), c.languages.value)

        c.setLanguages("ko", "de", remember = false)
        runCurrent()
        c.setRemember(true)
        runCurrent()
        assertEquals("ko" to "de", prefs.get("item")?.let { it.source to it.target })
    }

    @Test
    fun remember_isLoadedOnOpen() = runTest {
        val prefs = TitlePrefs(File(tmp(), "prefs.json").absolutePath).apply {
            runBlocking {
                set("off", TitleTranslation(enabled = false, source = null, target = null, remember = false))
                set("on", TitleTranslation(enabled = false, source = null, target = null))
            }
        }
        val c = controller(Runner(), prefs = prefs)
        c.open("off", "ja")
        runCurrent()
        assertEquals(false, c.languages.value?.remember)
        c.open("on", "ja")
        runCurrent()
        assertEquals(true, c.languages.value?.remember)
    }

    @Test
    fun showOriginal_ignoredWhileOff_andResetByToggleOffAndOpen() = runTest {
        val c = controller(Runner())
        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        runCurrent()
        c.setShowOriginal(true)
        assertFalse(c.showOriginal.value) // translation is off

        c.toggle()
        runCurrent()
        c.setShowOriginal(true)
        assertTrue(c.showOriginal.value)
        c.setShowOriginal(false)
        assertFalse(c.showOriginal.value)

        c.setShowOriginal(true)
        c.toggle() // off
        assertFalse(c.showOriginal.value)

        c.toggle()
        runCurrent()
        c.setShowOriginal(true)
        c.open("item2", "ja")
        assertFalse(c.showOriginal.value)

        runCurrent()
        c.toggle()
        runCurrent()
        c.setShowOriginal(true)
        c.close()
        assertFalse(c.showOriginal.value)
    }

    @Test
    fun retranslatePage_runsTheVisiblePageFresh() = runTest {
        val runner = Runner().apply { cachedReadings += urls }
        val c = translatedWindow(runner)
        c.retranslatePage("p0")
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2", "p0"), runner.started)
        assertEquals(listOf("p0"), runner.freshRuns)
        assertEquals(emptyList(), runner.reletters)
        assertIs<PageStage.Done>(c.pageState("p0").value)
    }

    @Test
    fun retranslatePage_ignoredForNonVisibleOrRunningPage() = runTest {
        val runner = Runner().apply { hold = true }
        val c = translatedWindow(runner)
        assertEquals(PageStage.Finding, c.pageState("p0").value)

        c.retranslatePage("p0") // still running
        runCurrent()
        assertEquals(listOf("p0"), runner.started)

        for (url in urls.take(3)) {
            runner.gates.getValue(url).complete(runner.done(url))
            runCurrent()
        }
        c.retranslatePage("p1") // not the visible page
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
        assertEquals(emptyList(), runner.freshRuns)

        c.toggle() // off
        c.retranslatePage("p0")
        runCurrent()
        assertEquals(listOf("p0", "p1", "p2"), runner.started)
    }
}
