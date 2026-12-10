package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.stage.Letterer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class OnnxSessionsTest {

    private var loads = 0
    private val sessions = OnnxSessions(
        loadEnvironment = {
            loads++
            throw UnsatisfiedLinkError("no onnxruntime for this platform")
        },
        modelPath = { error("no model should be opened") },
    )

    @Test
    fun nativeLoadFailure_isAnException_rememberedForLaterCalls() {
        repeat(2) {
            val e = assertFailsWith<IllegalStateException> { sessions.environment }
            assertEquals("Page translation isn't supported on this device", e.message)
            assertIs<UnsatisfiedLinkError>(e.cause)
        }
        assertFailsWith<IllegalStateException> { sessions.session(ModelManifest.detector.first()) }
        assertEquals(1, loads)
    }

    @Test
    fun nativeLoadFailure_endsPipelineInFailed() = runTest {
        val letterer = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float) = clean
        }
        val translator = object : TranslationHandler {
            override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
            override suspend fun translate(textToTranslate: String) = textToTranslate
            override suspend fun translate(text: String, source: String, target: String) = text
            override suspend fun detectLanguage(text: String): String? = null
            override fun clear() = Unit
        }
        val cache = PageCache(createTempDirectory("osn").toFile().also { it.deleteOnExit() }.absolutePath)
        val pipeline = PagePipeline(OnnxStageFactory(sessions, letterer), translator, PageStores(cache))

        val out = pipeline.run("u", PixelImage(4, 4, IntArray(16) { -1 }), "ja", "en").toList()

        assertEquals(PageStage.Failed("Page translation isn't supported on this device.", retryable = false), out.last())
    }
}
