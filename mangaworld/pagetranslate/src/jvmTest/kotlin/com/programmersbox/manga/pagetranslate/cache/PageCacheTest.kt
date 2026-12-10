package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageCacheTest {
    private fun tmp() = createTempDirectory("pc").toFile().also { it.deleteOnExit() }
    private val img = PixelImage(2, 2, IntArray(4) { 0xFF112233.toInt() })
    private val result = PageResult(
        "https://x/p1.jpg", 2, 2, "ja", "en",
        listOf(Bubble(0, Box(0f, 0f, 1f, 1f), null, false, true, "こんにちは", "Hello")),
    )

    @Test
    fun put_thenGet_sameTarget() {
        val cache = PageCache(tmp().absolutePath)
        val done = cache.put(result, img, img)
        assertTrue(File(done.renderedPath).isFile)
        assertTrue(File(done.cleanedPath).isFile)
        val got = assertNotNull(cache.get(result.pageUrl, "en"))
        assertEquals(result, got.result)
        assertEquals(done.renderedPath, got.renderedPath)
        assertEquals(done.cleanedPath, got.cleanedPath)
    }

    @Test
    fun writeFileAtomically_usesUniqueTempFile_andLeavesNoneBehind() {
        val dir = tmp()
        val path = File(dir, "a.json").absolutePath
        // A leftover "<path>.tmp" from another writer must not block or be clobbered.
        File("$path.tmp").mkdirs()
        writeFileAtomically(path, "one".encodeToByteArray())
        writeFileAtomically(path, "two".encodeToByteArray())
        assertEquals("two", File(path).readText())
        assertEquals(setOf("a.json", "a.json.tmp"), dir.list()!!.toSet())
    }

    @Test
    fun put_newRevision_newFile_previousKeptUntilTheNextPut_editKept() {
        val cache = PageCache(tmp().absolutePath)
        val first = cache.put(result, img, img)
        val edited = result.copy(bubbles = result.bubbles.map { it.copy(edit = "Hi") }, revision = 1)
        val second = cache.put(edited, img, cleaned = null)
        assertTrue(second.renderedPath.endsWith("en.1.png"), second.renderedPath)
        // The previous lettering may still be on screen while the new one wipes in.
        assertTrue(File(first.renderedPath).isFile)
        assertTrue(File(second.cleanedPath).isFile)
        val got = assertNotNull(cache.get(result.pageUrl, "en"))
        assertEquals(edited, got.result)
        assertEquals(second.renderedPath, got.renderedPath)

        val third = cache.put(edited.copy(targetLang = "es", revision = 0), img, img)
        assertTrue(!File(first.renderedPath).exists())
        assertTrue(File(second.renderedPath).isFile)
        assertTrue(File(third.renderedPath).isFile)
        val dir = File(third.renderedPath).parentFile
        assertEquals(setOf("page.json", "clean.png", "en.1.png", "es.2.png"), dir.list()!!.toSet())
    }

    @Test
    fun put_everyPut_newFileName_evenForTheSameTarget() {
        val cache = PageCache(tmp().absolutePath)
        // A, B, back to A, then A again (a page read again after a From change): never a name seen before.
        val names = listOf("en", "es", "en", "en").map { target ->
            cache.put(result.copy(targetLang = target), img, img).renderedPath.substringAfterLast('/')
        }
        assertEquals(listOf("en.png", "es.1.png", "en.2.png", "en.3.png"), names)
        assertEquals(3, assertNotNull(cache.get(result.pageUrl, "en")).result.revision)
    }

    @Test
    fun get_otherTarget_isNull() {
        val cache = PageCache(tmp().absolutePath)
        cache.put(result, img, img)
        assertNull(cache.get(result.pageUrl, "fr"))
    }

    @Test
    fun get_corruptOrMissing_isNull() {
        val cache = PageCache(tmp().absolutePath)
        assertNull(cache.get(result.pageUrl, "en"))
        val done = cache.put(result, img, img)
        File(done.cleanedPath).parentFile.resolve("page.json").writeText("{nope")
        assertNull(cache.get(result.pageUrl, "en"))
    }

    @Test
    fun clearAll_removesEntries() {
        val cache = PageCache(tmp().absolutePath)
        cache.put(result, img, img)
        cache.clearAll()
        assertNull(cache.get(result.pageUrl, "en"))
    }
}
