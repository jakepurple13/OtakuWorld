package com.programmersbox.manga.pagetranslate.reader

import androidx.datastore.core.DataStore
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.model.lettering
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bubble edits and retranslation through the controller, with the real pipeline and page cache. */
class BubbleEditTest {
    private val urls = listOf("p0", "p1", "p2")

    /** The source text of each page's two bubbles. */
    private val texts = mapOf("p0" to listOf("あ", "い"), "p1" to listOf("う", "え"), "p2" to listOf("お", " "))

    private fun tmp() = createTempDirectory("bubble").toFile().also { it.deleteOnExit() }

    /** A downloaded chapter folder and its one page, read only by [editOnStorePage_savedInStore]. */
    private val storeFolder = File(tmp(), "My Manga/Ch 1").apply { mkdirs() }
    private val storeUrl = "file://" + File(storeFolder, "000.png").absolutePath.replace(" ", "%20")
    private val storeTexts = listOf("か", "き")

    private class MemoryStore(target: String) : DataStore<Settings> {
        private val state = MutableStateFlow(Settings(translationTargetLanguage = target))
        override val data: Flow<Settings> = state
        override suspend fun updateData(transform: suspend (t: Settings) -> Settings): Settings =
            transform(state.value).also { state.value = it }
    }

    private class Translator : TranslationHandler {
        val calls = mutableListOf<Triple<String, String, String>>()

        /** Texts that wait here before they are translated. */
        val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
        var fail = false
        var round = 0
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String): String {
            calls += Triple(text, source, target)
            gates[text]?.await()
            if (fail) error("offline")
            return if (round == 0) "$target:$text" else "$target:$text#$round"
        }

        override suspend fun detectLanguage(text: String): String? = null
        override fun clear() = Unit
    }

    /** One image per page, so the reader knows which page it is reading. */
    private val images = (urls + storeUrl).associateWith { PixelImage(2, 2, IntArray(4)) }

    private inner class Stages : StageFactory {
        /** The lettering of each page the letterer drew, in order. */
        val lettered = mutableListOf<List<String>>()
        val sizes = mutableListOf<Float>()
        override suspend fun detector() = object : TextDetector {
            override suspend fun detect(image: PixelImage) = listOf(0, 1).map { Bubble(it, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 2f, 2f), isSfx = false, vertical = false) }
        }

        override suspend fun reader(script: SourceScript) = object : TextReader {
            override suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> {
                val page = images.entries.first { it.value === image }.key
                return bubbles.mapIndexed { i, b -> b.copy(source = (texts[page] ?: storeTexts)[i]) }
            }
        }

        override suspend fun cleaner() = object : Cleaner {
            override suspend fun clean(image: PixelImage, bubbles: List<Bubble>) = image
        }

        override fun letterer() = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float): PixelImage {
                lettered += bubbles.map { it.lettering }
                sizes += sizeFraction
                return PixelImage(clean.width, clean.height, clean.argb.copyOf())
            }
        }

        override fun close() = Unit
    }

    private val modelsDir = tmp().also { dir -> listOf("det", "bub", "ja", "paddle", "clean").forEach { File(dir, "$it.onnx").writeText("a") } }
    private val shaA = "ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb"
    private fun file(name: String) = ModelFile(name, 1, shaA, "test")
    private val manifest = ModelManifestSpec(
        detector = listOf(file("det.onnx")),
        bubbles = listOf(file("bub.onnx")),
        japaneseReader = listOf(file("ja.onnx")),
        paddleReader = listOf(file("paddle.onnx")),
        cleaner = listOf(file("clean.onnx")),
    )
    private val cacheDir = tmp().absolutePath
    private val prefs = TitlePrefs(File(tmp(), "prefs.json").absolutePath).apply {
        runBlocking { set("item", TitleTranslation(enabled = false, source = null, target = null)) }
    }
    private val translator = Translator()
    private val stages = Stages()

    /** A reader on [cacheDir]: a second one stands for reopening the chapter. */
    private fun TestScope.controller(target: String = "en"): PageTranslationController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val lookup = ReaderLookup(UserReaderStore(tmp().absolutePath))
        val pipeline = PagePipeline(stages, translator, PageStores(PageCache(cacheDir)), lookup, dispatcher = dispatcher)
        return PageTranslationController(
            runPage = { url, image, source, chapterLang, target, style, fresh -> pipeline.run(url, image, source, target, style, chapterLang, fresh) },
            reletterPage = { url, source, target, style -> pipeline.reletter(url, source, target, style) { images.getValue(url) } },
            editPage = { url, index, text, target -> pipeline.editBubble(url, index, text, target) },
            retranslateBubbleAt = { url, index, target -> pipeline.retranslateBubble(url, index, target) },
            packs = NoLanguagePacks,
            models = ModelStore(HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }), modelsDir.absolutePath, manifest, "https://example.invalid/"),
            lookup = lookup,
            prefs = prefs,
            settings = NewSettingsHandling(MemoryStore(target)),
            scope = backgroundScope,
            available = true,
            engineReady = { true },
            loadImage = { images.getValue(it) },
            io = dispatcher,
            isTranslatedChapterPage = { false },
            trimCache = {},
            trimScope = backgroundScope,
        )
    }

    private fun TestScope.translated(target: String = "en"): PageTranslationController = controller(target).apply {
        open("item", "ja")
        onPageVisible(urls, 0)
        toggle()
        runCurrent()
    }

    private fun PageTranslationController.done(url: String = "p0") = assertIs<PageStage.Done>(pageState(url).value)

    @Test
    fun edit_reletters_persists_andIsThereAfterReopening() = runTest {
        val c = translated()
        val before = c.done()
        assertEquals(listOf("en:あ", "en:い"), before.result.bubbles.map { it.lettering })

        c.editBubble("p0", 1, "Mine")
        runCurrent()
        val edited = c.done()
        assertEquals("Mine", edited.result.bubbles[1].edit)
        assertEquals("en:い", edited.result.bubbles[1].translation)
        assertEquals(listOf("en:あ", "Mine"), stages.lettered.last())
        // A new file, so the reader's image loader doesn't serve the old lettering from its cache.
        assertNotEquals(before.renderedPath, edited.renderedPath)
        assertTrue(File(edited.renderedPath).isFile)
        assertTrue(File(before.renderedPath).isFile) // kept until the next put: it may still be on screen
        assertNull(c.bubbleWork("p0").value)
        c.close()

        val calls = translator.calls.size
        val reopened = translated()
        assertEquals(listOf("en:あ", "Mine"), reopened.done().result.bubbles.map { it.lettering })
        assertEquals(edited.renderedPath, reopened.displayUrl("p0").removePrefix("file://").replace("%20", " "))
        assertEquals(calls, translator.calls.size)
    }

    @Test
    fun edit_lettersAtThePagesOwnSize() = runTest {
        val c = translated()
        // The page was lettered at 0.7: put that style on the cached page.
        val cache = PageCache(cacheDir)
        val (result, cleaned) = cache.reading("p0")!!
        cache.put(result.copy(style = LetterStyle(0.7f)), cleaned, cleaned)
        stages.sizes.clear()

        c.editBubble("p0", 1, "Mine")
        runCurrent()
        assertEquals(listOf(0.7f), stages.sizes)
        assertEquals(0.7f, c.done().result.style.size)
    }

    @Test
    fun edit_null_restoresTheMachineTranslation_withoutTranslating() = runTest {
        val c = translated()
        c.editBubble("p0", 1, "Mine")
        runCurrent()
        val calls = translator.calls.size

        c.editBubble("p0", 1, null)
        runCurrent()
        val restored = c.done().result.bubbles[1]
        assertNull(restored.edit)
        assertEquals("en:い", restored.lettering)
        assertEquals(calls, translator.calls.size)
    }

    @Test
    fun retranslate_callsTheTranslatorOnce_forThatBubbleOnly_andDropsTheEdit() = runTest {
        val c = translated()
        c.editBubble("p0", 1, "Mine")
        runCurrent()
        val calls = translator.calls.size
        translator.round = 1

        c.retranslateBubble("p0", 1)
        runCurrent()
        assertEquals(listOf(Triple("い", "ja", "en")), translator.calls.drop(calls))
        val bubbles = c.done().result.bubbles
        assertEquals(listOf("en:あ", "en:い#1"), bubbles.map { it.lettering })
        assertNull(bubbles[1].edit)
    }

    @Test
    fun retranslate_failure_tellsThePage_andKeepsTheLettering() = runTest {
        val c = translated()
        val before = c.done()
        translator.fail = true

        c.retranslateBubble("p0", 0)
        runCurrent()
        assertEquals(BubbleWork(0, "Couldn't retranslate this bubble."), c.bubbleWork("p0").value)
        assertEquals(before, c.done())
    }

    @Test
    fun targetChange_keepsTheEditedBubble_andTranslatesTheRest() = runTest {
        val c = translated()
        c.editBubble("p0", 1, "Mine")
        runCurrent()
        val calls = translator.calls.size

        c.setLanguages("ja", "es", remember = true)
        runCurrent()
        val done = c.done()
        assertEquals("es", done.result.targetLang)
        assertEquals(listOf("es:あ", "Mine"), done.result.bubbles.map { it.lettering })
        // p0's edited bubble is not translated again; p1 and p2 are re-lettered whole.
        assertTrue(translator.calls.drop(calls).none { it.first == "い" })
        assertTrue(Triple("あ", "ja", "es") in translator.calls)
    }

    @Test
    fun targetThereAndBack_newFileEachTime_andTheEditIsThere() = runTest {
        val c = translated()
        val paths = mutableListOf(c.done().renderedPath)
        c.editBubble("p0", 1, "Mine")
        runCurrent()
        paths += c.done().renderedPath

        for (target in listOf("es", "en")) {
            c.setLanguages("ja", target, remember = true)
            runCurrent()
            val done = c.done()
            assertEquals(target, done.result.targetLang)
            assertEquals("Mine", done.result.bubbles[1].lettering)
            paths += done.renderedPath
        }
        // The reader's image loader caches by URL: a name it has seen would show the old lettering.
        assertEquals(paths.size, paths.toSet().size, paths.toString())
        assertTrue(File(paths.last()).isFile)
    }

    @Test
    fun fromChange_readsThePageAgain_intoANewFile() = runTest {
        val c = translated()
        val before = c.done().renderedPath

        c.setLanguages(null, "en", remember = true)
        runCurrent()
        val after = c.done()
        assertEquals("en", after.result.targetLang)
        assertNotEquals(before, after.renderedPath)
        assertTrue(File(after.renderedPath).isFile)
    }

    @Test
    fun fromChangedToAuto_thenTargetOnly_keepsTheEdit() = runTest {
        val c = translated()
        c.setLanguages(null, "en", remember = true)
        runCurrent()
        c.editBubble("p0", 1, "Mine")
        runCurrent()

        c.setLanguages(null, "es", remember = true)
        runCurrent()
        val done = c.done()
        assertEquals("es", done.result.targetLang)
        assertEquals(listOf("es:あ", "Mine"), done.result.bubbles.map { it.lettering })
    }

    @Test
    fun edit_waitsForThePageJobAheadOfIt() = runTest {
        // p1's second bubble holds its job, and so runLock, mid-translation.
        val gate = CompletableDeferred<Unit>()
        translator.gates["え"] = gate
        val c = translated()
        val before = c.done()
        assertIs<PageStage.Translating>(c.pageState("p1").value)

        c.editBubble("p0", 0, "Mine")
        runCurrent()
        assertEquals(before, c.done())
        // The badge spins while the edit waits its turn.
        assertEquals(BubbleWork(0), c.bubbleWork("p0").value)

        gate.complete(Unit)
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p1").value)
        assertEquals("Mine", c.done().result.bubbles[0].edit)
        assertNull(c.bubbleWork("p0").value)
    }

    @Test
    fun reopening_afterTheTargetChanged_keepsTheEdit() = runTest {
        val c = translated()
        c.editBubble("p0", 1, "Mine")
        runCurrent()
        c.close()
        val calls = translator.calls.size

        // The global target is Spanish now: the page runs (no stale re-letter) on a cache for English.
        val reopened = translated(target = "es")
        val done = reopened.done()
        assertEquals("es", done.result.targetLang)
        assertEquals(listOf("es:あ", "Mine"), done.result.bubbles.map { it.lettering })
        assertTrue(translator.calls.drop(calls).none { it.first == "い" })
    }

    @Test
    fun retry_afterAFailedTargetChange_keepsTheEdit() = runTest {
        val c = translated()
        c.editBubble("p0", 1, "Mine")
        runCurrent()
        translator.fail = true
        c.setLanguages("ja", "es", remember = true)
        runCurrent()
        assertIs<PageStage.Failed>(c.pageState("p0").value)

        translator.fail = false
        c.retry("p0")
        runCurrent()
        val done = c.done()
        assertEquals("es", done.result.targetLang)
        assertEquals(listOf("es:あ", "Mine"), done.result.bubbles.map { it.lettering })
    }

    @Test
    fun retranslate_bubbleWithNoSourceText_failsWithTheChip_andKeepsItsLettering() = runTest {
        val c = translated()
        c.editBubble("p2", 1, "Mine")
        runCurrent()
        val before = c.done("p2")
        val calls = translator.calls.size

        c.retranslateBubble("p2", 1)
        runCurrent()
        assertEquals(BubbleWork(1, "Couldn't retranslate this bubble."), c.bubbleWork("p2").value)
        assertEquals(before, c.done("p2"))
        assertEquals("Mine", before.result.bubbles[1].lettering)
        assertEquals(calls, translator.calls.size)
    }

    @Test
    fun bubbleChanges_ignored_whenOff_orNotDone() = runTest {
        val c = translated()
        c.toggle() // off
        runCurrent()
        val calls = translator.calls.size
        c.retranslateBubble("p0", 0)
        c.editBubble("p3", 0, "x")
        runCurrent()
        assertEquals(calls, translator.calls.size)
        assertNull(c.bubbleWork("p0").value)
    }

    @Test
    fun retranslatePage_dropsThisPagesEdits_keepsOthers_newFileName() = runTest {
        val c = translated()
        c.editBubble("p0", 1, "Mine")
        c.editBubble("p1", 0, "Yours")
        runCurrent()
        val before = c.done("p0")
        assertEquals("Mine", before.result.bubbles[1].edit)

        c.retranslatePage("p0")
        runCurrent()
        val after = c.done("p0")
        assertEquals(listOf(null, null), after.result.bubbles.map { it.edit })
        assertEquals(listOf("en:あ", "en:い"), after.result.bubbles.map { it.lettering })
        assertNotEquals(before.renderedPath, after.renderedPath)
        assertEquals("Yours", c.done("p1").result.bubbles[0].edit)
        assertNull(c.bubbleWork("p0").value)
    }

    @Test
    fun bubbleFailure_afterRetranslatePageWasAsked_showsNoChip() = runTest {
        val c = translated()
        // The bubble change holds runLock on its translation; Retranslate page queues behind it.
        val gate = CompletableDeferred<Unit>()
        translator.gates["あ"] = gate
        translator.fail = true
        c.retranslateBubble("p0", 0)
        runCurrent()
        assertEquals(BubbleWork(0), c.bubbleWork("p0").value)

        c.retranslatePage("p0")
        assertNull(c.bubbleWork("p0").value)
        gate.complete(Unit)
        runCurrent()
        // The page is being read again: the failed bubble change leaves no chip on it.
        assertNull(c.bubbleWork("p0").value)
    }

    @Test
    fun editOnStorePage_savedInStore() = runTest {
        val store = ChapterStore(storeFolder.absolutePath)
        store.begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "item", source = "ja", target = "en", pages = 1))
        val c = controller().apply {
            open("item", "ja")
            onPageVisible(listOf(storeUrl), 0)
            toggle()
            runCurrent()
        }
        assertEquals(listOf("en:か", "en:き"), c.done(storeUrl).result.bubbles.map { it.lettering })

        c.editBubble(storeUrl, 1, "Mine")
        runCurrent()
        val edited = c.done(storeUrl)
        assertEquals("Mine", edited.result.bubbles[1].edit)
        assertTrue(edited.renderedPath.startsWith(File(storeFolder, ChapterStore.DIR).absolutePath + File.separator), edited.renderedPath)
        assertEquals(edited, store.cache.get(storeUrl, "en"))
        assertNull(PageCache(cacheDir).reading(storeUrl))
    }

    @Test
    fun editOnStorePage_afterSwitchingBack_editsTheStorePage_cacheKeepsTheOtherTarget() = runTest {
        val store = ChapterStore(storeFolder.absolutePath)
        store.begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "item", source = "ja", target = "en", pages = 1))
        val c = controller().apply {
            open("item", "ja")
            onPageVisible(listOf(storeUrl), 0)
            toggle()
            runCurrent()
        }
        c.setLanguages("ja", "es", remember = true)
        runCurrent()
        val spanish = c.done(storeUrl)
        assertEquals("es", spanish.result.targetLang)
        c.setLanguages("ja", "en", remember = true)
        runCurrent()
        assertEquals("en", c.done(storeUrl).result.targetLang)

        c.editBubble(storeUrl, 1, "Mine")
        runCurrent()
        val edited = c.done(storeUrl)
        assertEquals("en", edited.result.targetLang)
        assertEquals(listOf("en:か", "Mine"), edited.result.bubbles.map { it.lettering })
        assertEquals(edited, store.cache.get(storeUrl, "en"))
        assertEquals(spanish, PageCache(cacheDir).get(storeUrl, "es"))
    }
}
