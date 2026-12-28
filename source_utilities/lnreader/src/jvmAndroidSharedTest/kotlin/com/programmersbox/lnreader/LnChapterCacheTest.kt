package com.programmersbox.lnreader

import com.programmersbox.lnreader.runtime.LnChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LnChapterCacheTest {
    private val root = Files.createTempDirectory("lnchapters").toFile()
    private val dir = File(root, "pages")
    private val cache = LnChapterCache(dir)

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun chapters(name: String) = listOf(LnChapter(name, "$name/path", "2024-01-02", 1.5, "1", "https://site.com/$name"))

    @Test
    fun `pages survive a restart`() = runBlocking {
        cache.save("novel/a", "1", chapters("one"))
        cache.save("novel/a", "2", chapters("two"))
        cache.save("novel/a", "2", chapters("new two"))
        cache.save("novel/b", "1", chapters("other"))

        val restarted = LnChapterCache(dir)
        assertEquals(mapOf("1" to chapters("one"), "2" to chapters("new two")), restarted.load("novel/a"))
        assertEquals(mapOf("1" to chapters("other")), restarted.load("novel/b"))
    }

    @Test
    fun `clear forgets one novel`() = runBlocking {
        cache.clear("novel/a")
        cache.save("novel/a", "1", chapters("one"))
        cache.save("novel/b", "1", chapters("other"))
        cache.clear("novel/a")

        assertEquals(emptyMap(), cache.load("novel/a"))
        assertEquals(setOf("1"), cache.load("novel/b").keys)
    }

    @Test
    fun `a deleted cache stays deleted`() = runBlocking {
        cache.save("novel/a", "1", chapters("one"))
        cache.deleteAll()
        cache.save("novel/a", "2", chapters("two"))

        assertEquals(emptyMap(), cache.load("novel/a"))
        assertTrue(!dir.exists())
    }

    @Test
    fun `any path is a safe file name`() = runBlocking {
        cache.save("../../a/b?c", "1", chapters("one"))

        assertEquals(listOf("pages"), root.list()!!.toList())
        assertTrue(Regex("[0-9a-f]{64}").matches(dir.list()!!.single()))
    }

    @Test
    fun `an unreadable page counts as missing`() = runBlocking {
        cache.save("novel/a", "1", chapters("one"))
        cache.save("novel/a", "2", chapters("two"))
        File(dir.listFiles()!!.single(), "1.json").writeText("""[{"na""")

        assertEquals(mapOf("2" to chapters("two")), cache.load("novel/a"))
        cache.save("novel/a", "1", chapters("new one"))
        assertEquals(mapOf("1" to chapters("new one"), "2" to chapters("two")), cache.load("novel/a"))
    }

    @Test
    fun `saving a page leaves the files of the others alone`() = runBlocking {
        cache.save("novel/a", "1", chapters("one"))
        val first = File(dir.listFiles()!!.single(), "1.json").also { it.setLastModified(1000) }

        cache.save("novel/a", "2", chapters("two"))

        assertEquals(1000, first.lastModified())
        assertEquals(setOf("1.json", "2.json"), first.parentFile!!.list()!!.toSet())
    }

    @Test
    fun `a page that cannot be replaced is not used`() = runBlocking {
        cache.save("novel/a", "1", chapters("one"))
        // A folder that is not empty can neither be replaced nor deleted like a file.
        File(dir.listFiles()!!.single(), "2.json/x").mkdirs()

        cache.save("novel/a", "2", chapters("two"))

        assertEquals(emptyMap(), cache.load("novel/a"))
        cache.save("novel/a", "2", chapters("two"))
        assertEquals(mapOf("2" to chapters("two")), cache.load("novel/a"))
    }

    @Test
    fun `pages saved at once are all kept`() = runBlocking {
        (1..40).map { async(Dispatchers.IO) { cache.save("novel/a", "$it", chapters("$it")) } }.awaitAll()

        assertEquals((1..40).associate { "$it" to chapters("$it") }, cache.load("novel/a"))
    }

    @Test
    fun `the oldest novels go when the folder is too large`() = runBlocking {
        cache.save("novel/a", "1", chapters("a"))
        cache.save("novel/a", "2", chapters("a"))
        val oldest = dir.listFiles()!!.single()
        val size = File(oldest, "1.json").length()
        oldest.setLastModified(1000)
        // Counts what an earlier run left.
        val small = LnChapterCache(dir, maxBytes = size * 3)
        small.save("novel/b", "1", chapters("b"))
        assertEquals(setOf("1", "2"), small.load("novel/a").keys)

        small.save("novel/c", "1", chapters("c"))

        assertEquals(emptyMap(), small.load("novel/a"))
        assertEquals(setOf("1"), small.load("novel/b").keys)
        assertEquals(setOf("1"), small.load("novel/c").keys)
    }

    @Test
    fun `a novel that is too large keeps the pages that fit`() = runBlocking {
        cache.save("novel/a", "1", chapters("a"))
        val size = File(dir.listFiles()!!.single(), "1.json").length()
        val small = LnChapterCache(dir, maxBytes = size * 2)

        listOf("1", "2", "3", "3").forEach { small.save("novel/b", it, chapters("b")) }

        assertEquals(emptyMap(), small.load("novel/a"))
        assertEquals(setOf("1", "2"), small.load("novel/b").keys)
        assertEquals(size * 2, dir.walk().filter { it.isFile }.sumOf { it.length() })
    }
}
