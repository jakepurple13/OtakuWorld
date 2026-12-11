package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.stage.Cleaner
import com.programmersbox.manga.pagetranslate.stage.Letterer
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import com.programmersbox.manga.pagetranslate.stage.TextDetector
import com.programmersbox.manga.pagetranslate.stage.TextReader

/** The ONNX stages over one [OnnxSessions]; models load on first use, not here. */
class OnnxStageFactory(
    private val sessions: OnnxSessions,
    private val letterer: Letterer,
) : StageFactory {
    override suspend fun detector(): TextDetector = OnnxTextDetector(sessions)

    override suspend fun reader(script: SourceScript): TextReader = when (script) {
        SourceScript.Japanese -> CharSpotReader(sessions)
        SourceScript.PaddleBuiltIn -> PaddleReader(sessions)
    }

    override suspend fun cleaner(): Cleaner = HayaiCleaner(sessions)

    override fun letterer(): Letterer = letterer

    override fun release(files: List<ModelFile>, then: () -> Unit) = sessions.evictThen(files, then)

    override fun close() = sessions.close()
}
