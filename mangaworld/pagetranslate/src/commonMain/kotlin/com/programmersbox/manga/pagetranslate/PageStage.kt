package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.readers.READER_FILES_MISSING

sealed interface PageStage {
    data object Finding : PageStage
    /**
     * [width] and [height] are the page image's, the space [bubbles] boxes are in.
     * [sourceLang] is the language the text was read as (primary subtag), stated or detected.
     * [detected] is true only when the language came from real detection on this page, not a stated or remembered one.
     */
    data class Found(val bubbles: List<Bubble>, val width: Int, val height: Int, val sourceLang: String? = null, val detected: Boolean = false) : PageStage
    /**
     * The translator's [pack] is downloading; comes before [Translating]. [doneBytes] is how much
     * has arrived, null until the download reports bytes (ML Kit never does).
     */
    data class DownloadingPack(val pack: TranslatorPack, val doneBytes: Long? = null) : PageStage
    /**
     * [bubbles] are being translated in order: the first [done] of [total] have their translation.
     * Emitted once at 0 and again after each bubble. Same boxes and image size as [Found].
     */
    data class Translating(val bubbles: List<Bubble>, val width: Int, val height: Int, val done: Int, val total: Int) : PageStage
    data object Lettering : PageStage
    data class Done(val result: PageResult, val renderedPath: String, val cleanedPath: String) : PageStage
    data object NoText : PageStage
    /** No reader covers [language] (a primary subtag), stated or detected: nothing more runs for the page. */
    data class NoReader(val language: String) : PageStage
    data object SameLanguage : PageStage
    /**
     * [retryable] false: trying again gives the same result (long strip, unsupported device, unknown language).
     * [readerFilesMissing]: a user reader's files are gone, so every page it reads fails the same way.
     * [translatorUnavailable]: the translator can't work until a setting changes (no engine, no model, no offline
     * route, the offline translator won't start), so every page fails the same way.
     */
    data class Failed(
        val message: String,
        val retryable: Boolean = true,
        val readerFilesMissing: Boolean = false,
        val translatorUnavailable: Boolean = false,
    ) : PageStage {
        companion object {
            val ReaderFilesMissing = Failed(READER_FILES_MISSING, retryable = false, readerFilesMissing = true)
        }
    }
}

/** Page translation can't run here at all, e.g. ONNX Runtime won't load on this device. Not retryable. */
open class PageTranslationUnsupported(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)
