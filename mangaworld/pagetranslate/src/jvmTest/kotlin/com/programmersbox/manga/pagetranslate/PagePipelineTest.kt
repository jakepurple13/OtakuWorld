package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import com.programmersbox.manga.pagetranslate.stage.Letterer
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import com.programmersbox.manga.pagetranslate.stage.TextDetector
import com.programmersbox.manga.pagetranslate.stage.TextReader
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PagePipelineTest {
    private val img = PixelImage(2, 2, IntArray(4) { 0xFF112233.toInt() })
    private fun bubble(id: Int, source: String = "") = Bubble(id, Box(0f, 0f, 1f, 1f), null, false, false, source)

    private class Translator(
        val detected: String? = null,
        val fail: Throwable? = null,
        val reply: (String) -> String = { "T:$it" },
    ) : TranslationHandler {
        val calls = mutableListOf<Triple<String, String, String>>()
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override suspend fun translate(text: String, source: String, target: String): String {
            calls += Triple(text, source, target)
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

    private fun reads(vararg texts: String) = { _: SourceScript, b: List<Bubble> ->
        b.mapIndexed { i, x -> x.copy(source = texts[i]) }
    }

    private fun cache() = PageCache(createTempDirectory("pp").toFile().also { it.deleteOnExit() }.absolutePath)

    @Test
    fun emitsFindingFoundLetteringDone_inOrder() = runTest {
        val stages = Stages(listOf(bubble(0)), reads("こんにちは"))
        val out = PagePipeline(stages, Translator(), cache()).run("u", img, "ja", "en").toList()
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
        val out = PagePipeline(stages, tr, cache()).run("u", img, "ja", "en").toList()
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
        val out = PagePipeline(Stages(emptyList(), reads()), Translator(), cache()).run("u", img, "ja", "en").toList()
        assertEquals(listOf<PageStage>(PageStage.Finding, PageStage.NoText), out)
    }

    @Test
    fun noBubbles_emitsNoText_andNeverCallsTranslator() = runTest {
        val tr = Translator()
        val out = PagePipeline(Stages(emptyList(), reads()), tr, cache()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.NoText, out.last())
        assertTrue(tr.calls.isEmpty())
    }

    @Test
    fun sameLanguage_skipsTranslator() = runTest {
        val tr = Translator()
        val stages = Stages(listOf(bubble(0)), reads("hi"))
        val out = PagePipeline(stages, tr, cache()).run("u", img, "EN-us", "en").toList()
        assertEquals(PageStage.SameLanguage, out.last())
        assertTrue(tr.calls.isEmpty())
        assertTrue("clean" !in stages.log)
    }

    @Test
    fun translatorThrows_emitsFailed_andCachesNothing() = runTest {
        val c = cache()
        val tr = Translator(fail = IllegalArgumentException("bad pair"))
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("x")), tr, c).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed("bad pair"), out.last())
        assertEquals(null, c.get("u", "en"))
    }

    @Test
    fun autoDetect_usesDetectedLanguage_andRereadsWithRightScript() = runTest {
        val tr = Translator(detected = "ja")
        val stages = Stages(listOf(bubble(0)), reads("こん"))
        val out = PagePipeline(stages, tr, cache()).run("u", img, null, "en").toList()
        assertEquals(listOf(SourceScript.Japanese), stages.scripts)
        val done = assertIs<PageStage.Done>(out.last())
        assertEquals("ja", done.result.sourceLang)
        assertEquals("ja", tr.calls.single().second)

        val tr2 = Translator(detected = "fr")
        val stages2 = Stages(listOf(bubble(0)), reads("salut"))
        PagePipeline(stages2, tr2, cache()).run("u", img, null, "en").toList()
        assertEquals(listOf(SourceScript.Japanese, SourceScript.PaddleBuiltIn), stages2.scripts)
    }

    @Test
    fun autoDetect_undetectable_failsWithMessage() = runTest {
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("?")), Translator(detected = null), cache())
            .run("u", img, null, "en").toList()
        assertEquals(PageStage.Failed("Couldn't tell the page language", retryable = false), out.last())
    }

    @Test
    fun longStrip_failsPermanently_beforeAnyStage() = runTest {
        val c = cache()
        val tr = Translator()
        val stages = Stages(listOf(bubble(0)), reads("a"))
        for (strip in listOf(PixelImage(10, 31, IntArray(310)), PixelImage(31, 10, IntArray(310)))) {
            val out = PagePipeline(stages, tr, c).run("u", strip, "ja", "en").toList()
            assertEquals(listOf<PageStage>(PageStage.Failed("Long-strip pages aren't supported yet", retryable = false)), out)
        }
        assertTrue(stages.log.isEmpty())
        assertTrue(tr.calls.isEmpty())
        assertEquals(null, c.get("u", "en"))

        // 3:1 exactly still runs.
        val out = PagePipeline(stages, tr, c).run("u", PixelImage(10, 30, IntArray(300)), "ja", "en").toList()
        assertIs<PageStage.Done>(out.last())
    }

    @Test
    fun outOfMemory_inAStage_emitsFailed() = runTest {
        val stages = Stages(listOf(bubble(0))) { _, _ -> throw OutOfMemoryError("too big") }
        val out = PagePipeline(stages, Translator(), cache()).run("u", img, "ja", "en").toList()
        val failed = assertIs<PageStage.Failed>(out.last())
        assertTrue(failed.retryable)
    }

    @Test
    fun unsupportedDevice_failsWithoutRetry() = runTest {
        val stages = Stages(listOf(bubble(0))) { _, _ -> throw PageTranslationUnsupported("Page translation isn't supported on this device") }
        val out = PagePipeline(stages, Translator(), cache()).run("u", img, "ja", "en").toList()
        assertEquals(PageStage.Failed("Page translation isn't supported on this device", retryable = false), out.last())
    }

    @Test
    fun mihonOtherAndMulti_areAutoDetect() = runTest {
        for (lang in listOf("other", "multi", "all")) {
            val tr = Translator(detected = "fr")
            val stages = Stages(listOf(bubble(0)), reads("salut"))
            val done = assertIs<PageStage.Done>(PagePipeline(stages, tr, cache()).run("u", img, lang, "en").toList().last())
            assertEquals("fr", done.result.sourceLang, lang)
            assertEquals(listOf(SourceScript.Japanese, SourceScript.PaddleBuiltIn), stages.scripts, lang)
        }
    }

    @Test
    fun cachedPage_returnsDoneWithoutStages() = runTest {
        val c = cache()
        val stages = Stages(listOf(bubble(0)), reads("a"))
        val p = PagePipeline(stages, Translator(), c)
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
        PagePipeline(stages, tr, cache()).run("u", img, "ja", "en").toList()
        assertEquals(listOf("こんにちは", "Hellothere"), tr.calls.map { it.first })

        val tr2 = Translator()
        val stages2 = Stages(listOf(bubble(0)), reads("Hello\n  there"))
        PagePipeline(stages2, tr2, cache()).run("v", img, "en", "fr").toList()
        assertEquals(listOf("Hello there"), tr2.calls.map { it.first })
    }

    @Test
    fun blankTranslation_keepsBubble() = runTest {
        val out = PagePipeline(Stages(listOf(bubble(0)), reads("a")), Translator(reply = { "" }), cache())
            .run("u", img, "fr", "en").toList()
        assertEquals("", assertIs<PageStage.Done>(out.last()).result.bubbles.single().translation)
    }
}
