package com.programmersbox.manga.pagetranslate.models

import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.readers.UserReader

data class ModelFile(val name: String, val bytes: Long, val sha256: String, val licence: String)

/** A user reader's model, named by its path under the models dir. */
val UserReader.modelFile: ModelFile get() = ModelFile(model, modelBytes, modelSha256, licence = "")

/** A user reader's dictionary; its hash is not kept (empty: not verified). */
val UserReader.dictionaryFile: ModelFile get() = ModelFile(dictionary, dictionaryBytes, sha256 = "", licence = "")

/** One model as Settings and the first-time prompt show it: [label] over the [files] it needs. */
data class ModelGroup(val id: String, val label: String, val files: List<ModelFile>) {
    val bytes: Long get() = files.sumOf { it.bytes }
    val licences: List<String> get() = files.map { it.licence }.distinct()
}

/** Model groups; [ModelManifest] is the shipped instance, tests build their own. */
open class ModelManifestSpec(
    val detector: List<ModelFile>,
    val bubbles: List<ModelFile>,
    val japaneseReader: List<ModelFile>,
    val paddleReader: List<ModelFile>,
    val cleaner: List<ModelFile>,
) {
    fun required(script: SourceScript): List<ModelFile> = when (script) {
        SourceScript.Japanese -> detector + bubbles + japaneseReader + cleaner
        SourceScript.PaddleBuiltIn -> detector + bubbles + paddleReader + cleaner
        // A user reader replaces Paddle's recogniser only: it still reads the lines Paddle's line detector finds.
        is SourceScript.User -> required(SourceScript.PaddleBuiltIn) + script.reader.modelFile + script.reader.dictionaryFile
    }

    /** Every model, in pipeline order; groups without files are left out. */
    fun groups(): List<ModelGroup> = listOf(
        ModelGroup("detector", "Text finder", detector),
        ModelGroup("bubbles", "Bubble finder", bubbles),
        ModelGroup("japaneseReader", "Japanese reader", japaneseReader),
        ModelGroup("paddleReader", "Chinese and Latin reader", paddleReader),
        ModelGroup("cleaner", "Cleaner", cleaner),
    ).filter { it.files.isNotEmpty() }

    /** The group holding [file] (matched by name); null for a file not in this manifest. */
    fun groupOf(file: ModelFile): ModelGroup? = groups().firstOrNull { g -> g.files.any { it.name == file.name } }
}

/** Files are downloaded on request from LemonMTL's model repo, never bundled. */
object ModelManifest : ModelManifestSpec(
    detector = listOf(
        ModelFile("animetext_yolo12n.onnx", 10502045, "1964b71a8ff4f12920ac4fba9abde57ed7b0ef5c41bd50a78df85b7dc19c2e14", "GPL-3.0"),
    ),
    bubbles = listOf(
        ModelFile("comic_text_bubble_detector_int8.onnx", 11120765, "5fe9e4f576e49d4e7e8b0e029d6d3cdc252abd4694113e1cae120e62c931ea79", "Apache-2.0"),
    ),
    japaneseReader = listOf(
        ModelFile("charspot_nano.onnx", 6926056, "f4fc3f4d59f982f050dd4f57bde0e8d7335041a224c3813a5dfbc20c34b0e28c", "CC BY-NC-SA 4.0"),
        ModelFile("charspot_nano_vocab.json", 48538, "9f1059427b54216c869dbf1244157f86bef74b1a0061c46a6001402c6f0c1dbf", "CC BY-NC-SA 4.0"),
    ),
    paddleReader = listOf(
        ModelFile("paddle_v6_small_det.onnx", 9880512, "d73e0058b7a8086bbd57f3d10b8bcd4ff95363f67e06e2762b5e814fe9c9410e", "Apache-2.0"),
        ModelFile("paddle_v6_small_rec.onnx", 21159378, "5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634", "Apache-2.0"),
        ModelFile("paddle_v6_dict_18708.json", 131073, "46f800890c516f8a4e9e9d690f1ef9dc8d36782333463363d80307d572acb8be", "Apache-2.0"),
    ),
    cleaner = listOf(
        ModelFile("hayai_inpaint_nano_512.onnx", 9198267, "77780a305b84485df69eac2405fff715efd3ba36bef94ccec552dcda44197f4e", "Apache-2.0"),
    ),
) {
    const val BASE = "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/"
}
