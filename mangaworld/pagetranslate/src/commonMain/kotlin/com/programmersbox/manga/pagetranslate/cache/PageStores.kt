package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage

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

    fun get(pageUrl: String, target: String): PageStage.Done? =
        (storeFor(pageUrl, target)?.cache ?: cache).get(pageUrl, target)

    /** The app cache's reading (the latest lettering for another target), else the chapter store's. */
    fun reading(pageUrl: String): Pair<PageResult, PixelImage>? =
        cache.reading(pageUrl) ?: ChapterStore.forPage(pageUrl)?.cache?.reading(pageUrl)

    fun put(result: PageResult, rendered: PixelImage, cleaned: PixelImage?): PageStage.Done {
        val store = storeFor(result.pageUrl, result.targetLang) ?: return cache.put(result, rendered, cleaned)
        // [reading] prefers the app cache: an edit of a page read from there brings its cleaned image along.
        val done = store.cache.put(result, rendered, cleaned ?: cache.reading(result.pageUrl)?.second)
        cache.remove(result.pageUrl)
        return done
    }

    fun isTranslatedChapterPage(pageUrl: String): Boolean = ChapterStore.forPage(pageUrl)?.info()?.complete == true
}
