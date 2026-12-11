package com.programmersbox.manga.pagetranslate.readers

import java.io.File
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
