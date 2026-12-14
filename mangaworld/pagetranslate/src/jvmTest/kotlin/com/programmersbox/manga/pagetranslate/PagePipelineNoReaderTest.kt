package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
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
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Languages no reader covers are blocked; the page cache records which reader read a page. */
class PagePipelineNoReaderTest {
    private val img = PixelImage(2, 2, IntArray(4) { 0xFF112233.toInt() })
    private fun bubble(text: String = "") = Bubble(0, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 2f, 2f), false, false, text)
    private fun tmp() = createTempDirectory("ppnr").toFile().also { it.deleteOnExit() }

    private class Translator(val detected: String? = null) : TranslationHandler {
        var detects = 0
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String) = "T:$text"
        override suspend fun detectLanguage(text: String): String? {
            detects++
            return detected
        }

        override fun clear() = Unit
    }

    /** One bubble whose text is [text], whatever the reader. */
    private class Stages(val text: String) : StageFactory {
        val log = mutableListOf<String>()
        val scripts = mutableListOf<SourceScript>()
        override suspend fun detector() = object : TextDetector {
            override suspend fun detect(image: PixelImage): List<Bubble> {
                log += "detect"
                return listOf(Bubble(0, Box(0f, 0f, 1f, 1f), Box(0f, 0f, 2f, 2f), false, false))
            }
        }

        override suspend fun reader(script: SourceScript) = object : TextReader {
            override suspend fun read(image: PixelImage, bubbles: List<Bubble>): List<Bubble> {
                log += "read"; scripts += script
                return bubbles.map { it.copy(source = text) }
            }
        }

        override suspend fun cleaner() = object : Cleaner {
            override suspend fun clean(image: PixelImage, bubbles: List<Bubble>) = image
        }

        override fun letterer() = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float) = clean
        }

        override fun close() = Unit
    }

    private val modelsDir = tmp()
    private val store = UserReaderStore(modelsDir.absolutePath)
    private val lookup = ReaderLookup(store)

    /** Saves a reader for [lang]; [files] false leaves its files off the disk. */
    private fun reader(lang: String, id: String = "r", sha: String = "0123456789abcdef", files: Boolean = true): UserReader {
        val reader = UserReader(
            id = id, name = "Mine", languages = listOf(lang), model = "readers/$id/m.onnx", dictionary = "readers/$id/d.txt",
            modelBytes = 1, dictionaryBytes = 1, modelSha256 = sha, source = ReaderSource.Files,
            addedAt = 1, updatedAt = 1,
        )
        if (files) listOf(reader.model, reader.dictionary).forEach { File(modelsDir, it).apply { parentFile.mkdirs() }.writeText("a") }
        store.save(reader)
        return reader
    }

    private fun pipeline(stages: StageFactory, translator: TranslationHandler, cache: PageCache = PageCache(tmp().absolutePath)) =
        PagePipeline(stages, translator, PageStores(cache), lookup)

    @Test
    fun requestedUncoveredSourceEmitsNoReaderAndRunsNothing() = runTest {
        val stages = Stages("안녕")
        val tr = Translator()
        val out = pipeline(stages, tr).run("u", img, "ko", "en").toList()
        assertEquals(listOf<PageStage>(PageStage.NoReader("ko")), out)
        assertTrue(stages.log.isEmpty())
        assertEquals(0, tr.detects)
    }

    @Test
    fun rememberedUncoveredLanguage_doesNotBlock_theDetectedLanguageDecides() = runTest {
        val stages = Stages("あ")
        val out = pipeline(stages, Translator(detected = "ja")).run("u", img, null, "en", chapterLang = "ko").toList()
        assertIs<PageStage.Done>(out.last())
        assertTrue("detect" in stages.log)
        assertEquals("ja", assertIs<PageStage.Found>(out.first { it is PageStage.Found }).sourceLang)
    }

    @Test
    fun rememberedUncoveredLanguage_detectedAsIt_emitsNoReader() = runTest {
        val stages = Stages("annyeong")
        val out = pipeline(stages, Translator(detected = "ko")).run("u", img, null, "en", chapterLang = "ko").toList()
        assertEquals(PageStage.NoReader("ko"), out.last())
    }

    @Test
    fun detectedUncoveredEmitsNoReader() = runTest {
        val stages = Stages("privet")
        val out = pipeline(stages, Translator(detected = "ru")).run("u", img, null, "en").toList()
        assertEquals(PageStage.NoReader("ru"), out.last())
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts)
    }

    @Test
    fun detectedLanguageUsesUserReaderForReRead() = runTest {
        val reader = reader("ru")
        val stages = Stages("privet")
        val out = pipeline(stages, Translator(detected = "ru")).run("u", img, null, "en").toList()
        assertEquals(listOf(SourceScript.PaddleBuiltIn, SourceScript.User(reader)), stages.scripts)
        assertEquals(reader.revision, assertIs<PageStage.Done>(out.last()).result.reader)
    }

    @Test
    fun deletedReaderMidChapter() = runTest {
        val reader = reader("ko")
        val stages = Stages("안녕")
        val p = pipeline(stages, Translator())
        assertIs<PageStage.Done>(p.run("p1", img, "ko", "en").toList().last())
        assertEquals(listOf<SourceScript>(SourceScript.User(reader)), stages.scripts)

        store.delete(reader.id)
        stages.log.clear()
        assertEquals(listOf<PageStage>(PageStage.NoReader("ko")), p.run("p2", img, "ko", "en").toList())
        assertTrue(stages.log.isEmpty())
        // A page that reader read is not served from the cache either.
        assertEquals(listOf<PageStage>(PageStage.NoReader("ko")), p.run("p1", img, "ko", "en").toList())
    }

    @Test
    fun userReaderFilesMissing_failsBeforeAnyModelRuns() = runTest {
        reader("ko", files = false)
        val stages = Stages("안녕")
        val out = pipeline(stages, Translator()).run("u", img, "ko", "en").toList()
        assertEquals(listOf<PageStage>(PageStage.Failed.ReaderFilesMissing), out)
        assertEquals("Reader files are missing. Add the reader again in Settings.", PageStage.Failed.ReaderFilesMissing.message)
        assertEquals(false, PageStage.Failed.ReaderFilesMissing.retryable)
        assertTrue(stages.log.isEmpty())
    }

    @Test
    fun userReaderFilesMissing_atTheReRead_fails() = runTest {
        reader("ru", files = false)
        val stages = Stages("privet")
        val out = pipeline(stages, Translator(detected = "ru")).run("u", img, null, "en").toList()
        assertEquals(PageStage.Failed.ReaderFilesMissing, out.last())
        assertEquals(listOf<SourceScript>(SourceScript.PaddleBuiltIn), stages.scripts)
    }

    @Test
    fun doneRecordsTheBuiltInReader() = runTest {
        val ja = pipeline(Stages("あ"), Translator()).run("u", img, "ja", "en").toList().last()
        assertEquals("builtin:ja", assertIs<PageStage.Done>(ja).result.reader)
        val es = pipeline(Stages("hola"), Translator()).run("u", img, "es", "en").toList().last()
        assertEquals("builtin:paddle", assertIs<PageStage.Done>(es).result.reader)
    }

    private fun cached(cache: PageCache, url: String, lang: String, reader: String?) =
        cache.put(PageResult(url, 2, 2, lang, "en", listOf(bubble("old").copy(translation = "OLD")), reader = reader), img, img)

    @Test
    fun cachedPageFromOtherReaderRevisionIsReadAgain() = runTest {
        reader("ko", id = "ko1", sha = "bbbbbbbbbbbbbbbb")
        val cache = PageCache(tmp().absolutePath)
        cached(cache, "u", "ko", reader = "ko1@aaaaaaaaaaaa")
        val stages = Stages("안녕")
        val out = pipeline(stages, Translator(), cache).run("u", img, "ko", "en").toList()
        assertTrue("detect" in stages.log)
        assertEquals("ko1@bbbbbbbbbbbb", assertIs<PageStage.Done>(out.last()).result.reader)
    }

    @Test
    fun cachedPageFromTheCurrentReader_orAnOldBuiltInFile_isAHit() = runTest {
        reader("ko", id = "ko1", sha = "bbbbbbbbbbbbbbbb")
        val cache = PageCache(tmp().absolutePath)
        cached(cache, "k", "ko", reader = "ko1@bbbbbbbbbbbb")
        cached(cache, "e", "es", reader = null) // written before readers were recorded
        val stages = Stages("x")
        val p = pipeline(stages, Translator(), cache)
        assertIs<PageStage.Done>(p.run("k", img, "ko", "en").toList().single())
        assertIs<PageStage.Done>(p.run("e", img, "es", "en").toList().single())
        assertTrue(stages.log.isEmpty())
    }

    @Test
    fun cachedByTheBuiltInReader_userReaderAddedSince_isReadAgain() = runTest {
        val cache = PageCache(tmp().absolutePath)
        cached(cache, "u", "es", reader = null)
        val reader = reader("es")
        val stages = Stages("hola")
        pipeline(stages, Translator(), cache).run("u", img, "es", "en").toList()
        assertEquals(listOf<SourceScript>(SourceScript.User(reader)), stages.scripts)
    }

    @Test
    fun chapterStorePageFromAnotherReaderIsKept() = runTest {
        reader("ko", id = "ko1", sha = "bbbbbbbbbbbbbbbb")
        val folder = File(tmp(), "My Manga/Ch 1").apply { mkdirs() }
        val chapter = ChapterStore(folder.absolutePath)
        chapter.begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "i", source = "ko", target = "en", pages = 1))
        val url = "file://" + File(folder, "000.png").absolutePath.replace(" ", "%20")
        cached(chapter.cache, url, "ko", reader = "ko1@aaaaaaaaaaaa")
        val stages = Stages("안녕")
        assertIs<PageStage.Done>(pipeline(stages, Translator()).run(url, img, "ko", "en").toList().single())
        assertTrue(stages.log.isEmpty())
    }

    @Test
    fun reletterFromAChapterStoreReadingOfAnOlderReader_recordsTheCurrentReader() = runTest {
        reader("ko", id = "ko1", sha = "bbbbbbbbbbbbbbbb")
        val folder = File(tmp(), "My Manga/Ch 1").apply { mkdirs() }
        val chapter = ChapterStore(folder.absolutePath)
        chapter.begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "i", source = "ko", target = "en", pages = 1))
        val url = "file://" + File(folder, "000.png").absolutePath.replace(" ", "%20")
        cached(chapter.cache, url, "ko", reader = "ko1@aaaaaaaaaaaa")
        val cache = PageCache(tmp().absolutePath)
        val stages = Stages("안녕")
        val p = pipeline(stages, Translator(), cache)

        // Another target goes to the app cache, lettered from the store's reading.
        val done = assertIs<PageStage.Done>(p.run(url, img, "ko", "es").toList().last())
        assertTrue("detect" !in stages.log)
        assertEquals("ko1@bbbbbbbbbbbb", done.result.reader)
        // So the next open is a cache hit, not another read.
        assertEquals(listOf<PageStage>(done), p.run(url, img, "ko", "es").toList())
        assertTrue("detect" !in stages.log)
    }
}
