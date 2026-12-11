package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageStoresTest {
    private fun tmp() = createTempDirectory("ps").toFile().also { it.deleteOnExit() }
    private val img = PixelImage(1, 1, IntArray(1) { 0xFF000000.toInt() })
    private val other = PixelImage(1, 1, IntArray(1) { 0xFF112233.toInt() })

    private val folder = File(tmp(), "Manga/Ch 1").apply { mkdirs() }
    private val pageUrl = "file://" + File(folder, "000.png").absolutePath.replace(" ", "%20")
    private val store = ChapterStore(folder.absolutePath).apply {
        begin(ChapterTranslationInfo(chapterUrl = "c", itemUrl = "i", source = "ja", target = "en", pages = 1))
    }
    private val cacheDir = tmp()
    private val stores = PageStores(PageCache(cacheDir.absolutePath))

    private fun result(target: String, url: String = pageUrl) = PageResult(url, 1, 1, "ja", target, emptyList())

    private fun File.isUnder(dir: File) = absolutePath.startsWith(dir.absolutePath + File.separator)

    @Test
    fun put_storeTarget_goesToStore_andDropsCacheEntry() {
        stores.cache.put(result("en"), img, img) // left from before the chapter was translated
        val done = stores.put(result("en"), img, img)
        assertTrue(File(done.renderedPath).isUnder(File(folder, ChapterStore.DIR)), done.renderedPath)
        assertNull(stores.cache.get(pageUrl, "en"))
        assertNull(stores.cache.reading(pageUrl))
        assertEquals(done.renderedPath, store.cache.get(pageUrl, "en")?.renderedPath)
    }

    @Test
    fun put_storeTarget_noCleanedImage_bringsTheCachedOne() {
        // An edit on a page cached before its chapter's store began: the reading came from the cache.
        stores.cache.put(result("en"), img, other)
        val done = stores.put(result("en"), img, cleaned = null)
        assertEquals(done, store.cache.get(pageUrl, "en"))
        assertEquals(0xFF112233.toInt(), store.cache.reading(pageUrl)?.second?.argb?.single())
        assertNull(stores.cache.reading(pageUrl))
    }

    @Test
    fun put_otherTarget_goesToCache_storeUntouched() {
        val inStore = store.cache.put(result("en"), img, img)
        val done = stores.put(result("es"), other, other)
        assertTrue(File(done.renderedPath).isUnder(cacheDir), done.renderedPath)
        assertEquals(inStore, store.cache.get(pageUrl, "en"))
        assertEquals("en", store.info()?.target)
    }

    @Test
    fun get_prefersStoreForItsTarget() {
        val inStore = store.cache.put(result("en"), img, img)
        stores.cache.put(result("es"), other, other)
        assertEquals(inStore, stores.get(pageUrl, "en"))
        assertEquals("es", stores.get(pageUrl, "es")?.result?.targetLang)
        assertTrue(File(stores.get(pageUrl, "es")!!.renderedPath).isUnder(cacheDir))
    }

    @Test
    fun put_storeTarget_keepsTheCachedOtherTarget() {
        store.cache.put(result("en"), img, img)
        stores.cache.put(result("es"), other, other)
        stores.put(result("en"), img, cleaned = null) // an edit on the store's page
        assertEquals("es", stores.cache.get(pageUrl, "es")?.result?.targetLang)
        assertEquals(0xFF000000.toInt(), store.cache.reading(pageUrl)?.second?.argb?.single())
    }

    @Test
    fun reading_prefersTheTarget_thenTheMostRecentlyUsed() {
        store.cache.put(result("en"), img, img)
        assertEquals("en", stores.reading(pageUrl, "fr")?.first?.targetLang)
        stores.cache.put(result("es"), other, other)
        val storeJson = File(folder, "${ChapterStore.DIR}/000/page.json")
        val cacheJson = cacheDir.walk().single { it.name == "page.json" }
        storeJson.setLastModified(1_000_000L)
        cacheJson.setLastModified(2_000_000L)
        // The target on screen wins over recency, either way round.
        assertEquals("en", stores.reading(pageUrl, "en")?.first?.targetLang)
        assertEquals("es", stores.reading(pageUrl, "es")?.first?.targetLang)
        assertEquals("es", stores.reading(pageUrl, "fr")?.first?.targetLang)
        assertEquals("es", stores.reading(pageUrl, null)?.first?.targetLang)
        storeJson.setLastModified(3_000_000L)
        assertEquals("en", stores.reading(pageUrl, "fr")?.first?.targetLang)
        assertEquals("es", stores.reading(pageUrl, "es")?.first?.targetLang)
        assertNull(stores.reading("file:///nowhere/000.png", "en"))
    }

    @Test
    fun nonFilePage_alwaysCache() {
        val url = "https://x/000.png"
        val done = stores.put(result("en", url), img, img)
        assertTrue(File(done.renderedPath).isUnder(cacheDir), done.renderedPath)
        assertEquals(done, stores.get(url, "en"))
        assertNotNull(stores.reading(url, "en"))
        assertFalse(stores.isTranslatedChapterPage(url))
    }

    @Test
    fun isTranslatedChapterPage_onlyWhenComplete() {
        assertFalse(stores.isTranslatedChapterPage(pageUrl))
        store.finish(emptyList())
        assertTrue(stores.isTranslatedChapterPage(pageUrl))
        val plain = File(tmp(), "Ch 2").apply { mkdirs() }
        assertFalse(stores.isTranslatedChapterPage("file://" + File(plain, "000.png").absolutePath.replace(" ", "%20")))
    }
}
