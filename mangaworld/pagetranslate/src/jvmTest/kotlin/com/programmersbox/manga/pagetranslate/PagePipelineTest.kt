package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.kmpuiviews.translation.packTimeoutMessage
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.UserReader
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import com.programmersbox.manga.pagetranslate.stage.Letterer
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import com.programmersbox.manga.pagetranslate.stage.TextDetector
import com.programmersbox.manga.pagetranslate.stage.TextReader
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PagePipelineTest {
    private val img = PixelImage(2, 2, IntArray(4) { 0xFF112233.toInt() })
    private fun bubble(id: Int, source: String = "") = Bubble(id, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 2f, 2f), false, false, source)

    /** Text outside every balloon: a signature, a caption or a sound effect. */
    private fun outside(id: Int, source: String = "") = Bubble(id, Box(0f, 0f, 1f, 1f), null, false, false, source)

    private class Translator(
        val detected: String? = null,
        val fail: Throwable? = null,
        val reply: (String) -> String = { "T:$it" },
        val hang: Boolean = false,
        val ownTimeout: Boolean = false,
    ) : TranslationHandler {
        val calls = mutableListOf<Triple<String, String, String>>()
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String): String {
            calls += Triple(text, source, target)
            if (hang) awaitCancellation()
            if (ownTimeout) withTimeout(1) { awaitCancellation() }
            fail?.let { throw it }
            return reply(text)
        }

        override suspend fun detectLanguage(text: String) = detected
        override fun clear() = Unit
    }

    private class Stages(
        val found: List<Bubble>,
        val read: (SourceScript, List<Bubble>) -> List<Bubble>,
    ) : StageFactory {
        val log = mutableListOf<String>()
        val scripts = mutableListOf<SourceScript>()
        val sizes = mutableListOf<Float>()
        val cleaned = mutableListOf<List<Bubble>>()
        val lettered = mutableListOf<List<Bubble>>()
        override suspend fun detector() = object : TextDetector {
            override suspend fun detect(image: PixelImage): List<Bubble> {
                log += "detect"; return found
            }
        }

        override suspend fun reader(script: SourceScript) = object : TextReader {
            override suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> {
                log += "read"; scripts += script; return read(script, bubbles)
            }
        }

        override suspend fun cleaner() = object : Cleaner {
            override suspend fun clean(image: PixelImage, bubbles: List<Bubble>): PixelImage {
                log += "clean"; cleaned += bubbles; return image
            }
        }

        override fun letterer() = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float): PixelImage {
                log += "letter"; sizes += sizeFraction; lettered += bubbles; return clean
            }
        }

        override fun close() = Unit
    }

    /** An ML Kit-style pack: no size, no byte reports. */
    private fun mlPack(code: String) = TranslatorPack(code, "${packLanguageName(code)} pack")

    private class Packs(
        val missing: List<TranslatorPack>,
        val onDownload: suspend (pack: TranslatorPack, onBytes: (Long) -> Unit) -> Unit = { _, _ -> },
    ) : LanguagePacks {
        val asked = mutableListOf<Pair<String, String>>()
        val downloads = mutableListOf<String>()
        override suspend fun missing(source: String, target: String): List<TranslatorPack> {
            asked += source to target
            return missing
        }

        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
            downloads += pack.id
            onDownload(pack, onBytes)
        }

        override suspend fun missingOf(codes: List<String>): Set<String> = emptySet()
    }

    private fun reads(vararg texts: String) = { _: SourceScript, b: List<Bubble> ->
        b.mapIndexed { i, x -> x.copy(source = texts[i]) }
    }

    private fun cache() = PageCache(createTempDirectory("pp").toFile().also { it.deleteOnExit() }.absolutePath)

    /** No user readers: the built-in rules only. */
    private fun lookup() = ReaderLookup(UserReaderStore(createTempDirectory("ur").toFile().also { it.deleteOnExit() }.absolutePath))

    @Test
    fun emitsFindingFoundLetteringDone_inOrder() = runTest {
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val out = PagePipeline(stages, Translator(), PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Finding, out[0])
        val found = assertIs<PageStage.Found>(out[1])
        // The reader maps bubble boxes through these to screen space.
        assertEquals(2 to 2, found.width to found.height)
        assertEquals(PageStage.Translating(found.bubbles, 2, 2, done = 0, total = 1), out[2])
        assertEquals(PageStage.Translating(found.bubbles, 2, 2, done = 1, total = 1), out[3])
        assertEquals(PageStage.Lettering, out[4])
        val done = assertIs<PageStage.Done>(out[5])
        assertEquals(6, out.size)
        assertEquals("T:こんにちは", done.result.bubbles.single().translation)
        assertEquals(listOf("detect", "read", "clean", "letter"), stages.log)
    }

    @Test
    fun threeBubbles_emitTranslatingAfterEachOne_inOrder() = runTest {
        val stages = Stages(listOf(bubble(0), bubble(1), bubble(2)), reads("あ", "い", "う"))
        val tr = Translator()
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        val found = assertIs<PageStage.Found>(out[1])
        assertEquals(
            listOf(
                PageStage.Finding,
                found,
                PageStage.Translating(found.bubbles, 2, 2, done = 0, total = 3),
                PageStage.Translating(found.bubbles, 2, 2, done = 1, total = 3),
                PageStage.Translating(found.bubbles, 2, 2, done = 2, total = 3),
                PageStage.Translating(found.bubbles, 2, 2, done = 3, total = 3),
                PageStage.Lettering,
            ),
            out.dropLast(1),
        )
        assertIs<PageStage.Done>(out.last())
        assertEquals(listOf("あ", "い", "う"), tr.calls.map { it.first })
    }

    @Test
    fun noBubbles_neverEmitsTranslating() = runTest {
        val out = PagePipeline(Stages(emptyList(), reads()), Translator(), PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(listOf<PageStage>(PageStage.Finding, PageStage.NoText), out)
    }

    @Test
    fun noBubbles_emitsNoText_andNeverCallsTranslator() = runTest {
        val tr = Translator()
        val out = PagePipeline(Stages(emptyList(), reads()), tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.NoText, out.last())
        assertTrue(tr.calls.isEmpty())
    }

    @Test
    fun sameLanguage_skipsTranslator() = runTest {
        val tr = Translator()
        val stages = Stages(listOf(bubble(0)), reads("hi"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "EN-us", "en").toList()
        assertEquals(PageStage.SameLanguage, out.last())
        assertTrue(tr.calls.isEmpty())
        assertTrue("clean" !in stages.log)
    }

    @Test
    fun translatorThrows_emitsFailed_andCachesNothing() = runTest {
        val c = cache()
        val tr = Translator(fail = IllegalArgumentException("bad pair"))
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("x")), tr, PageStores(c), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed("Couldn't translate this page."), out.last())
        assertEquals(null, c.get("u", "en"))
    }

    @Test
    fun translatorUnavailable_showsItsOwnMessage() = runTest {
        val message = "The offline translator couldn't start on this computer (no glibc). Pick Ollama or Custom in Settings → Translation."
        val tr = Translator(fail = TranslatorUnavailable(message))
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("x")), tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed(message, retryable = false, translatorUnavailable = true), out.last())
    }

    @Test
    fun retryableTranslatorUnavailable_keepsRetry() = runTest {
        val tr = Translator(fail = TranslatorUnavailable("Can't reach Ollama. Is it running?", retryable = true))
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("x")), tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed("Can't reach Ollama. Is it running?", retryable = true), out.last())
    }

    @Test
    fun autoDetect_readsWithPaddleFirst_andKeepsItForLatinText() = runTest {
        val tr = Translator(detected = "es")
        val stages = Stages(listOf(bubble(0)), reads("hola"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts)
        assertEquals("es", assertIs<PageStage.Found>(out[1]).sourceLang)
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals("es", done.result.sourceLang)
        assertEquals(Triple("hola", "es", "en"), tr.calls.single())
    }

    @Test
    fun autoDetect_japanese_rereadsWithCharSpot() = runTest {
        val tr = Translator(detected = "ja")
        val stages = Stages(listOf(bubble(0))) { script, b ->
            b.map { it.copy(source = if (script == SourceScript.Japanese) "こん\nにちは" else "garbled") }
        }
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn, SourceScript.Japanese), stages.scripts)
        assertEquals("ja", assertIs<PageStage.Done>(out.last()).result.sourceLang)
        // Japanese lines join without a space.
        assertEquals(Triple("こんにちは", "ja", "en"), tr.calls.single())
    }

    @Test
    fun autoDetect_kanaInPaddleText_isJapanese_evenWhenDetectorSaysZh() = runTest {
        val tr = Translator(detected = "zh-CN")
        val stages = Stages(listOf(bubble(0)), reads("今日こそ"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn, SourceScript.Japanese), stages.scripts)
        assertEquals("ja", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    @Test
    fun autoDetect_chinese_keepsPaddleText() = runTest {
        val tr = Translator(detected = "zh")
        val stages = Stages(listOf(bubble(0)), reads("你好"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts)
        assertEquals("zh", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    @Test
    fun chapterLanguage_startsWithItsReader_andSkipsTheProbeRead() = runTest {
        val tr = Translator(detected = "ja")
        val stages = Stages(listOf(bubble(0)), reads("こん"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en", chapterLang = "ja").toList()
        assertEquals(listOf<SourceScript>(SourceScript.Japanese), stages.scripts)
        assertEquals("ja", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    @Test
    fun chapterLanguage_pageThatDetectsOtherwise_usesItsOwnResult() = runTest {
        val tr = Translator(detected = "es")
        val stages = Stages(listOf(bubble(0)), reads("hola"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en", chapterLang = "ja").toList()
        assertEquals(listOf<SourceScript>(SourceScript.Japanese, SourceScript.PaddleBuiltIn), stages.scripts)
        assertEquals("es", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    @Test
    fun chapterLanguage_isUsed_whenDetectionFails() = runTest {
        val tr = Translator(detected = null)
        val stages = Stages(listOf(bubble(0)), reads("ok"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, null, "en", chapterLang = "es").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts)
        assertEquals("es", assertIs<PageStage.Found>(out[1]).sourceLang)
        assertEquals("es", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    @Test
    fun statedSource_ignoresChapterLanguage_andNeverDetects() = runTest {
        val stages = Stages(listOf(bubble(0)), reads("hola"))
        val out = PagePipeline(stages, Translator(detected = "ja"), PageStores(cache()), lookup()).run("u", img, "es", "en", chapterLang = "ja").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts)
        assertEquals("es", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    /** A lookup where one user reader owns [lang]. */
    private fun lookupWithReader(lang: String): Pair<ReaderLookup, UserReader> {
        val dir = createTempDirectory("ur").toFile().also { it.deleteOnExit() }
        val store = UserReaderStore(dir.absolutePath)
        val reader = UserReader(
            id = "r", name = "Mine", languages = listOf(lang), model = "readers/r/m.onnx", dictionary = "readers/r/d.txt",
            modelBytes = 1, dictionaryBytes = 1, modelSha256 = "0123456789abcdef", source = ReaderSource.Files,
            addedAt = 1, updatedAt = 1,
        )
        listOf(reader.model, reader.dictionary).forEach { File(dir, it).apply { parentFile.mkdirs() }.writeText("a") }
        store.save(reader)
        return ReaderLookup(store) to reader
    }

    @Test
    fun statedSource_withUserReader_readsWithIt() = runTest {
        val (lookup, reader) = lookupWithReader("ko")
        val stages = Stages(listOf(bubble(0)), reads("안녕"))
        val out = PagePipeline(stages, Translator(), PageStores(cache()), lookup).run("u", img, "ko", "en").toList()
        assertEquals(listOf<SourceScript>(SourceScript.User(reader)), stages.scripts)
        assertEquals("ko", assertIs<PageStage.Done>(out.last()).result.sourceLang)
    }

    @Test
    fun autoDetect_readsBuiltInFirst_thenRereadsWithTheUserReader() = runTest {
        val (lookup, reader) = lookupWithReader("en")
        val stages = Stages(listOf(bubble(0)), reads("hi"))
        PagePipeline(stages, Translator(detected = "en"), PageStores(cache()), lookup).run("u", img, null, "fr").toList()
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn, SourceScript.User(reader)), stages.scripts)
    }

    @Test
    fun autoDetect_chapterLanguageWithUserReader_readsBuiltInFirst() = runTest {
        val (lookup, reader) = lookupWithReader("ko")
        val stages = Stages(listOf(bubble(0)), reads("안녕"))
        PagePipeline(stages, Translator(detected = "ko"), PageStores(cache()), lookup)
            .run("u", img, null, "en", chapterLang = "ko").toList()
        assertEquals(listOf(SourceScript.PaddleBuiltIn, SourceScript.User(reader)), stages.scripts)
    }

    @Test
    fun autoDetect_undetectable_failsWithMessage() = runTest {
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("?")), Translator(detected = null), PageStores(cache()), lookup())
            .run("u", img, null, "en").toList()
        assertEquals(PageStage.Failed("Couldn't tell what language this page is in.", retryable = false), out.last())
    }

    @Test
    fun longStrip_failsPermanently_beforeAnyStage() = runTest {
        val c = cache()
        val tr = Translator()
        val stages = Stages(listOf(bubble(0)), reads("a"))
        for (strip in listOf(PixelImage(10, 31, IntArray(310)), PixelImage(31, 10, IntArray(310)))) {
            val out = PagePipeline(stages, tr, PageStores(c), lookup()).run("u", strip, "ja", "en").toList()
            assertEquals(listOf<PageStage>(PageStage.Failed("Long-strip pages aren't supported yet.", retryable = false)), out)
        }
        assertTrue(stages.log.isEmpty())
        assertTrue(tr.calls.isEmpty())
        assertEquals(null, c.get("u", "en"))

        // 3:1 exactly still runs.
        val out = PagePipeline(stages, tr, PageStores(c), lookup()).run("u", PixelImage(10, 30, IntArray(300)), "ja", "en").toList()
        assertIs<PageStage.Done>(out.last())
    }

    @Test
    fun outOfMemory_inAStage_emitsFailed() = runTest {
        val stages = Stages(listOf(bubble(0))) { _, _ -> throw OutOfMemoryError("too big") }
        val out = PagePipeline(stages, Translator(), PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        val failed = assertIs<PageStage.Failed>(out.last())
        assertTrue(failed.retryable)
    }

    @Test
    fun unsupportedDevice_failsWithoutRetry() = runTest {
        val stages = Stages(listOf(bubble(0))) { _, _ -> throw PageTranslationUnsupported("Page translation isn't supported on this device") }
        val out = PagePipeline(stages, Translator(), PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed("Page translation isn't supported on this device.", retryable = false), out.last())
    }

    @Test
    fun mihonOtherAndMulti_areAutoDetect() = runTest {
        for (lang in listOf("other", "multi", "all")) {
            val tr = Translator(detected = "fr")
            val stages = Stages(listOf(bubble(0)), reads("salut"))
            val done = assertIs<PageStage.Done>(PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, lang, "en").toList().last())
            assertEquals("fr", done.result.sourceLang, lang)
            assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts, lang)
        }
    }

    @Test
    fun cachedPage_returnsDoneWithoutStages() = runTest {
        val c = cache()
        val stages = Stages(listOf(bubble(0)), reads("a"))
        val p = PagePipeline(stages, Translator(), PageStores(c), lookup())
        val first = p.run("u", img, "fr", "en").toList().last()
        stages.log.clear()
        val out = p.run("u", img, "fr", "en").toList()
        assertEquals(listOf(first), out)
        assertTrue(stages.log.isEmpty())
    }

    @Test
    fun onlyBubbleText_reachesTranslator_normalized() = runTest {
        val tr = Translator()
        val stages = Stages(listOf(bubble(0), bubble(1), bubble(2)), reads("こん\nにちは", "", "Hello\n  there"))
        PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(listOf("こんにちは", "Hellothere"), tr.calls.map { it.first })

        val tr2 = Translator()
        val stages2 = Stages(listOf(bubble(0)), reads("Hello\n  there"))
        PagePipeline(stages2, tr2, PageStores(cache()), lookup()).run("v", img, "en", "fr").toList()
        assertEquals(listOf("Hello there"), tr2.calls.map { it.first })
    }

    @Test
    fun blankTranslation_keepsBubble() = runTest {
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("a")), Translator(reply = { "" }), PageStores(cache()), lookup())
            .run("u", img, "fr", "en").toList()
        assertEquals("", assertIs<PageStage.Done>(out.last()).result.bubbles.single().translation)
    }

    @Test
    fun packMissing_downloadsOnce_beforeTranslating() = runTest {
        val packs = Packs(listOf(mlPack("ja")))
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val out = PagePipeline(stages, Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "en-US").toList()
        val found = assertIs<PageStage.Found>(out[1])
        assertEquals(
            listOf(
                PageStage.Finding,
                found,
                PageStage.DownloadingPack(mlPack("ja")),
                PageStage.Translating(found.bubbles, 2, 2, done = 0, total = 1),
                PageStage.Translating(found.bubbles, 2, 2, done = 1, total = 1),
                PageStage.Lettering,
            ),
            out.dropLast(1),
        )
        assertIs<PageStage.Done>(out.last())
        assertEquals(listOf("ja" to "en"), packs.asked)
        assertEquals(listOf("ja"), packs.downloads)
    }

    @Test
    fun packPresent_noDownloadStage_andNoDownload() = runTest {
        val packs = Packs(emptyList())
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("a")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "fr", "en").toList()
        assertTrue(out.none { it is PageStage.DownloadingPack })
        assertIs<PageStage.Done>(out.last())
        assertTrue(packs.downloads.isEmpty())
    }

    @Test
    fun packDownloadNeverFinishes_failsRetryable_afterPackTimeout() = runTest {
        val tr = Translator()
        val packs = Packs(listOf(mlPack("ja"))) { _, _ -> awaitCancellation() }
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("あ")), tr, PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "en").toList()
        assertEquals(PageStage.DownloadingPack(mlPack("ja")), out[out.size - 2])
        assertEquals(
            PageStage.Failed("Couldn't download the Japanese pack. It downloads on Wi-Fi only — connect to Wi-Fi and retry.", retryable = true),
            out.last(),
        )
        assertEquals(PagePipeline.PACK_TIMEOUT.inWholeMilliseconds, currentTime)
        assertTrue(tr.calls.isEmpty())
    }

    @Test
    fun `pack bytes flow into DownloadingPack`() = runTest {
        val pack = TranslatorPack("library", "Offline translator", 55_000_000)
        val packs = Packs(listOf(pack)) { _, onBytes ->
            onBytes(27_000_000)
            delay(1.seconds)
            onBytes(55_000_000)
        }
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("あ")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "en").toList()
        val from = out.indexOf(PageStage.DownloadingPack(pack))
        assertTrue(from >= 0)
        val half = out.indexOf(PageStage.DownloadingPack(pack, 27_000_000))
        val translating = out.indexOfFirst { it is PageStage.Translating && it.done == 0 }
        assertTrue(from < half && half < translating, out.toString())
        assertIs<PageStage.Done>(out.last())
    }

    @Test
    fun `each missing pack is its own step in order`() = runTest {
        val library = TranslatorPack("library", "Offline translator", 7_000_000)
        val jaEn = TranslatorPack("ja-en", "Japanese → English model", 30_000_000)
        val enEs = TranslatorPack("en-es", "English → Spanish model", 40_000_000)
        val packs = Packs(listOf(library, jaEn, enEs))
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("あ")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "es").toList()
        assertEquals(
            listOf("library", "ja-en", "en-es"),
            out.filterIsInstance<PageStage.DownloadingPack>().map { it.pack.id },
        )
        assertEquals(listOf("library", "ja-en", "en-es"), packs.downloads)
        assertIs<PageStage.Done>(out.last())
    }

    @Test
    fun `a progressing pack does not time out`() = runTest {
        val pack = TranslatorPack("ja-en", "Japanese → English model", 100)
        val packs = Packs(listOf(pack)) { _, onBytes ->
            for (minute in 1..10) {
                delay(60.seconds)
                onBytes(minute * 10L)
            }
        }
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("あ")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "en").toList()
        assertTrue(out.none { it is PageStage.Failed }, out.toString())
        assertIs<PageStage.Done>(out.last())
        assertEquals(10.minutes.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `a stalled pack times out`() = runTest {
        val pack = TranslatorPack("ja-en", "Japanese → English model", 100)
        val tr = Translator()
        val packs = Packs(listOf(pack)) { _, onBytes ->
            onBytes(10)
            awaitCancellation()
        }
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("あ")), tr, PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed(packTimeoutMessage(pack), retryable = true), out.last())
        assertEquals("Couldn't download the Japanese → English model. Check your connection and retry.", packTimeoutMessage(pack))
        assertEquals(PagePipeline.PACK_TIMEOUT.inWholeMilliseconds, currentTime)
        assertTrue(tr.calls.isEmpty())
    }

    @Test
    fun `pack failure maps to its message and retryable flag`() = runTest {
        suspend fun failWith(e: Exception): PageStage {
            val packs = Packs(listOf(TranslatorPack("library", "Offline translator", 7_000_000))) { _, _ -> throw e }
            return PagePipeline(Stages(listOf(bubble(0)), reads("あ")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
                .run("u", img, "ja", "en").toList().last()
        }
        val noRoute = "No offline model for Tagalog → English. Pick Ollama or Custom in Settings → Translation."
        assertEquals(PageStage.Failed(noRoute, retryable = false, translatorUnavailable = true), failWith(TranslatorPackUnavailable(noRoute, retryable = false)))
        val offline = "Couldn't load the offline model list. Check your connection and retry."
        assertEquals(PageStage.Failed(offline, retryable = true), failWith(TranslatorPackUnavailable(offline, retryable = true)))
    }

    @Test
    fun `missing pack failure maps to its message`() = runTest {
        val offline = "Couldn't load the offline model list. Check your connection and retry."
        val packs = object : LanguagePacks {
            override suspend fun missing(source: String, target: String): List<TranslatorPack> = throw TranslatorPackUnavailable(offline, retryable = true)
            override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = Unit
        }
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("あ")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
            .run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed(offline, retryable = true), out.last())
    }

    @Test
    fun translateCallHangs_failsRetryable_afterTranslateTimeout() = runTest {
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("a")), Translator(hang = true), PageStores(cache()), lookup(), dispatcher = StandardTestDispatcher(testScheduler))
            .run("u", img, "fr", "en").toList()
        assertEquals(PageStage.Failed("Translation timed out.", retryable = true), out.last())
        assertEquals(PagePipeline.TRANSLATE_TIMEOUT.inWholeMilliseconds, currentTime)
    }

    @Test
    fun translatorsOwnTimeout_failsRetryable() = runTest {
        val own = Translator(ownTimeout = true)
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("a")), own, PageStores(cache()), lookup(), dispatcher = StandardTestDispatcher(testScheduler))
            .run("u", img, "fr", "en").toList()
        assertEquals(PageStage.Failed("Translation timed out.", retryable = true), out.last())
    }

    @Test
    fun parentCancelDuringTranslate_emitsNoFailed() = runTest {
        val out = mutableListOf<PageStage>()
        val job = launch {
            PagePipeline(Stages(listOf(bubble(0)), reads("a")), Translator(hang = true), PageStores(cache()), lookup(), dispatcher = StandardTestDispatcher(testScheduler))
                .run("u", img, "fr", "en").toList(out)
        }
        advanceTimeBy(1.seconds)
        job.cancelAndJoin()
        assertTrue(out.none { it is PageStage.Failed })
    }

    @Test
    fun cancelledDuringPackDownload_emitsNoFailed() = runTest {
        val packs = Packs(listOf(mlPack("ja"))) { _, _ -> awaitCancellation() }
        val out = mutableListOf<PageStage>()
        val job = launch {
            PagePipeline(Stages(listOf(bubble(0)), reads("あ")), Translator(), PageStores(cache()), lookup(), packs, StandardTestDispatcher(testScheduler))
                .run("u", img, "ja", "en").toList(out)
        }
        advanceTimeBy(1.minutes)
        assertEquals(PageStage.DownloadingPack(mlPack("ja")), out.last())
        job.cancelAndJoin()
        advanceUntilIdle()
        assertTrue(out.none { it is PageStage.Failed })
    }

    @Test
    fun styleChange_sameTarget_lettersAgain_withoutTranslatorOrStages() = runTest {
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        stages.log.clear(); stages.sizes.clear()
        val translatorCalls = tr.calls.size

        val out = pipeline.run("u", img, "ja", "en", style = LetterStyle(0.6f)).toList()
        assertTrue(out.dropLast(2).all { it is PageStage.Translating })
        assertEquals(PageStage.Lettering, out[out.size - 2])
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals(translatorCalls, tr.calls.size)
        assertEquals(listOf("letter"), stages.log)
        assertEquals(listOf(0.6f), stages.sizes)
        assertEquals(0.6f, done.result.style.size)
        assertEquals("T:こんにちは", done.result.bubbles.single().translation)
    }

    @Test
    fun cachedHit_requiresSameStyle() = runTest {
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val pipeline = PagePipeline(stages, Translator(), PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en", style = LetterStyle(0.7f)).toList()
        stages.log.clear()

        val out = pipeline.run("u", img, "ja", "en", style = LetterStyle(0.7f)).toList()
        assertEquals(1, out.size)
        assertIs<PageStage.Done>(out.single())
        assertTrue(stages.log.isEmpty())
    }

    @Test
    fun reletter_sizeOnly_neverCallsImage() = runTest {
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        val translatorCalls = tr.calls.size
        var imageCalls = 0

        val out = assertNotNull(pipeline.reletter("u", null, "en", LetterStyle(0.5f)) { imageCalls++; img }).toList()
        assertEquals(0, imageCalls)
        assertEquals(translatorCalls, tr.calls.size)
        assertEquals(0.5f, assertIs<PageStage.Done>(out.last()).result.style.size)
    }

    @Test
    fun targetChange_stillTranslatesEveryUneditedBubble() = runTest {
        val stages = Stages(listOf(bubble(0), bubble(1)), reads("a", "b"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        tr.calls.clear()

        val done = assertIs<PageStage.Done>(pipeline.run("u", img, "ja", "es").toList().last())
        assertEquals(listOf("a", "b"), tr.calls.map { it.first })
        assertEquals(listOf("T:a", "T:b"), done.result.bubbles.map { it.translation })
    }

    @Test
    fun reletter_newTarget_translatesAndLetters_fromTheCachedReading() = runTest {
        val c = cache()
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(c), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        stages.log.clear()

        val out = assertNotNull(pipeline.reletter("u", null, "es", LetterStyle()) { img }).toList()
        assertEquals(listOf("letter"), stages.log) // no detect, read or clean
        assertEquals(Triple("こんにちは", "ja", "es"), tr.calls.last())
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals("es", done.result.targetLang)
        assertEquals("T:こんにちは", done.result.bubbles.single().translation)
        assertEquals(done.renderedPath, c.get("u", "es")?.renderedPath)
    }

    @Test
    fun reletter_nothingCached_orReadAsAnotherLanguage_isNull() = runTest {
        val c = cache()
        val pipeline = PagePipeline(Stages(listOf(bubble(0)), reads("hola")), Translator(), PageStores(c), lookup())
        assertNull(pipeline.reletter("u", null, "en", LetterStyle()) { img })
        pipeline.run("u", img, "es", "en").toList()
        assertNull(pipeline.reletter("u", "fr", "de", LetterStyle()) { img })
        assertNotNull(pipeline.reletter("u", "es", "de", LetterStyle()) { img })
    }

    @Test
    fun fresh_orAnotherStatedSource_readsAgainInsteadOfTheCache() = runTest {
        val c = cache()
        val stages = Stages(listOf(bubble(0)), reads("hola"))
        val pipeline = PagePipeline(stages, Translator(), PageStores(c), lookup())
        pipeline.run("u", img, "es", "en").toList()
        stages.log.clear()

        assertIs<PageStage.Done>(pipeline.run("u", img, "es", "en").toList().single()) // cache hit
        assertEquals(emptyList(), stages.log)
        pipeline.run("u", img, "es", "en", fresh = true).toList()
        assertEquals(listOf("detect", "read", "clean", "letter"), stages.log)
        stages.log.clear()
        pipeline.run("u", img, "pt", "en").toList()
        assertEquals(listOf("detect", "read", "clean", "letter"), stages.log)
    }

    @Test
    fun run_cachedForAnotherTarget_lettersFromTheReading_keepingEdits() = runTest {
        val c = cache()
        val stages = Stages(listOf(bubble(0), bubble(1)), reads("あ", "い"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(c), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        assertNotNull(pipeline.editBubble("u", 1, "Mine"))
        stages.log.clear()
        val calls = tr.calls.size

        val done = assertIs<PageStage.Done>(pipeline.run("u", img, "ja", "es").toList().last())
        assertEquals(listOf("letter"), stages.log) // no detect, read or clean
        assertEquals(listOf(Triple("あ", "ja", "es")), tr.calls.drop(calls))
        assertEquals("es", done.result.targetLang)
        assertEquals("Mine", done.result.bubbles[1].edit)
        // Auto-detect takes the reading too; another stated source reads again.
        assertIs<PageStage.Done>(pipeline.run("u", img, null, "fr").toList().last())
        assertEquals(listOf("letter", "letter"), stages.log)
        pipeline.run("u", img, "zh", "de").toList()
        assertEquals(listOf("letter", "letter", "detect", "read", "clean", "letter"), stages.log)
    }

    @Test
    fun retranslateBubble_noSourceText_failsInsteadOfBlanking() = runTest {
        val c = cache()
        val tr = Translator()
        val pipeline = PagePipeline(Stages(listOf(bubble(0), bubble(1)), reads("あ", " ")), tr, PageStores(c), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        assertNotNull(pipeline.editBubble("u", 1, "Mine"))
        val calls = tr.calls.size

        assertTrue(runCatching { pipeline.retranslateBubble("u", 1) }.isFailure)
        assertEquals(calls, tr.calls.size)
        assertEquals("Mine", c.get("u", "en")?.result?.bubbles?.get(1)?.edit)
    }

    @Test
    fun signatureOnJapanesePage_isKept_notTranslatedCleanedOrLettered() = runTest {
        val stages = Stages(listOf(bubble(0), outside(1)), reads("今日こそ", "WFRO"))
        val tr = Translator()
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()

        assertTrue(assertIs<PageStage.Found>(out[1]).bubbles[1].keepOriginal)
        assertEquals(listOf("今日こそ"), tr.calls.map { it.first })
        assertEquals(listOf(0), stages.cleaned.single().map { it.id })
        assertTrue(stages.lettered.single()[1].keepOriginal)
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals(listOf(false, true), done.result.bubbles.map { it.keepOriginal })
    }

    @Test
    fun passthroughOutsideBalloon_isKept_afterTranslating() = runTest {
        val stages = Stages(listOf(bubble(0), outside(1)), reads("OK", "WFRO"))
        val tr = Translator(reply = { it })
        val done = assertIs<PageStage.Done>(PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "es", "en").toList().last())

        assertEquals(listOf("OK", "WFRO"), tr.calls.map { it.first })
        assertEquals(listOf(false, true), done.result.bubbles.map { it.keepOriginal })
        assertEquals(listOf(0), stages.cleaned.single().map { it.id })
    }

    @Test
    fun sfxOff_keepsAllTextOutsideBalloons_andSkipsTheirTranslation() = runTest {
        val stages = Stages(listOf(bubble(0), outside(1)), reads("今日こそ", "ドン"))
        val tr = Translator()
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "ja", "en", style = LetterStyle(sfx = false)).toList()

        assertTrue(assertIs<PageStage.Found>(out[1]).bubbles[1].keepOriginal)
        assertEquals(listOf("今日こそ"), tr.calls.map { it.first })
        assertEquals(listOf(0), stages.cleaned.single().map { it.id })
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals(listOf(false, true), done.result.bubbles.map { it.keepOriginal })
        assertEquals("", done.result.bubbles[1].translation)
    }

    @Test
    fun reletter_sfxTurnedOn_loadsImage_cleansAgain_translatesOnlyTheNewOnes() = runTest {
        val stages = Stages(listOf(bubble(0), outside(1)), reads("今日こそ", "ドン"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en", style = LetterStyle(sfx = false)).toList()
        stages.log.clear(); stages.cleaned.clear(); tr.calls.clear()
        var imageCalls = 0

        val out = assertNotNull(pipeline.reletter("u", null, "en", LetterStyle(sfx = true)) { imageCalls++; img }).toList()
        assertEquals(1, imageCalls)
        assertEquals(listOf("clean", "letter"), stages.log) // no detect or read
        assertEquals(listOf(0, 1), stages.cleaned.single().map { it.id })
        assertEquals(listOf("ドン"), tr.calls.map { it.first })
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals(listOf(false, false), done.result.bubbles.map { it.keepOriginal })
        assertEquals("T:ドン", done.result.bubbles[1].translation)
    }

    @Test
    fun reletter_keptSetUnchanged_reusesCleanPng() = runTest {
        val stages = Stages(listOf(bubble(0), outside(1)), reads("今日こそ", "WFRO"))
        val tr = Translator()
        val pipeline = PagePipeline(stages, tr, PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        stages.log.clear(); stages.cleaned.clear(); tr.calls.clear()
        var imageCalls = 0

        val out = assertNotNull(pipeline.reletter("u", null, "en", LetterStyle(0.6f)) { imageCalls++; img }).toList()
        assertEquals(0, imageCalls)
        assertEquals(listOf("letter"), stages.log)
        assertTrue(tr.calls.isEmpty())
        assertTrue(assertIs<PageStage.Done>(out.last()).result.bubbles[1].keepOriginal)
    }

    @Test
    fun onlyKeptBubbles_isNoText() = runTest {
        // Kept before translating: nothing reaches the translator.
        val tr = Translator()
        val stages = Stages(listOf(outside(0)), reads("WFRO"))
        val out = PagePipeline(stages, tr, PageStores(cache()), lookup()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.NoText, out.last())
        assertTrue(tr.calls.isEmpty())
        assertTrue("clean" !in stages.log)

        // Kept after translating: the translator passed it through.
        val echo = Translator(reply = { it })
        val stages2 = Stages(listOf(outside(0)), reads("WFRO"))
        val out2 = PagePipeline(stages2, echo, PageStores(cache()), lookup()).run("v", img, "es", "en").toList()
        assertEquals(PageStage.NoText, out2.last())
        assertTrue("clean" !in stages2.log)
    }

    @Test
    fun editOrRetranslate_keptBubble_isNull() = runTest {
        val pipeline = PagePipeline(Stages(listOf(bubble(0), outside(1)), reads("今日こそ", "WFRO")), Translator(), PageStores(cache()), lookup())
        pipeline.run("u", img, "ja", "en").toList()
        assertNull(pipeline.editBubble("u", 1, "Mine"))
        assertNull(pipeline.retranslateBubble("u", 1))
    }

    /** A downloaded chapter whose store holds English, and the `file://` URL of its first page. */
    private fun storeChapter(): Pair<ChapterStore, String> {
        val folder = File(createTempDirectory("ppch").toFile().also { it.deleteOnExit() }, "My Manga/Ch 1").apply { mkdirs() }
        val store = ChapterStore(folder.absolutePath)
        store.begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "i", source = "ja", target = "en", pages = 1))
        return store to "file://" + File(folder, "000.png").absolutePath.replace(" ", "%20")
    }

    @Test
    fun chapterStorePage_cachedHitServedFromStore_noStagesRun() = runTest {
        val (store, url) = storeChapter()
        val c = cache()
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val pipeline = PagePipeline(stages, Translator(), PageStores(c), lookup())
        val first = assertIs<PageStage.Done>(pipeline.run(url, img, "ja", "en").toList().last())
        assertEquals(first, store.cache.get(url, "en"))
        assertNull(c.reading(url)) // never in the app cache
        stages.log.clear()

        val out = pipeline.run(url, img, "ja", "en").toList()
        assertEquals(listOf<PageStage>(first), out)
        assertTrue(stages.log.isEmpty())
    }

    @Test
    fun chapterStorePage_otherTarget_reletterWritesToCache_storeKeepsItsTarget() = runTest {
        val (store, url) = storeChapter()
        val c = cache()
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val pipeline = PagePipeline(stages, Translator(), PageStores(c), lookup())
        val inStore = assertIs<PageStage.Done>(pipeline.run(url, img, "ja", "en").toList().last())
        stages.log.clear()

        val out = assertNotNull(pipeline.reletter(url, null, "es", LetterStyle()) { img }).toList()
        assertEquals(listOf("letter"), stages.log) // lettered from the store's reading
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals("es", done.result.targetLang)
        assertEquals(done, c.get(url, "es"))
        assertEquals(inStore, store.cache.get(url, "en"))
        assertEquals("en", store.info()?.target)
    }
}
