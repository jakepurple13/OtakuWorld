package com.programmersbox.manga.pagetranslate.reader

import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.readers.FromRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** What the reader UI uses. [PageTranslationController] is the real one; UI tests use fakes. */
interface ReaderTranslation {
    val available: Boolean
    val enabled: StateFlow<Boolean>
    val needsSetup: StateFlow<SetupNeed?>
    fun pageState(url: String): StateFlow<PageStage?>
    fun displayUrl(url: String): String
    fun open(itemUrl: String, sourceLang: String?)
    fun toggle()

    /** Confirms [SetupNeed.FirstRun]: remembers the title, then turns on or asks for models. */
    fun start()

    /** The setup sheet was closed without finishing. */
    fun dismissSetup()

    /**
     * The first-run sheet's From pick ([source] null = auto-detect), held by the sheet until Start.
     * Only lists [SetupNeed.FirstRun.packs] again for it.
     */
    fun pickFirstRunSource(source: String?)

    /** Runs a [PageStage.Failed] page again if it is in the visible window. */
    fun retry(url: String)
    fun onPageVisible(urls: List<String>, index: Int)
    fun downloadModels(): Flow<ModelDownload>
    fun close()

    /** The From and To in use for the open title, for the options popover; null until a title is open. */
    val languages: StateFlow<PageLanguages?>

    /** The From list's languages: each language a reader reads, with the user reader that owns it. Follows reader changes. */
    val fromRows: StateFlow<List<FromRow>>

    /**
     * The popover's pick. [source] null = auto-detect. [remember] true saves it for the title,
     * false keeps it for this reader only. Doesn't turn translation on.
     */
    fun setLanguages(source: String?, target: String, remember: Boolean)

    /** Targets picked lately, most recent first (all titles). */
    suspend fun recentTargets(): List<String>

    /** Which of [codes] need the translator's language pack downloaded first. */
    suspend fun packsNeeded(codes: List<String>): Set<String>

    /** The single-bubble change waiting or running on [url], or the last one's failure; null when there is none. */
    fun bubbleWork(url: String): StateFlow<BubbleWork?>

    /**
     * Re-letters bubble [index] of the Done page [url] with [text], kept for the chapter. Null or
     * blank restores the machine translation. Ignored unless translation is on and the page is Done.
     */
    fun editBubble(url: String, index: Int, text: String?)

    /** Translates bubble [index] of the Done page [url] again and re-letters it, dropping any edit. */
    fun retranslateBubble(url: String, index: Int)

    /** The open title's lettering style; null until a title is open. */
    val style: StateFlow<LetterStyle?>

    /** Saves [style] for the title and re-letters translated pages in it (the window now, others when visible). */
    fun setStyle(style: LetterStyle)

    /** The Remember switch: true saves the current From/To for the title, false clears the title's From/To but keeps them for this reader. */
    fun setRemember(remember: Boolean)

    /** True shows the original pages for this reader session; translation keeps running underneath. */
    val showOriginal: StateFlow<Boolean>

    /** Ignored while translation is off; turning translation off or opening another title sets it false. */
    fun setShowOriginal(show: Boolean)

    /** Reads the visible page [url] again without the cache, dropping its edits. Ignored unless it is the visible page and finished. */
    fun retranslatePage(url: String)
}

/** Bubble [index] is being edited or retranslated; with [failure] set, that last attempt failed. */
data class BubbleWork(val index: Int, val failure: String? = null)

/**
 * [source] null = auto-detect; [target] null when no target is set anywhere. [globalTarget] is
 * the app-wide target from Translation settings. [detected] is the language the visible page
 * (or its chapter) was read as, for swapping when [source] is auto-detect. [remember]: the
 * last pick was saved for the title. [titleSource] is the language the title's source states
 * (primary subtag), if any.
 */
data class PageLanguages(
    val source: String?,
    val target: String?,
    val globalTarget: String?,
    val detected: String?,
    val remember: Boolean,
    val titleSource: String? = null,
)

/**
 * Builds a controller for one reader. [scope] must run on the main thread (the reader's viewModelScope).
 * [headers] gives the reader's current request headers (the source's Referer etc.), read on every page load.
 */
fun interface PageTranslationControllerFactory {
    fun create(scope: CoroutineScope, headers: () -> Map<String, String>): PageTranslationController
}
