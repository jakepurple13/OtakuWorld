package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.kmpuiviews.translation.files.writeFileAtomically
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

    @Test
    fun keyOf_namesTheDirectory() {
        val dir = tmp()
        PageCache(dir.absolutePath, keyOf = { "000" }).put(result, img, img)
        assertTrue(File(dir, "000/page.json").isFile)
    }

    @Test
    fun get_touchesPageJson() {
        var clock = 1_000_000L
        val dir = tmp()
        val cache = PageCache(dir.absolutePath, keyOf = { "k" }, now = { clock })
        cache.put(result, img, img)
        val pageJson = File(dir, "k/page.json")
        assertEquals(1_000_000L, pageJson.lastModified())
        clock = 5_000_000L
        assertNotNull(cache.get(result.pageUrl, "en"))
        assertEquals(5_000_000L, pageJson.lastModified())
        // A miss leaves it alone.
        clock = 9_000_000L
        assertNull(cache.get(result.pageUrl, "fr"))
        assertEquals(5_000_000L, pageJson.lastModified())
    }

    /** Pages a, b, c put at 1000, 2000, 3000 s; then a is read at 4000 s. */
    private fun threePages(dir: File): PageCache {
        var clock = 0L
        val cache = PageCache(dir.absolutePath, keyOf = { it }, now = { clock })
        for ((i, url) in listOf("a", "b", "c").withIndex()) {
            clock = (i + 1) * 1_000_000L
            cache.put(result.copy(pageUrl = url), img, img)
        }
        clock = 4_000_000L
        assertNotNull(cache.get("a", "en"))
        return cache
    }

    @Test
    fun trim_dropsLeastRecentlyUsedFirst_untilUnderTarget() {
        val dir = tmp()
        val cache = threePages(dir)
        val one = cache.sizeBytes() / 3
        cache.trim(targetBytes = one * 2, protectAfter = Long.MAX_VALUE)
        // b is the least recently used (a was read after c was put).
        assertEquals(setOf("a", "c"), dir.list()!!.toSet())
        assertTrue(cache.sizeBytes() <= one * 2)
        cache.trim(targetBytes = one, protectAfter = Long.MAX_VALUE)
        assertEquals(setOf("a"), dir.list()!!.toSet())
        assertNotNull(cache.get("a", "en"))
    }

    @Test
    fun trim_keepsDirsUsedAfterProtectAfter() {
        val dir = tmp()
        val cache = threePages(dir)
        cache.trim(targetBytes = 0, protectAfter = 2_500_000L)
        // c (3000 s) and a (4000 s) were used after 2500 s; b goes even though the total stays over.
        assertEquals(setOf("a", "c"), dir.list()!!.toSet())
    }

    @Test
    fun trim_keepsAPutInFlight_datedByItsDir() {
        val dir = tmp()
        val cache = threePages(dir)
        // A put still writing: its images are there, page.json not yet.
        val inFlight = File(dir, "d").apply { mkdirs(); resolve("en.png").writeText("png") }
        inFlight.setLastModified(3_000_000L)
        cache.trim(targetBytes = 0, protectAfter = 2_500_000L)
        assertEquals(setOf("a", "c", "d"), dir.list()!!.toSet())
        // Older than protectAfter, it goes like any other unused page.
        inFlight.setLastModified(500_000L)
        cache.trim(targetBytes = 0, protectAfter = 2_500_000L)
        assertEquals(setOf("a", "c"), dir.list()!!.toSet())
    }

    @Test
    fun sizeBytes_sumsEveryFile() {
        val dir = tmp()
        val cache = threePages(dir)
        val expected = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        assertTrue(expected > 0)
        assertEquals(expected, cache.sizeBytes())
        assertEquals(0L, PageCache(File(dir, "missing").absolutePath).sizeBytes())
    }

    @Test
    fun remove_dropsThatPageOnly() {
        val dir = tmp()
        val cache = threePages(dir)
        cache.remove("b")
        assertNull(cache.get("b", "en"))
        assertEquals(setOf("a", "c"), dir.list()!!.toSet())
    }

    private val plenty = { Long.MAX_VALUE }

    @Test
    fun trimIfNeeded_underCap_noop() {
        val dir = tmp()
        val cache = threePages(dir)
        cache.trimIfNeeded(capBytes = cache.sizeBytes(), freeSpace = plenty)
        assertEquals(setOf("a", "b", "c"), dir.list()!!.toSet())
    }

    @Test
    fun trimIfNeeded_overCap_to80Percent() {
        val dir = tmp()
        val cache = threePages(dir)
        val one = cache.sizeBytes() / 3
        val cap = one * 5 / 2 // three pages are over it; 80 % of it holds two
        cache.trimIfNeeded(capBytes = cap, freeSpace = plenty)
        assertTrue(cache.sizeBytes() <= cap * 8 / 10)
        assertEquals(setOf("a", "c"), dir.list()!!.toSet())
    }

    @Test
    fun trimIfNeeded_lowSpace_toHalfCap() {
        val dir = tmp()
        val cache = threePages(dir)
        val one = cache.sizeBytes() / 3
        val cap = one * 5 // under it, but half of it holds two
        cache.trimIfNeeded(capBytes = cap, freeSpace = { PageCache.LOW_SPACE - 1 })
        assertEquals(setOf("a", "c"), dir.list()!!.toSet())
        cache.trimIfNeeded(capBytes = cap, freeSpace = { PageCache.LOW_SPACE })
        assertEquals(setOf("a", "c"), dir.list()!!.toSet()) // enough free space and under the cap: nothing more
    }

    @Test
    fun trimIfNeeded_keepsPagesUsedInTheLast5Minutes() {
        val dir = tmp()
        val cache = threePages(dir) // now = 4000 s; a was used then, c at 3000 s (> 5 minutes ago)
        cache.trimIfNeeded(capBytes = 1, freeSpace = plenty)
        assertEquals(setOf("a"), dir.list()!!.toSet())
    }
}
