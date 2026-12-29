package com.programmersbox.manga.pagetranslate.chapter

import androidx.datastore.core.DataStore
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.UserReader
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import com.programmersbox.manga.pagetranslate.stage.Letterer
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import com.programmersbox.manga.pagetranslate.stage.TextDetector
import com.programmersbox.manga.pagetranslate.stage.TextReader
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterTranslatorTest {
    private fun tmp() = createTempDirectory("ct").toFile().also { it.deleteOnExit() }

    private class MemoryStore(target: String) : DataStore<Settings> {
        private val state = MutableStateFlow(Settings(translationTargetLanguage = target))
        override val data: Flow<Settings> = state
        override suspend fun updateData(transform: suspend (t: Settings) -> Settings): Settings =
            transform(state.value).also { state.value = it }
    }

    /** One bubble per page; its text is the page's entry in [texts]. */
    private class Stages(val texts: () -> Map<PixelImage, String>) : StageFactory {
        var detects = 0
        val scripts = mutableListOf<SourceScript>()
        val log = mutableListOf<String>()
        override suspend fun detector() = object : TextDetector {
            override suspend fun detect(image: PixelImage): List<Bubble> {
                detects++; log += "detect"
                return listOf(Bubble(0, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 2f, 2f), false, false, ""))
            }
        }

        override suspend fun reader(script: SourceScript) = object : TextReader {
            override suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> {
                scripts += script; log += "read"
                val text = texts().entries.first { it.key === image }.value
                return bubbles.map { it.copy(source = text) }
            }
        }

        override suspend fun cleaner() = object : Cleaner {
            override suspend fun clean(image: PixelImage, bubbles: List<Bubble>): PixelImage {
                log += "clean"; return image
            }
        }

        override fun letterer() = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float): PixelImage {
                log += "letter"; return clean
            }
        }

        override fun close() = Unit
    }

    private class Translator(var detected: String? = null, var failOn: Set<String> = emptySet(), var unavailable: Exception? = null) : TranslationHandler {
        val calls = mutableListOf<String>()
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String): String {
            calls += text
            unavailable?.let { throw it }
            if (text in failOn) error("translator down")
            return "$target:$text"
        }

        override suspend fun detectLanguage(text: String) = detected
        override fun clear() = Unit
    }

    /** Missing until downloaded; [hang] makes a download never finish. */
    private class Packs(missing: List<String>, val hang: Boolean = false) : LanguagePacks {
        val missing = missing.toMutableList()
        val downloads = mutableListOf<String>()
        override suspend fun missing(source: String, target: String) =
            missing.filter { it == source || it == target }.map { TranslatorPack(it, "$it pack") }
        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
            downloads += pack.id
            if (hang) awaitCancellation()
            missing -= pack.id
        }
    }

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

    /** A downloaded chapter folder with spaces in its path, and its pages' `file://` URLs. */
    private class Chapter(root: File, count: Int) {
        val folder = File(root, "My Manga/Ch 1").apply { mkdirs() }
        val pages = (0 until count).map { "file://" + File(folder, "%03d.png".format(it)).absolutePath.replace(" ", "%20") }
        val store get() = ChapterStore(folder.absolutePath)
        fun request(sourceLang: String? = "ja") = ChapterRequest(folder.absolutePath, pages, "chapter", "item", sourceLang)
    }

    private inner class Setup(
        val scope: TestScope,
        texts: List<String>,
        val translator: Translator = Translator(),
        val packs: LanguagePacks = NoLanguagePacks,
        /** Pages listed here are long strips (not retryable). */
        strips: Set<Int> = emptySet(),
        /** Pages listed here run out of memory while loading. */
        tooLarge: Set<Int> = emptySet(),
        val prefs: TitlePrefs = TitlePrefs(File(tmp(), "titles.json").absolutePath),
        globalTarget: String = "en",
        modelFiles: List<String> = listOf("det", "bub", "ja", "paddle", "clean"),
    ) {
        val chapter = Chapter(tmp(), texts.size)
        val images = chapter.pages.mapIndexed { i, url ->
            url to if (i in strips) PixelImage(1, 10, IntArray(10) { i }) else PixelImage(2, 2, IntArray(4) { i })
        }.toMap()
        val textByImage = chapter.pages.indices.associate { images.getValue(chapter.pages[it]) to texts[it] }
        val stages = Stages { textByImage }
        val cache = PageCache(tmp().absolutePath)
        val stores = PageStores(cache)
        val loads = mutableListOf<String>()
        val io = StandardTestDispatcher(scope.testScheduler)
        val readers = UserReaderStore(tmp().absolutePath)
        val lookup = ReaderLookup(readers)
        val pipeline = PagePipeline(stages, translator, stores, lookup, packs, io)
        val modelsDir = tmp().also { dir -> modelFiles.forEach { File(dir, "$it.onnx").writeText("a") } }
        val translatorUnderTest = ChapterTranslator(
            pipeline = pipeline,
            stores = stores,
            models = ModelStore(HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }), modelsDir.absolutePath, manifest, "https://example.invalid/"),
            lookup = lookup,
            prefs = prefs,
            settings = NewSettingsHandling(MemoryStore(globalTarget)),
            loadImage = { url ->
                loads += url
                if (chapter.pages.indexOf(url) in tooLarge) throw OutOfMemoryError("page too big")
                images.getValue(url)
            },
            io = io,
        )

        fun translate(
            pair: ChapterPair = ChapterPair("ja", "en", LetterStyle()),
            sourceLang: String? = "ja",
            canDownloadPacks: suspend () -> Boolean = { true },
        ) = translatorUnderTest.translate(chapter.request(sourceLang), pair, canDownloadPacks)
    }

    @Test
    fun translatesEveryPage_inOrder_progressCounts_thenStoreComplete() = runTest {
        val s = Setup(this, listOf("あ", "い", "う"))
        val out = s.translate().toList()
        assertEquals(
            listOf(ChapterProgress.Pages(1, 3), ChapterProgress.Pages(2, 3), ChapterProgress.Pages(3, 3), ChapterProgress.Done("en", emptyList())),
            out,
        )
        assertEquals(s.chapter.pages, s.loads)
        assertEquals(listOf("あ", "い", "う"), s.translator.calls)
        val info = assertNotNull(s.chapter.store.info())
        assertTrue(info.complete)
        assertEquals("en", info.target)
        assertEquals("ja", info.source)
        assertEquals(3, info.pages)
        assertEquals("chapter", info.chapterUrl)
        assertEquals("item", info.itemUrl)
        s.chapter.pages.forEach { assertNotNull(s.chapter.store.cache.get(it, "en")) }
        s.chapter.pages.forEach { assertNull(s.cache.reading(it)) } // never in the app cache
        assertTrue(File(s.chapter.folder, ".translated/.nomedia").exists())
    }

    @Test
    fun resume_skipsPagesAlreadyInStore() = runTest {
        val s = Setup(this, listOf("あ", "fail", "う"), translator = Translator(failOn = setOf("fail")))
        assertEquals(ChapterProgress.Failed("Couldn't translate this page.", 1), s.translate().toList().last())
        assertEquals(2, s.stages.detects)

        s.translator.failOn = emptySet()
        s.stages.detects = 0
        val out = s.translate().toList()
        assertEquals(
            listOf(ChapterProgress.Pages(1, 3), ChapterProgress.Pages(2, 3), ChapterProgress.Pages(3, 3), ChapterProgress.Done("en", emptyList())),
            out,
        )
        assertEquals(2, s.stages.detects) // pages 2 and 3 only: page 1 came from the store
        assertTrue(assertNotNull(s.chapter.store.info()).complete)
    }

    @Test
    fun retryableFailure_stops_keepsFinishedPages_storeIncomplete() = runTest {
        val s = Setup(this, listOf("あ", "fail", "う"), translator = Translator(failOn = setOf("fail")))
        val out = s.translate().toList()
        assertEquals(listOf(ChapterProgress.Pages(1, 3), ChapterProgress.Failed("Couldn't translate this page.", 1)), out)
        assertEquals(s.chapter.pages.take(2), s.loads) // page 3 never started
        assertNotNull(s.chapter.store.cache.get(s.chapter.pages[0], "en"))
        val info = assertNotNull(s.chapter.store.info())
        assertFalse(info.complete)
    }

    @Test
    fun translatorUnavailable_stopsChapter_notDone() = runTest {
        val message = "The offline translator couldn't start on this computer (no glibc). Pick Ollama or Custom in Settings → Translation."
        val translator = Translator(unavailable = TranslatorUnavailable(message))
        val s = Setup(this, listOf("あ", "い", "う"), translator = translator)
        val out = s.translate().toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.Failed(message, 0)), out)
        assertEquals(1, translator.calls.size) // later pages never started
        assertFalse(assertNotNull(s.chapter.store.info()).complete)
    }

    @Test
    fun noOfflineRoute_fromPackStep_stopsChapter_notDone() = runTest {
        val message = "No offline model for Japanese → English. Pick Ollama or Custom in Settings → Translation."
        val packs = object : LanguagePacks {
            override suspend fun missing(source: String, target: String): List<TranslatorPack> =
                throw TranslatorPackUnavailable(message, retryable = false)
            override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
        }
        val s = Setup(this, listOf("あ", "い", "う"), packs = packs)
        val out = s.translate().toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.Failed(message, 0)), out)
        assertEquals(s.chapter.pages.take(1), s.loads)
        assertFalse(assertNotNull(s.chapter.store.info()).complete)
    }

    @Test
    fun nonRetryableFailure_skipsPage_chapterCompletes_withSkipped() = runTest {
        val s = Setup(this, listOf("あ", "い", "う"), strips = setOf(1))
        val out = s.translate().toList()
        assertEquals(
            listOf(ChapterProgress.Pages(1, 3), ChapterProgress.Pages(2, 3), ChapterProgress.Pages(3, 3), ChapterProgress.Done("en", listOf(1))),
            out,
        )
        val info = assertNotNull(s.chapter.store.info())
        assertTrue(info.complete)
        assertEquals(listOf(1), info.skipped)
    }

    @Test
    fun imageLoadOutOfMemory_skipsPage_chapterContinuesToDone() = runTest {
        val s = Setup(this, listOf("あ", "い", "う"), tooLarge = setOf(1))
        val out = s.translate().toList()
        assertEquals(
            listOf(ChapterProgress.Pages(1, 3), ChapterProgress.Pages(2, 3), ChapterProgress.Pages(3, 3), ChapterProgress.Done("en", listOf(1))),
            out,
        )
        val info = assertNotNull(s.chapter.store.info())
        assertTrue(info.complete)
        assertEquals(listOf(1), info.skipped)
        assertEquals(listOf("あ", "う"), s.translator.calls)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun missingPack_metered_waitsForWifi_withoutTimeout() = runTest {
        val s = Setup(this, listOf("あ", "い"), packs = Packs(listOf("ja"), hang = true))
        val out = s.translate(canDownloadPacks = { false }).toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.WaitingForWifi("ja")), out)
        assertEquals(0L, currentTime)
        assertEquals(listOf(s.chapter.pages[0]), s.loads)
        assertFalse(assertNotNull(s.chapter.store.info()).complete)
    }

    @Test
    fun missingPack_unmetered_downloadsAndContinues() = runTest {
        val packs = Packs(listOf("ja"))
        val s = Setup(this, listOf("あ", "い"), packs = packs)
        val out = s.translate(canDownloadPacks = { true }).toList()
        assertEquals(listOf(ChapterProgress.Pages(1, 2), ChapterProgress.Pages(2, 2), ChapterProgress.Done("en", emptyList())), out)
        assertEquals(listOf("ja"), packs.downloads)
    }

    @Test
    fun autoDetect_firstPageLanguage_usedForLaterPages() = runTest {
        // Kana: the pipeline calls it Japanese, then re-reads page 1 with the Japanese reader.
        val s = Setup(this, listOf("あ", "い"))
        val out = s.translate(pair = ChapterPair(null, "en", LetterStyle()), sourceLang = null).toList()
        assertEquals(ChapterProgress.Done("en", emptyList()), out.last())
        assertEquals(listOf(SourceScript.PaddleBuiltIn, SourceScript.Japanese, SourceScript.Japanese), s.stages.scripts)
        assertNull(assertNotNull(s.chapter.store.info()).source)
    }

    @Test
    fun newTarget_reLettersFromStoredReading_noDetectOrRead_storeTargetUpdated() = runTest {
        val s = Setup(this, listOf("あ", "い"))
        s.translate().toList()
        s.stages.log.clear()
        s.translator.calls.clear()

        val out = s.translate(pair = ChapterPair("ja", "es", LetterStyle())).toList()
        assertEquals(ChapterProgress.Done("es", emptyList()), out.last())
        assertEquals(listOf("letter", "letter"), s.stages.log)
        assertEquals(listOf("あ", "い"), s.translator.calls)
        val info = assertNotNull(s.chapter.store.info())
        assertEquals("es", info.target)
        assertTrue(info.complete)
        s.chapter.pages.forEach {
            assertEquals("es:" + if (it == s.chapter.pages[0]) "あ" else "い", s.chapter.store.cache.get(it, "es")?.result?.bubbles?.single()?.translation)
            assertNull(s.cache.reading(it))
        }
    }

    @Test
    fun begin_movesAppCacheEntriesForTheTarget_intoTheStore_keepingEdits() = runTest {
        val s = Setup(this, listOf("あ", "い"))
        val img = PixelImage(2, 2, IntArray(4))
        val cleaned = PixelImage(2, 2, IntArray(4) { 0xFF112233.toInt() })
        val edited = Bubble(0, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 2f, 2f), false, false, "あ", "en:あ", edit = "my words")
        // Cached by the reader before the chapter store existed: page 1 edited for English, page 2 for Spanish.
        s.cache.put(PageResult(s.chapter.pages[0], 2, 2, "ja", "en", listOf(edited)), img, cleaned)
        s.cache.put(PageResult(s.chapter.pages[1], 2, 2, "ja", "es", emptyList()), img, img)

        assertEquals(ChapterProgress.Done("en", emptyList()), s.translate().toList().last())
        assertNull(s.cache.reading(s.chapter.pages[0])) // moved out of the app cache
        assertEquals("es", s.cache.reading(s.chapter.pages[1])?.first?.targetLang) // another target stays
        // Page 1 came from the moved entry, page 2 was lettered from its Spanish reading: nothing detected.
        assertEquals(0, s.stages.detects)
        val stored = assertNotNull(s.chapter.store.cache.get(s.chapter.pages[0], "en"))
        assertEquals("my words", stored.result.bubbles.single().edit)
        assertEquals(0xFF112233.toInt(), s.chapter.store.cache.reading(s.chapter.pages[0])?.second?.argb?.first())
    }

    @Test
    fun begin_dropsAppCacheEntriesTheStoreAlreadyHolds() = runTest {
        val s = Setup(this, listOf("あ"))
        s.translate().toList()
        val inStore = assertNotNull(s.chapter.store.cache.get(s.chapter.pages[0], "en"))
        val img = PixelImage(2, 2, IntArray(4))
        // A stale English entry next to the store's page (it would shadow the store's reading).
        s.cache.put(PageResult(s.chapter.pages[0], 2, 2, "ja", "en", emptyList()), img, img)
        s.stages.detects = 0

        s.translate().toList()
        assertNull(s.cache.reading(s.chapter.pages[0]))
        assertEquals(inStore.result.bubbles, s.chapter.store.cache.get(s.chapter.pages[0], "en")?.result?.bubbles)
        assertEquals(0, s.stages.detects)
    }

    @Test
    fun defaultPair_isAutoDetectToGlobalTarget() = runTest {
        val s = Setup(this, listOf("あ"), globalTarget = "en")
        val style = LetterStyle(size = 0.6f, sfx = false)
        s.prefs.set("item", TitleTranslation(enabled = true, source = "ja", target = "es", style = style))

        assertEquals(ChapterPair(null, "en", style), s.translatorUnderTest.defaultPair("item"))
        assertEquals(ChapterPair(null, "en", LetterStyle()), s.translatorUnderTest.defaultPair("unknown"))
    }

    @Test
    fun missingFor_null_needsEveryScript() = runTest {
        val s = Setup(this, listOf("あ"), modelFiles = emptyList())
        // Japanese needs det, bub, ja, clean; PaddleBuiltIn adds paddle.
        assertEquals(
            setOf("det.onnx", "bub.onnx", "ja.onnx", "paddle.onnx", "clean.onnx"),
            s.translatorUnderTest.missingFor(null).map { it.name }.toSet(),
        )
        assertEquals(5, s.translatorUnderTest.missingFor(null).size)
        assertEquals(
            setOf("det.onnx", "bub.onnx", "ja.onnx", "clean.onnx"),
            s.translatorUnderTest.missingFor("ja").map { it.name }.toSet(),
        )
    }

    @Test
    fun chapterReadinessNoReader() = runTest {
        val s = Setup(this, listOf("안녕"))
        assertEquals(ChapterReadiness.NoReader("ko"), s.translatorUnderTest.readiness("ko"))
        assertEquals(emptyList(), s.translatorUnderTest.missingFor("ko"))
        assertEquals(ChapterReadiness.Ready, s.translatorUnderTest.readiness("ja"))
        assertEquals(ChapterReadiness.Ready, s.translatorUnderTest.readiness(null))
        val none = Setup(this, listOf("あ"), modelFiles = emptyList())
        assertEquals(
            ChapterReadiness.Missing(listOf("det.onnx", "bub.onnx", "ja.onnx", "clean.onnx").map(::file)),
            none.translatorUnderTest.readiness("ja"),
        )
    }

    @Test
    fun readiness_userReaderFilesMissing_isNoReader() = runTest {
        val s = Setup(this, listOf("안녕"))
        s.readers.save(koReader)
        assertEquals(ChapterReadiness.NoReader("ko", filesMissing = true), s.translatorUnderTest.readiness("ko"))
    }

    /** Writes [koReader]'s files where the reader store and the model store look for them. */
    private fun Setup.koReaderFiles() {
        for (dir in listOf(File(readers.readerDir("r")), File(modelsDir, "readers/r"))) {
            dir.mkdirs()
            File(dir, "m.onnx").writeText("a")
            File(dir, "d.txt").writeText("a")
        }
    }

    @Test
    fun defaultPair_koreanTitleWithUserReader_isKoreanAndReady() = runTest {
        val s = Setup(this, listOf("안녕"))
        s.readers.save(koReader)
        s.koReaderFiles()

        val pair = assertNotNull(s.translatorUnderTest.defaultPair("item", "ko-KR"))
        assertEquals("ko", pair.source)
        assertEquals(ChapterReadiness.Ready, s.translatorUnderTest.readiness(pair.source))
    }

    @Test
    fun defaultPair_koreanTitleWithoutReader_isNoReader() = runTest {
        val s = Setup(this, listOf("안녕"))

        val pair = assertNotNull(s.translatorUnderTest.defaultPair("item", "ko"))
        assertEquals("ko", pair.source)
        assertEquals(ChapterReadiness.NoReader("ko"), s.translatorUnderTest.readiness(pair.source))
    }

    @Test
    fun defaultPair_builtInLanguagesStayAutoDetect() = runTest {
        val s = Setup(this, listOf("あ"))
        // A Korean reader doesn't change built-in languages: auto-detect, as before.
        s.readers.save(koReader.copy(languages = listOf("ko", "en")))
        for (stated in listOf("ja", "en", "zh-Hans", "fil", "nb", "nn", "all", null)) {
            assertNull(s.translatorUnderTest.defaultPair("item", stated)?.source, "stated $stated")
        }
    }

    private val koReader = UserReader(
        id = "r", name = "Mine", languages = listOf("ko"), model = "readers/r/m.onnx", dictionary = "readers/r/d.txt",
        modelBytes = 1, dictionaryBytes = 1, modelSha256 = "0123456789abcdef", source = ReaderSource.Files,
        addedAt = 1, updatedAt = 1,
    )

    @Test
    fun queuedChapter_sourceNoLongerCovered_failsWithNoReader() = runTest {
        val s = Setup(this, listOf("안녕", "안녕"))
        val out = s.translate(pair = ChapterPair("ko", "en", LetterStyle()), sourceLang = "ko").toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.Failed("No reader for ${packLanguageName("ko")}", null)), out)
        assertEquals(0, s.stages.detects)
    }

    @Test
    fun queuedChapter_userReadersFilesGone_failsWithFilesMissing() = runTest {
        val s = Setup(this, listOf("안녕"))
        s.readers.save(koReader)
        val out = s.translate(pair = ChapterPair("ko", "en", LetterStyle()), sourceLang = "ko").toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.Failed("Reader files are missing. Add the reader again in Settings.", null)), out)
    }

    @Test
    fun autoDetect_readerFilesGoneAtTheReRead_stopsTheChapter() = runTest {
        val s = Setup(this, listOf("annyeong", "annyeong"), translator = Translator(detected = "ko"))
        s.readers.save(koReader)
        val out = s.translate(pair = ChapterPair(null, "en", LetterStyle()), sourceLang = null).toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.Failed("Reader files are missing. Add the reader again in Settings.", 0)), out)
    }

    @Test
    fun autoDetect_pageInALanguageWithNoReader_failsTheChapter() = runTest {
        val s = Setup(this, listOf("privet", "privet"), translator = Translator(detected = "ru"))
        val out = s.translate(pair = ChapterPair(null, "en", LetterStyle()), sourceLang = null).toList()
        assertEquals(listOf<ChapterProgress>(ChapterProgress.Failed("No reader for ${packLanguageName("ru")}", 0)), out)
    }

    @Test
    fun pickedPair_normalizes_autoDetectSourceIsNull() {
        val style = LetterStyle()
        assertEquals(ChapterPair("ja", "en-us", style), pickedPair(" JA ", "EN_us", style))
        assertEquals(ChapterPair(null, "es", style), pickedPair("all", "es", style))
        assertEquals(ChapterPair(null, "es", style), pickedPair(null, "es", style))
    }
}
