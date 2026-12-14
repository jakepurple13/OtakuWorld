package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.models.dictionaryFile
import com.programmersbox.manga.pagetranslate.models.modelFile
import com.programmersbox.manga.pagetranslate.readers.parseReaderDictionary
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
        SourceScript.PaddleBuiltIn -> paddleReader(
            model = ModelManifest.paddleReader.first { it.name.endsWith("_rec.onnx") },
            dictionary = ModelManifest.paddleReader.first { it.name.endsWith(".json") },
        )
        is SourceScript.User -> paddleReader(script.reader.modelFile, script.reader.dictionaryFile)
    }

    private fun paddleReader(model: ModelFile, dictionary: ModelFile) =
        PaddleReader(sessions, model) { parseReaderDictionary(dictionary.name, sessions.text(dictionary)) }

    override suspend fun cleaner(): Cleaner = HayaiCleaner(sessions)

    override fun letterer(): Letterer = letterer

    override fun release(files: List<ModelFile>, then: () -> Unit) = sessions.evictThen(files, then)

    override fun close() = sessions.close()
}
