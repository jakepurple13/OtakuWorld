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
    fun `any path is a safe file name`() = runBlocking {
        cache.save("../../a/b?c", "1", chapters("one"))

        assertEquals(listOf("pages"), root.list()!!.toList())
        assertTrue(Regex("[0-9a-f]{64}\\.json").matches(dir.list()!!.single()))
    }

    @Test
    fun `an unreadable file counts as empty`() = runBlocking {
        cache.save("novel/a", "1", chapters("one"))
        dir.listFiles()!!.single().writeText("""{"1":[{"na""")

        assertEquals(emptyMap(), cache.load("novel/a"))
        cache.save("novel/a", "2", chapters("two"))
        assertEquals(mapOf("2" to chapters("two")), cache.load("novel/a"))
    }

    @Test
    fun `pages saved at once are all kept`() = runBlocking {
        (1..40).map { async(Dispatchers.IO) { cache.save("novel/a", "$it", chapters("$it")) } }.awaitAll()

        assertEquals((1..40).associate { "$it" to chapters("$it") }, cache.load("novel/a"))
        assertEquals(1, dir.list()!!.size)
    }

    @Test
    fun `the oldest novels go when the folder is too large`() = runBlocking {
        cache.save("novel/a", "1", chapters("a"))
        val size = dir.listFiles()!!.single().also { it.setLastModified(1000) }.length()
        val small = LnChapterCache(dir, maxBytes = size * 2)
        small.save("novel/b", "1", chapters("b"))
        assertEquals(setOf("1"), small.load("novel/a").keys)

        small.save("novel/c", "1", chapters("c"))

        assertEquals(emptyMap(), small.load("novel/a"))
        assertEquals(setOf("1"), small.load("novel/b").keys)
        assertEquals(setOf("1"), small.load("novel/c").keys)
    }
}
