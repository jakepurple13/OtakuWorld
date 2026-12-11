package com.programmersbox.manga.pagetranslate.onnx

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import com.programmersbox.manga.pagetranslate.letter.ComposeLetterer
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifestSpec
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.readers.parseReaderDictionary
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Runs the reader checks on a real PP-OCRv5 Korean reader (monkt/paddleocr-onnx, pinned to a commit
 * and by sha256). Downloads ~13 MB from Hugging Face, so the tests that need it only run with
 * `-Potaku.modelTests=true`; otherwise they are skipped. The files are cached between runs.
 */
class OnnxReaderCheckTest {

    init {
        // The desktop app registers this when its window starts; a bare JVM test has to.
        @OptIn(InternalComposeUiApi::class)
        registerSkikoComposeImplementation()
    }

    private val check = OnnxReaderCheck(ComposeLetterer(createFontFamilyResolver(), Density(1f)))

    @Test
    fun matchingPairPassesAllThree(): Unit = runBlocking {
        val (model, dict) = koreanReader()

        val results = check.run(model, dict)

        assertEquals(listOf("Model opens", "Dictionary matches the model", "Reads sample text"), results.map { it.title })
        assertEquals(listOf(true, true, true), results.map { it.passed }, results.toString())
    }

    @Test
    fun wrongDictionaryFailsCheckTwoAndSkipsThree(): Unit = runBlocking {
        val (model, _) = koreanReader()

        val results = check.run(model, listOf("가", "나", "다"))

        assertEquals(2, results.size)
        assertEquals(true, results[0].passed)
        assertEquals(false, results[1].passed)
        assertEquals("Dictionary has 3 characters; the model expects ${"%,d".format(11945)}. Pick the dictionary that came with this model.", results[1].detail)
    }

    @Test
    fun notAnOnnxFailsCheckOne(): Unit = runBlocking {
        val fake = File(createTempDirectory("orc").toFile().apply { deleteOnExit() }, "rec.onnx")
        fake.writeText("not a model")

        val results = check.run(fake.absolutePath, listOf("가", "나", "다"))

        assertEquals(1, results.size)
        assertEquals("Model opens", results[0].title)
        assertFalse(results[0].passed)
    }

    /** The model's path and its parsed dictionary, downloaded once (sha256-checked) into the test model dir. */
    private suspend fun koreanReader(): Pair<String, List<String>> {
        assumeTrue("set -Potaku.modelTests=true", System.getProperty("otaku.modelTests") == "true")
        val dir = "${System.getProperty("otaku.modelDir") ?: "build/test-models"}/korean-ppocrv5"
        val rec = ModelFile("rec.onnx", 13401252, "322f140154c820fcb83c3d24cfe42c9ec70dd1a1834163306a7338136e4f1eaa", "Apache-2.0")
        val dict = ModelFile("dict.txt", 47451, "a88071c68c01707489baa79ebe0405b7beb5cca229f4fc94cc3ef992328802d7", "Apache-2.0")
        val manifest = ModelManifestSpec(
            detector = emptyList(), bubbles = emptyList(), japaneseReader = emptyList(),
            paddleReader = listOf(rec, dict), cleaner = emptyList(),
        )
        HttpClient(OkHttp).use { client ->
            val store = ModelStore(client, dir, manifest, baseUrl = BASE)
            val done = store.ensure(SourceScript.PaddleBuiltIn).last()
            // Offline or Hugging Face unreachable: skip rather than fail.
            assumeTrue("could not download the Korean reader: $done", done == ModelDownload.Done)
            return store.path(rec) to parseReaderDictionary(dict.name, File(store.path(dict)).readText())
        }
    }

    private companion object {
        const val BASE = "https://huggingface.co/monkt/paddleocr-onnx/resolve/7b02d0a30a07ba2b92ad1ff5a8941ae2c633de65/languages/korean/"
    }
}
