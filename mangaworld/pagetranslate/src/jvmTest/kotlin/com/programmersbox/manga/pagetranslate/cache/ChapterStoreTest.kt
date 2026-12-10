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

class ChapterStoreTest {
    private fun tmp() = createTempDirectory("cs").toFile().also { it.deleteOnExit() }
    private fun info(target: String = "en") =
        ChapterTranslationInfo(chapterUrl = "https://x/ch1", itemUrl = "https://x/item", source = "ja", target = target, pages = 3)

    /** A downloaded chapter folder `My Manga/Ch 1` with one page. */
    private fun chapter(): File = File(tmp(), "My Manga/Ch 1").apply { mkdirs(); resolve("000.png").writeText("page") }

    private fun File.pageUrl(name: String = "000.png") = "file://" + resolve(name).absolutePath.replace(" ", "%20")

    @Test
    fun forPage_findsStoreForDownloadedPage_spacesEncoded() {
        val folder = chapter()
        ChapterStore(folder.absolutePath).begin(info())
        val url = folder.pageUrl()
        assertTrue(url.startsWith("file:///") && url.endsWith("My%20Manga/Ch%201/000.png"), url)

        val store = assertNotNull(ChapterStore.forPage(url))
        assertEquals(folder.absolutePath, store.folder)
        assertEquals(info(), store.info())
    }

    @Test
    fun forPage_nullForHttp_andForFolderWithoutChapterJson() {
        val folder = chapter()
        assertNull(ChapterStore.forPage(folder.pageUrl()))
        ChapterStore(folder.absolutePath).begin(info())
        assertNull(ChapterStore.forPage("https://x/My%20Manga/Ch%201/000.png"))
    }

    @Test
    fun begin_writesNomedia_andIncompleteInfo() {
        val folder = chapter()
        val store = ChapterStore(folder.absolutePath)
        assertNull(store.info())
        store.begin(info().copy(complete = true, skipped = listOf(2)))
        val dir = File(folder, ChapterStore.DIR)
        assertTrue(File(dir, ".nomedia").isFile)
        assertTrue(File(dir, "chapter.json").isFile)
        assertEquals(info().copy(skipped = listOf(2)), store.info())
        assertFalse(store.info()!!.complete)
    }

    @Test
    fun finish_marksComplete() {
        val store = ChapterStore(chapter().absolutePath)
        store.begin(info())
        store.finish(skipped = listOf(1))
        assertEquals(info().copy(complete = true, skipped = listOf(1)), store.info())
    }

    @Test
    fun oldInfoWithoutSkipped_readsEmpty() {
        val folder = chapter()
        File(folder, ChapterStore.DIR).apply { mkdirs() }.resolve("chapter.json").writeText(
            """{"chapterUrl":"https://x/ch1","itemUrl":"https://x/item","source":"ja","target":"en","pages":3,"complete":true,"extra":1}""",
        )
        val read = assertNotNull(ChapterStore(folder.absolutePath).info())
        assertEquals(emptyList(), read.skipped)
        assertEquals(1, read.version)
        assertTrue(read.complete)
    }

    @Test
    fun cache_keysPagesByFileName() {
        val folder = chapter()
        val img = PixelImage(1, 1, IntArray(1))
        ChapterStore(folder.absolutePath).cache.put(PageResult(folder.pageUrl(), 1, 1, "ja", "en", emptyList()), img, img)
        assertTrue(File(folder, "${ChapterStore.DIR}/000/page.json").isFile)
    }
}
