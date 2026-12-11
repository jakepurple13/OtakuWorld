package com.programmersbox.manga.pagetranslate.readers

/**
 * Checks a reader before it is saved, in order: "Model opens", "Dictionary matches the model",
 * "Reads sample text". A failed check stops the later ones, so they are left out of the result.
 */
interface ReaderCheck {
    /** Checks the model at [modelPath] (an absolute path) with its parsed [dictionary]. */
    suspend fun run(modelPath: String, dictionary: List<String>): List<CheckResult>
}

/** One check row: [title] passed or not, with [detail] saying what was found. */
data class CheckResult(val title: String, val passed: Boolean, val detail: String)
