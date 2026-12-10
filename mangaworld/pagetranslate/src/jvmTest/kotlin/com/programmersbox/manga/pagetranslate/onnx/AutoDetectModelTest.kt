package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.model.decodePng
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import com.programmersbox.manga.pagetranslate.stage.Letterer
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.io.File
import java.net.URI
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Real detection and reading on real comic pages whose language is unknown, with a fake
 * translator that guesses the language from the script. Downloads ~60 MB of models plus two
 * pages, so it only runs with `-Potaku.modelTests=true`; otherwise it is skipped.
 *
 * Pages: Pepper&Carrot episode 1, David Revoy, CC-BY 4.0 (https://www.peppercarrot.com).
 * They are downloaded at test time and checked against the pinned SHA-256, never committed.
 */
class AutoDetectModelTest {

    @Test
    fun spanishPage_readsSpanishWords(): Unit = runBlocking {
        assumeModelTests()
        val (detectedOn, text) = readPage("es", "7a666e25b603ea3e51a50b29fa889e6c50cab858c957cf53633c6286e601a21e")
        // Balloons on this page: "...y el toque final." and "...mmm quizás no sea suficiente."
        val words = listOf("toque", "final", "quizás", "quizas", "suficiente")
        // Detection must see readable Spanish, not the Japanese reader's guess at Latin letters.
        assertTrue(words.any { detectedOn.contains(it, ignoreCase = true) }, "detection saw no Spanish word: $detectedOn")
        assertTrue(words.any { text.contains(it, ignoreCase = true) }, "no Spanish word in: $text")
    }

    @Test
    fun japanesePage_readsKana(): Unit = runBlocking {
        assumeModelTests()
        val (_, text) = readPage("ja", "3bef9922e09cea66ab12271da0070025768ae9bc5d286f41ced617468131267e")
        assertTrue(text.any { it.isKana() }, "no kana in: $text")
    }

    /**
     * Runs page 01 in [lang] through the pipeline with no source language. Returns the text
     * language detection ran on, and every bubble's final text.
     */
    private suspend fun readPage(lang: String, sha256: String): Pair<String, String> {
        val store = store()
        val image = decodePng(fixture("${lang}_Pepper-and-Carrot_by-David-Revoy_E01P01.jpg", sha256))
        val cache = PageCache(createTempDirectory("autodetect").toFile().also { it.deleteOnExit() }.absolutePath)
        val guess = ScriptGuess()
        val out = OnnxSessions(store::path).use { sessions ->
            PagePipeline(RealReading(OnnxStageFactory(sessions, NoLetterer)), guess, cache)
                .run("$lang-01", image, null, "en").toList()
        }
        val found = assertNotNull(out.filterIsInstance<PageStage.Found>().lastOrNull(), "no Found stage: ${out.last()}")
        val text = found.bubbles.joinToString(" | ") { it.source }
        println("[$lang] detected on: ${guess.inputs}")
        println("[$lang] ${out.last()::class.simpleName} as ${found.sourceLang}: $text")
        return guess.inputs.joinToString(" ") to text
    }

    private fun assumeModelTests() =
        assumeTrue("set -Potaku.modelTests=true", System.getProperty("otaku.modelTests") == "true")

    /** Detection and both readers; no cleaner (the fake cleaner below skips it). */
    private suspend fun store(): ModelStore {
        val dir = System.getProperty("otaku.modelDir") ?: "build/test-models"
        val manifest = ModelManifestSpec(
            detector = ModelManifest.detector, bubbles = ModelManifest.bubbles,
            japaneseReader = ModelManifest.japaneseReader, paddleReader = ModelManifest.paddleReader,
            cleaner = emptyList(),
        )
        val client = HttpClient(OkHttp)
        val store = ModelStore(client, dir, manifest)
        client.use {
            for (script in SourceScript.entries) assertEquals(ModelDownload.Done, store.ensure(script).last())
        }
        return store
    }

    private fun fixture(name: String, sha256: String): ByteArray {
        val dir = File(System.getProperty("otaku.modelDir") ?: "build/test-models", "peppercarrot").apply { mkdirs() }
        val file = File(dir, name)
        if (!file.exists() || file.readBytes().sha256() != sha256) {
            val bytes = URI("$PAGES/$name").toURL().readBytes()
            assertEquals(sha256, bytes.sha256(), "fixture $name changed upstream")
            file.writeBytes(bytes)
        }
        return file.readBytes()
    }

    private fun ByteArray.sha256() =
        MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

    /** Real detector and readers; cleaning and lettering are skipped (the image passes through). */
    private class RealReading(private val real: StageFactory) : StageFactory by real {
        override suspend fun cleaner() = object : Cleaner {
            override suspend fun clean(image: PixelImage, bubbles: List<Bubble>) = image
        }
    }

    private object NoLetterer : Letterer {
        override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float) = clean
    }

    /** Language from the script alone: kana -> ja, Han -> zh, Latin letters -> es (this test's pages). */
    private class ScriptGuess : TranslationHandler {
        /** Every text detection ran on. */
        val inputs = mutableListOf<String>()

        override suspend fun detectLanguage(text: String): String? {
            inputs += text
            return when {
                text.any { it.isKana() } -> "ja"
                text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } -> "zh"
                text.count { it.isLetter() && Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN } >= 3 -> "es"
                else -> null
            }
        }

        override suspend fun translate(text: String, source: String, target: String) = text
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override fun clear() = Unit
    }

    private companion object {
        const val PAGES = "https://www.peppercarrot.com/0_sources/ep01_Potion-of-Flight/low-res"

        fun Char.isKana() = this in '぀'..'ヿ'
    }
}
