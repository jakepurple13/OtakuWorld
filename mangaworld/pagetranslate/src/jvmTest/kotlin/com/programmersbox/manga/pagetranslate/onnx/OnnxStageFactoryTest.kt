package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.stage.Letterer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class OnnxStageFactoryTest {

    private val letterer = object : Letterer {
        override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float) = clean
    }

    @Test
    fun factory_returnsOnnxStages_withoutLoadingModels() = runTest {
        // Any model access fails the test: building the stages must stay lazy.
        val sessions = OnnxSessions { error("model ${it.name} opened during construction") }
        val factory = OnnxStageFactory(sessions, letterer)

        assertIs<OnnxTextDetector>(factory.detector())
        assertIs<CharSpotReader>(factory.reader(SourceScript.Japanese))
        assertIs<PaddleReader>(factory.reader(SourceScript.PaddleBuiltIn))
        assertIs<HayaiCleaner>(factory.cleaner())
        assertSame(letterer, factory.letterer())
        factory.close()
    }
}
