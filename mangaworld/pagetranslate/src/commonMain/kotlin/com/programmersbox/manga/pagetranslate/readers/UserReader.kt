package com.programmersbox.manga.pagetranslate.readers

import kotlinx.serialization.Serializable

/**
 * A text reader the user added: a PP-OCR recognition model plus its dictionary.
 * [model] and [dictionary] are paths relative to the models dir (`readers/<id>/<file>`).
 */
@Serializable
data class UserReader(
    val id: String,
    val name: String,
    val languages: List<String>,
    val model: String,
    val dictionary: String,
    val modelBytes: Long,
    val dictionaryBytes: Long,
    val modelSha256: String,
    val source: ReaderSource,
    val addedAt: Long,
    val updatedAt: Long,
) {
    /** Changes whenever the model file does; the page cache records it. */
    val revision: String get() = "$id@${modelSha256.take(12)}"
}

@Serializable
sealed interface ReaderSource {
    /** Downloaded from links; the validators let a later check see whether the files changed. */
    @Serializable
    data class Link(
        val modelUrl: String,
        val dictionaryUrl: String,
        val etag: String? = null,
        val lastModified: String? = null,
        val modelBytes: Long? = null,
    ) : ReaderSource

    /** Picked from the device. */
    @Serializable
    data object Files : ReaderSource
}

/** A user reader's files are gone from the disk; they are never downloaded, only added again. */
const val READER_FILES_MISSING = "Reader files are missing. Add the reader again in Settings."

/** Largest model or dictionary file a reader may use. */
const val MAX_READER_FILE_BYTES = 300L shl 20

/** Largest dictionary file a reader may use; real ones are well under 1 MB. */
const val MAX_DICTIONARY_BYTES = 16L shl 20
