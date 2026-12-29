package com.programmersbox.manga.pagetranslate.reader

import androidx.datastore.core.DataStore
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.cache.TitlePrefs
import com.programmersbox.manga.pagetranslate.cache.TitleTranslation
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private val JA = TranslatorPack("ja", "Japanese pack")
private val SIZED = TranslatorPack("ja-en", "Japanese → English model", 30_000_000)

/** Language pack downloads through the controller, with the real pipeline on virtual time. */
class PackDownloadTest {
    private val urls = (0..5).map { "p$it" }
    private val timedOut = PageStage.Failed("Couldn't download the Japanese pack. It downloads on Wi-Fi only — connect to Wi-Fi and retry.")

    private fun tmp() = createTempDirectory("packs").toFile().also { it.deleteOnExit() }

    private class MemoryStore : DataStore<Settings> {
        private val state = MutableStateFlow(Settings(translationTargetLanguage = "en"))
        override val data: Flow<Settings> = state
        override suspend fun updateData(transform: suspend (t: Settings) -> Settings): Settings =
            transform(state.value).also { state.value = it }
    }

    private object Translator : TranslationHandler {
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String) = "$target:$text"
        override suspend fun detectLanguage(text: String): String? = null
        override fun clear() = Unit
    }

    /** The Japanese pack is missing until [arrived] completes; until then every download waits on it (off Wi-Fi). */
    private class Packs : LanguagePacks {
        var arrived = CompletableDeferred<Unit>()
        var downloads = 0
        /** Thrown by every download, when set. */
        var failure: Exception? = null
        var pack = JA
        override suspend fun missing(source: String, target: String) = if (arrived.isCompleted) emptyList() else listOf(pack)
        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
            downloads++
            failure?.let { throw it }
            arrived.await()
        }
    }

    /** One image per page; pages in [noText] have no bubbles, so they never reach the pack step. */
    private val images = urls.associateWith { PixelImage(2, 2, IntArray(4)) }
    private var noText = emptySet<String>()

    private inner class Stages : StageFactory {
        private fun page(image: PixelImage) = images.entries.first { it.value === image }.key
        override suspend fun detector() = object : TextDetector {
            override suspend fun detect(image: PixelImage) =
                if (page(image) in noText) emptyList() else listOf(Bubble(0, Box(0f, 0f, 1f, 1f), null, isSfx = false, vertical = false))
        }

        override suspend fun reader(script: SourceScript) = object : TextReader {
            override suspend fun read(image: PixelImage, bubbles: List<Bubble>) = bubbles.map { it.copy(source = "あ") }
        }

        override suspend fun cleaner() = object : Cleaner {
            override suspend fun clean(image: PixelImage, bubbles: List<Bubble>) = image
        }

        override fun letterer() = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float) = clean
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
    private val packs = Packs()

    private fun TestScope.controller(): PageTranslationController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val lookup = ReaderLookup(UserReaderStore(tmp().absolutePath))
        val pipeline = PagePipeline(Stages(), Translator, PageStores(PageCache(tmp().absolutePath)), lookup, packs, dispatcher)
        val prefs = TitlePrefs(File(tmp(), "prefs.json").absolutePath).apply {
            runBlocking { set("item", TitleTranslation(enabled = false, source = null, target = null)) }
        }
        return PageTranslationController(
            runPage = { url, image, source, chapterLang, target, style, fresh -> pipeline.run(url, image, source, target, style, chapterLang, fresh) },
            reletterPage = { url, source, target, style -> pipeline.reletter(url, source, target, style) { error("unused") } },
            editPage = { url, index, text, target -> pipeline.editBubble(url, index, text, target) },
            retranslateBubbleAt = { url, index, target -> pipeline.retranslateBubble(url, index, target) },
            packs = packs,
            models = ModelStore(HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }), modelsDir.absolutePath, manifest, "https://example.invalid/"),
            lookup = lookup,
            prefs = prefs,
            settings = NewSettingsHandling(MemoryStore()),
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

    private fun TestScope.translated(visible: Int = 0) = controller().apply {
        open("item", "ja")
        onPageVisible(urls, visible)
        toggle()
        runCurrent()
    }

    /** Lets the first pack download time out; the controller's jobs run in backgroundScope, which advanceUntilIdle skips. */
    private fun TestScope.timeOut() {
        advanceTimeBy(PagePipeline.PACK_TIMEOUT)
        runCurrent()
    }

    @Test
    fun packTimesOut_laterPagesFailAtOnce_withoutWaitingAgain() = runTest {
        val c = translated()
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p0").value)

        timeOut()
        // One wait for the whole window, not one per page.
        assertEquals(PagePipeline.PACK_TIMEOUT.inWholeMilliseconds, currentTime)
        listOf("p0", "p1", "p2").forEach { assertEquals(timedOut, c.pageState(it).value, it) }

        // Pages coming into the window fail straight away too.
        c.onPageVisible(urls, 3)
        runCurrent()
        assertEquals(PagePipeline.PACK_TIMEOUT.inWholeMilliseconds, currentTime)
        assertEquals(timedOut, c.pageState("p3").value)
    }

    @Test
    fun sizedPackDownloadError_showsItsReason_andLaterPagesFailAtOnce() = runTest {
        packs.pack = SIZED
        packs.failure = TranslatorPackUnavailable("Couldn't download the Japanese → English model: HTTP 500", retryable = true)
        val c = translated()
        assertEquals(PageStage.Failed("Couldn't download the Japanese → English model: HTTP 500"), c.pageState("p0").value)
        // The pack is remembered as failed: the other pages don't try it again.
        val failFast = PageStage.Failed("Couldn't download the Japanese → English model. Check your connection and retry.")
        listOf("p1", "p2").forEach { assertEquals(failFast, c.pageState(it).value, it) }
        assertEquals(1, packs.downloads)
        assertEquals(0L, currentTime)
    }

    @Test
    fun mlKitPackDownloadError_isNotRemembered_soEachPageTriesAgain() = runTest {
        packs.failure = IllegalStateException("ML Kit failed")
        val c = translated()
        listOf("p0", "p1", "p2").forEach { assertEquals(PageStage.Failed("Couldn't translate this page."), c.pageState(it).value, it) }
        assertEquals(3, packs.downloads)
    }

    @Test
    fun nonRetryablePackError_isNotRemembered() = runTest {
        packs.failure = TranslatorPackUnavailable("Not on this device.", retryable = false)
        val c = translated()
        listOf("p0", "p1", "p2").forEach { assertEquals(PageStage.Failed("Not on this device.", retryable = false, translatorUnavailable = true), c.pageState(it).value, it) }
        assertEquals(3, packs.downloads)
    }

    @Test
    fun retry_forgetsTheFailedPack_andDownloadsAgain() = runTest {
        val c = translated()
        timeOut()
        assertEquals(timedOut, c.pageState("p1").value)
        val downloads = packs.downloads

        c.retry("p0")
        runCurrent()
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p0").value)
        assertEquals(downloads + 1, packs.downloads)

        packs.arrived.complete(Unit) // on Wi-Fi now
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p0").value)
        // The others still show their failure until retried; then they translate without a wait.
        assertEquals(timedOut, c.pageState("p1").value)
        c.retry("p1")
        runCurrent()
        assertIs<PageStage.Done>(c.pageState("p1").value)
    }

    @Test
    fun reopening_forgetsTheFailedPack() = runTest {
        val c = translated()
        timeOut()
        assertEquals(timedOut, c.pageState("p0").value)

        c.open("item", "ja")
        c.onPageVisible(urls, 0)
        c.toggle()
        runCurrent()
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p0").value)
    }

    @Test
    fun prefetchWaitingOnAPack_isCancelled_whenAnotherPageBecomesVisible() = runTest {
        noText = setOf("p0", "p1")
        // p1 is visible (no text), p2 is prefetch and waits on the pack, holding the queue.
        val c = translated(visible = 1)
        assertEquals(PageStage.NoText, c.pageState("p1").value)
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p2").value)

        // Back to p0: it runs now, not after p2's download times out.
        c.onPageVisible(urls, 0)
        runCurrent()
        assertEquals(0L, currentTime)
        assertEquals(PageStage.NoText, c.pageState("p0").value)
        // p2 is still in the window: it queues again behind p0.
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p2").value)
    }

    @Test
    fun prefetchWaitingOnAPack_keepsWaiting_whenTheSameVisiblePageIsReportedAgain() = runTest {
        noText = setOf("p0")
        val c = translated()
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p1").value)
        val downloads = packs.downloads

        c.onPageVisible(urls, 0)
        runCurrent()
        assertEquals(PageStage.DownloadingPack(JA), c.pageState("p1").value)
        assertEquals(downloads, packs.downloads)
    }
}
