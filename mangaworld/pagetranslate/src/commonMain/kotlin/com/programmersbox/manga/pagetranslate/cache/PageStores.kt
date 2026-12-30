package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.decodePng

/**
 * Routes each page between its chapter's [ChapterStore] and the app [cache]. A downloaded page
 * whose chapter store holds a target is read from and written to the store for that target;
 * every other page and target uses the app cache, so the cache never holds a page for the
 * target its chapter store holds. Blocking file IO; call from Dispatchers.IO.
 */
class PageStores(val cache: PageCache) {
    /** The page's chapter store, when it holds [target]. */
    private fun storeFor(pageUrl: String, target: String): ChapterStore? =
        ChapterStore.forPage(pageUrl)?.takeIf { it.info()?.target == target }

    /**
     * [current]: whether an app-cache page still counts (read by the reader its language uses now);
     * a chapter store's pages are kept whatever read them.
     */
    fun get(pageUrl: String, target: String, current: (PageResult) -> Boolean = { true }): PageStage.Done? {
        storeFor(pageUrl, target)?.let { return it.cache.get(pageUrl, target) }
        return cache.get(pageUrl, target)?.takeIf { current(it.result) }
    }

    /**
     * The page's reading from the app cache or its chapter store: the one holding [target] (the
     * target on screen, null = any), else the most recently used. [current] as in [get].
     */
    fun reading(pageUrl: String, target: String?, current: (PageResult) -> Boolean = { true }): Pair<PageResult, PixelImage>? {
        val held = listOfNotNull(cache, ChapterStore.forPage(pageUrl)?.cache)
            .mapNotNull { c -> c.storedResult(pageUrl)?.takeIf { c !== cache || current(it) }?.let { c to it.targetLang } }
        return held.filter { it.second == target }.ifEmpty { held }
            .sortedByDescending { it.first.lastUsed(pageUrl) }
            .firstNotNullOfOrNull { it.first.reading(pageUrl) }
    }

    fun put(result: PageResult, rendered: PixelImage, cleaned: PixelImage?): PageStage.Done {
        val store = storeFor(result.pageUrl, result.targetLang) ?: return cache.put(result, rendered, cleaned)
        // The app cache held this target from before the store began: the page moves to the store,
        // and an edit read from the cache brings its cleaned image along. Another target stays cached.
        val moving = cache.storedResult(result.pageUrl)?.targetLang == result.targetLang
        val done = store.cache.put(result, rendered, cleaned ?: if (moving) cache.reading(result.pageUrl)?.second else null)
        if (moving) cache.remove(result.pageUrl)
        return done
    }

    /**
     * Moves the page's app-cache entry for [target] (a reader edit, say) into its chapter store
     * when the store holds [target] but not this page for it yet; then drops the cache entry, so
     * it never shadows the store's page. No-op when the page's store doesn't hold [target].
     */
    fun adoptCached(pageUrl: String, target: String) {
        val cached = cache.storedResult(pageUrl)?.takeIf { it.targetLang == target } ?: return
        val store = storeFor(pageUrl, target) ?: return
        if (store.cache.storedResult(pageUrl)?.targetLang != target) {
            val rendered = cache.get(pageUrl, target)?.let { readFileBytes(it.renderedPath) }?.let(::decodePng)
            val cleaned = cache.reading(pageUrl)?.second
            if (rendered != null && cleaned != null) store.cache.put(cached, rendered, cleaned)
        }
        cache.remove(pageUrl)
    }

    fun isTranslatedChapterPage(pageUrl: String): Boolean = ChapterStore.forPage(pageUrl)?.info()?.complete == true
}
