package com.programmersbox.manga.pagetranslate.reader

import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.models.ModelDownload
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

    /** Runs a [PageStage.Failed] page again if it is in the visible window. */
    fun retry(url: String)
    fun onPageVisible(urls: List<String>, index: Int)
    fun downloadModels(): Flow<ModelDownload>
    fun close()
}

/**
 * Builds a controller for one reader. [scope] must run on the main thread (the reader's viewModelScope).
 * [headers] gives the reader's current request headers (the source's Referer etc.), read on every page load.
 */
fun interface PageTranslationControllerFactory {
    fun create(scope: CoroutineScope, headers: () -> Map<String, String>): PageTranslationController
}
