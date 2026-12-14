package com.programmersbox.manga.pagetranslate.readers

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class UserReaderStoreTest {
    private fun dir() = createTempDirectory("ur").toFile().also { it.deleteOnExit() }.absolutePath

    private fun reader(id: String, languages: List<String>, addedAt: Long) = UserReader(
        id = id, name = id, languages = languages, model = "readers/$id/m.onnx", dictionary = "readers/$id/d.txt",
        modelBytes = 1, dictionaryBytes = 1, modelSha256 = "abcdef0123456789", source = ReaderSource.Files,
        addedAt = addedAt, updatedAt = addedAt,
    )

    /** Saves from many threads: the file ends up holding the same list as memory, in no torn or stale order. */
    @Test
    fun concurrentSaves_fileMatchesMemory() {
        val path = dir()
        val store = UserReaderStore(path)
        val threads = 8
        val perThread = 25
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val jobs = (0 until threads).map { t ->
                pool.submit {
                    start.await()
                    repeat(perThread) { i -> store.save(reader("r$t-$i", listOf("ko"), (t * perThread + i).toLong())) }
                }
            }
            start.countDown()
            jobs.forEach { it.get() }
        } finally {
            pool.shutdown()
        }
        assertEquals(threads * perThread, store.readers.value.size)
        assertEquals(store.readers.value, UserReaderStore(path).readers.value)
    }

    @Test
    fun ownerIsNewestReaderListingTheLanguage() {
        val store = UserReaderStore(dir())
        val a = reader("a", listOf("ko"), 1)
        val b = reader("b", listOf("ko"), 2)
        store.save(b)
        store.save(a)
        assertEquals(b, store.owner("ko"))
    }

    @Test
    fun deleteNewestFallsBackToOlder() {
        val store = UserReaderStore(dir())
        val a = reader("a", listOf("ko"), 1)
        val b = reader("b", listOf("ko"), 2)
        store.save(a)
        store.save(b)
        File(store.readerDir("b")).mkdirs()
        File(store.readerDir("b"), "m.onnx").writeText("x")
        store.delete("b")
        assertEquals(a, store.owner("ko"))
        assertFalse(File(store.readerDir("b")).exists())
    }

    @Test
    fun ownedLanguagesExcludesLanguagesTakenByNewer() {
        val store = UserReaderStore(dir())
        val a = reader("a", listOf("ko", "ru"), 1)
        store.save(a)
        store.save(reader("b", listOf("ko"), 2))
        assertEquals(listOf("ru"), store.ownedLanguages(a))
    }

    @Test
    fun jaNeverOwnedByUserReader() {
        val store = UserReaderStore(dir())
        store.save(reader("a", listOf("ja"), 1))
        assertNull(store.owner("ja"))
    }

    @Test
    fun survivesReload() {
        val d = dir()
        val store = UserReaderStore(d)
        val link = reader("a", listOf("ko"), 1).copy(source = ReaderSource.Link("m", "d", etag = "e"))
        store.save(link)
        store.save(reader("b", listOf("ru"), 2))
        assertEquals(store.readers.value, UserReaderStore(d).readers.value)
        assertEquals(link, UserReaderStore(d).readers.value.first { it.id == "a" })
    }

    @Test
    fun corruptMetadataReadsAsEmpty() {
        val d = dir()
        File(d, "readers.json").writeText("{")
        assertEquals(emptyList(), UserReaderStore(d).readers.value)
    }

    @Test
    fun renameAndSetLanguagesStampUpdatedAt() {
        val store = UserReaderStore(dir(), clock = { 99 })
        store.save(reader("a", listOf("ko"), 1))
        store.rename("a", "Mine")
        store.setLanguages("a", listOf("ru"))
        val a = store.readers.value.single()
        assertEquals("Mine", a.name)
        assertEquals(listOf("ru"), a.languages)
        assertEquals(99, a.updatedAt)
        assertEquals("a@abcdef012345", a.revision)
    }
}
