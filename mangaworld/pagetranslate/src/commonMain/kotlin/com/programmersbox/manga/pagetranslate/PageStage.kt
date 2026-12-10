package com.programmersbox.manga.pagetranslate

import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult

sealed interface PageStage {
    data object Finding : PageStage
    /** [width] and [height] are the page image's, the space [bubbles] boxes are in. */
    data class Found(val bubbles: List<Bubble>, val width: Int, val height: Int) : PageStage
    data object Lettering : PageStage
    data class Done(val result: PageResult, val renderedPath: String, val cleanedPath: String) : PageStage
    data object NoText : PageStage
    data object SameLanguage : PageStage
    data class Failed(val message: String) : PageStage
}
