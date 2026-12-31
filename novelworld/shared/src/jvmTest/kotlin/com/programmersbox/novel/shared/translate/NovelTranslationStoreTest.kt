package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.translation.files.sha1Hex
import com.programmersbox.kmpuiviews.translation.files.touch
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelTranslationStoreTest {

    private val root = createTempDirectory("novel-translations").toFile()
    private val dir = File(root, "store").path

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun chapter(
        chapterUrl: String = "c1",
        target: String = "en",
        complete: Boolean = true,
        itemUrl: String = "item",
        text: String = "Hello",
    ) = SavedChapter(
        itemUrl = itemUrl,
        chapterUrl = chapterUrl,
        source = "ja",
        target = target,
        blocks = mapOf("a#0" to SavedBlock(text), "b#0" to SavedBlock("mine", edited = true)),
        complete = complete,
    )

    private fun file(chapterUrl: String, target: String = "en", itemUrl: String = "item") =
        File(dir, "chapters/${sha1Hex(itemUrl)}/${sha1Hex(chapterUrl)}.$target.json")

    private fun index(itemUrl: String = "item") = File(dir, "chapters/${sha1Hex(itemUrl)}/index.json")

    private suspend fun <T> ReceiveChannel<T>.next(): T = withTimeout(5_000) { receive() }

    @Test
    fun `a saved chapter loads in a new store`() = runBlocking {
        DiskNovelTranslationStore(dir).save(chapter())

        val store = DiskNovelTranslationStore(dir)

        assertEquals(chapter(), store.load("item", "c1", "en"))
        assertEquals(StoreUsage(1, file("c1").length()), store.usage.first())
        assertEquals(mapOf("c1" to setOf("en")), store.completeTargets("item").first())
        assertNull(store.load("item", "c2", "en"))
    }

    @Test
    fun `targets are saved apart`() = runBlocking {
        val store = DiskNovelTranslationStore(dir)
        store.save(chapter(target = "en", text = "Hello"))
        store.save(chapter(target = "zh-TW", text = "你好"))

        assertEquals(chapter(target = "en", text = "Hello"), store.load("item", "c1", "en"))
        assertEquals(chapter(target = "zh-TW", text = "你好"), store.load("item", "c1", "zh-TW"))
        assertEquals(mapOf("c1" to setOf("en", "zh-TW")), store.completeTargets("item").first())
        assertEquals(emptyMap(), store.completeTargets("other").first())

        store.delete("item", "c1", "en")

        assertNull(store.load("item", "c1", "en"))
        assertEquals(chapter(target = "zh-TW", text = "你好"), store.load("item", "c1", "zh-TW"))
        assertEquals(mapOf("c1" to setOf("zh-TW")), store.completeTargets("item").first())
    }

    @Test
    fun `a damaged chapter file loads as null and can be saved again`() = runBlocking {
        val store = DiskNovelTranslationStore(dir)
        store.save(chapter())
        file("c1").writeText("{\"version\":1,\"itemUr")

        assertNull(store.load("item", "c1", "en"))
        // It is not complete any more either
        assertEquals(emptyMap(), store.completeTargets("item").first())

        store.save(chapter())

        assertEquals(chapter(), store.load("item", "c1", "en"))
        assertEquals(mapOf("c1" to setOf("en")), store.completeTargets("item").first())
    }

    @Test
    fun `a damaged index is rebuilt from the chapter files`() = runBlocking {
        DiskNovelTranslationStore(dir).run {
            save(chapter("c1"))
            save(chapter("c2", target = "fr"))
            save(chapter("c3", complete = false))
        }
        val expected = mapOf("c1" to setOf("en"), "c2" to setOf("fr"))

        index().writeText("not json")
        assertEquals(expected, DiskNovelTranslationStore(dir).completeTargets("item").first())

        index().delete()
        assertEquals(expected, DiskNovelTranslationStore(dir).completeTargets("item").first())
        assertTrue(index().isFile)
    }

    @Test
    fun `only complete chapters are listed`() = runBlocking {
        val store = DiskNovelTranslationStore(dir)
        coroutineScope {
            val targets = store.completeTargets("item").produceIn(this)
            val usage = store.usage.produceIn(this)
            assertEquals(emptyMap(), targets.next())
            assertEquals(StoreUsage(0, 0), usage.next())

            // Not listed, and no equal value again: the next one is for c2
            store.save(chapter("c1", complete = false))
            assertEquals(1, usage.next().chapters)
            store.save(chapter("c2"))
            assertEquals(mapOf("c2" to setOf("en")), targets.next())
            assertEquals(2, usage.next().chapters)

            store.save(chapter("c1"))
            assertEquals(mapOf("c1" to setOf("en"), "c2" to setOf("en")), targets.next())

            // Translated again from another language, so incomplete for now
            store.save(chapter("c1", complete = false))
            assertEquals(mapOf("c2" to setOf("en")), targets.next())

            store.delete("item", "c2", "en")
            assertEquals(emptyMap(), targets.next())

            coroutineContext.cancelChildren()
        }
    }

    @Test
    fun `another source drops unedited blocks and keeps edited ones`() {
        val valid = chapter().validFor("zh")

        assertEquals(mapOf("b#0" to SavedBlock("mine", edited = true)), valid.blocks)
        assertFalse(valid.complete)
        assertEquals("zh", valid.source)
    }

    @Test
    fun `the same source changes nothing`() {
        assertEquals(chapter(), chapter().validFor("ja-JP"))
        assertEquals(chapter(), chapter().validFor("JA_jp"))
    }

    @Test
    fun `the oldest chapters go first and the saved one stays`() = runBlocking {
        DiskNovelTranslationStore(dir).run {
            save(chapter("c1"))
            save(chapter("c2"))
            save(chapter("c3"))
        }
        val size = file("c1").length()
        // c2 is the oldest on disk, then c1, then c3
        touch(file("c2").path, 1_000)
        touch(file("c1").path, 2_000)
        touch(file("c3").path, 3_000)

        val three = DiskNovelTranslationStore(dir, maxBytes = size * 3)
        three.save(chapter("c4"))
        assertFalse(file("c2").exists())
        assertTrue(file("c1").exists())

        // Loading c1 makes c3 the oldest
        three.load("item", "c1", "en")
        three.save(chapter("c5"))
        assertFalse(file("c3").exists())
        assertTrue(file("c1").exists())
        assertEquals(StoreUsage(3, size * 3), three.usage.first())
        assertEquals(setOf("c1", "c4", "c5"), three.completeTargets("item").first().keys)

        val tiny = DiskNovelTranslationStore(dir, maxBytes = 1)
        tiny.save(chapter("c6", itemUrl = "other"))
        assertEquals(listOf(file("c6", itemUrl = "other")), chapterFiles())
        assertEquals(emptyMap(), tiny.completeTargets("item").first())
        assertEquals(setOf("c6"), tiny.completeTargets("other").first().keys)
        assertEquals(1, tiny.usage.first().chapters)
    }

    private fun chapterFiles() = File(dir, "chapters").walk().filter { it.isFile && it.name != "index.json" }.toList()

    @Test
    fun `loading a complete chapter the index misses lists it again`() = runBlocking {
        DiskNovelTranslationStore(dir).run {
            save(chapter("c1"))
            save(chapter("c2"))
        }
        // As left by a process killed between c1's write and the index's
        index().writeText("""{"c2":["en"]}""")
        val store = DiskNovelTranslationStore(dir)
        coroutineScope {
            val targets = store.completeTargets("item").produceIn(this)
            assertEquals(setOf("c2"), targets.next().keys)

            store.load("item", "c1", "en")

            assertEquals(setOf("c1", "c2"), targets.next().keys)
            coroutineContext.cancelChildren()
        }
        assertEquals(setOf("c1", "c2"), DiskNovelTranslationStore(dir).completeTargets("item").first().keys)
    }

    @Test
    fun `a load is remembered by a later store`() = runBlocking {
        DiskNovelTranslationStore(dir).run {
            save(chapter("c1"))
            save(chapter("c2"))
            save(chapter("c3"))
        }
        touch(file("c1").path, 1_000)
        touch(file("c2").path, 2_000)
        touch(file("c3").path, 3_000)

        DiskNovelTranslationStore(dir).load("item", "c1", "en")
        DiskNovelTranslationStore(dir, maxBytes = file("c1").length() * 3).save(chapter("c4"))

        assertTrue(file("c1").exists())
        assertFalse(file("c2").exists())
    }

    @Test
    fun `leftover temporary files are deleted when the folders are walked`() = runBlocking {
        DiskNovelTranslationStore(dir).save(chapter())
        val leftover = File(file("c1").parentFile, "${file("c1").name}123.tmp").apply { writeText("half") }

        assertEquals(StoreUsage(1, file("c1").length()), DiskNovelTranslationStore(dir).usage.first())

        assertFalse(leftover.exists())
        assertTrue(file("c1").exists())
    }

    @Test
    fun `an index that can't be written fails a save but not the flows`() = runBlocking {
        val store = DiskNovelTranslationStore(dir)
        store.save(chapter("c1"))
        // A folder with something in it can't be replaced by a file
        index().delete()
        File(index(), "in-the-way").mkdirs()

        coroutineScope {
            val usage = store.usage.produceIn(this)
            assertEquals(1, usage.next().chapters)
            assertFailsWith<IOException> { store.save(chapter("c2")) }
            // The chapter itself was written
            assertEquals(2, usage.next().chapters)
            coroutineContext.cancelChildren()
        }

        assertEquals(setOf("c1", "c2"), DiskNovelTranslationStore(dir).completeTargets("item").first().keys)
    }

    @Test
    fun `clear removes text but not title languages`() = runBlocking {
        val store = DiskNovelTranslationStore(dir)
        val prefs = DiskNovelTitlePrefs("$dir/titles.json")
        val languages = NovelTitleLanguages(enabled = true, source = "ja", target = "en")
        prefs.set("item", languages)
        prefs.addRecentTarget("en")
        store.save(chapter())

        store.clear()

        assertNull(store.load("item", "c1", "en"))
        assertEquals(emptyMap(), store.completeTargets("item").first())
        assertEquals(StoreUsage(0, 0), store.usage.first())
        assertEquals(languages, prefs.get("item"))
        assertEquals(listOf("en"), prefs.recentTargets())
    }

    @Test
    fun `a chapter saved in two languages counts once`() = runBlocking {
        val disk = DiskNovelTranslationStore(dir)
        val memory = MemoryNovelTranslationStore()
        for (store in listOf(disk, memory)) {
            store.save(chapter("c1", "en"))
            store.save(chapter("c1", "es"))
            store.save(chapter("c2", complete = false))
            // The same chapter url under another title is another chapter
            store.save(chapter("c1", itemUrl = "other"))
        }
        val bytes = chapterFiles().sumOf { it.length() }

        assertEquals(StoreUsage(3, bytes), disk.usage.first())
        assertEquals(StoreUsage(3, bytes), DiskNovelTranslationStore(dir).usage.first())
        assertEquals(StoreUsage(3, 0), memory.usage.first())

        disk.delete("item", "c1", "en")
        assertEquals(3, disk.usage.first().chapters)
        disk.delete("item", "c1", "es")
        assertEquals(2, disk.usage.first().chapters)
    }

    @Test
    fun `memory versions write no files`() = runBlocking {
        val disk = DiskNovelTitlePrefs("$dir/titles.json")
        val store = MemoryNovelTranslationStore()
        val prefs = MemoryNovelTitlePrefs(disk)
        // Making a disk store or prefs does no file work
        DiskNovelTranslationStore(dir)
        assertFalse(File(dir).exists())

        store.save(chapter())
        store.save(chapter("c2", complete = false))
        assertEquals(chapter(), store.load("item", "c1", "en"))
        assertEquals(mapOf("c1" to setOf("en")), store.completeTargets("item").first())
        assertEquals(StoreUsage(2, 0), store.usage.first())
        store.delete("item", "c1", "en")
        assertNull(store.load("item", "c1", "en"))
        store.clear()
        assertNull(store.load("item", "c2", "en"))

        val languages = NovelTitleLanguages(enabled = true, source = null, target = "en")
        prefs.set("item", languages)
        prefs.addRecentTarget("fr")
        assertEquals(languages, prefs.get("item"))
        assertEquals(languages, prefs.observe("item").first())
        assertFalse(File(dir).exists())

        disk.addRecentTarget("de")
        assertEquals(listOf("de"), prefs.recentTargets())
        assertNull(disk.get("item"))
    }

    @Test
    fun `observing a title emits again after set`() = runBlocking {
        val disk = DiskNovelTitlePrefs("$dir/titles.json")
        listOf(disk, MemoryNovelTitlePrefs(disk)).forEach { prefs ->
            val first = NovelTitleLanguages(enabled = true, source = "ja", target = "en")
            val second = first.copy(enabled = false)
            coroutineScope {
                val values = prefs.observe("title").produceIn(this)
                assertNull(values.next())
                prefs.set("title", first)
                assertEquals(first, values.next())
                // Another title, then the same value: neither is emitted
                prefs.set("other", second)
                prefs.set("title", first)
                prefs.set("title", second)
                assertEquals(second, values.next())
                coroutineContext.cancelChildren()
            }
            prefs.set("title", first)
        }
    }
}
