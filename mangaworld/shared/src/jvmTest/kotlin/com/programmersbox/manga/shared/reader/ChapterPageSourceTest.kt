package com.programmersbox.manga.shared.reader

import com.programmersbox.manga.shared.translate.chapterPageUrls
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChapterPageSourceTest {

    private val root = createTempDirectory("chapter-pages").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun chapterFolder(vararg pages: String): File =
        File(root, "My Manga/Ch 1").apply {
            mkdirs()
            pages.forEach { File(this, it).writeBytes(byteArrayOf(1)) }
        }

    private fun urlOf(file: File) = "file://" + file.absolutePath.replace(" ", "%20")

    @Test
    fun chapterPageUrls_matchesReaderOrderAndEncoding() {
        val folder = chapterFolder("10.png", "9.png", "1.png")

        assertEquals(
            listOf("1.png", "9.png", "10.png").map { urlOf(File(folder, it)) },
            chapterPageUrls(folder.absolutePath),
        )
    }

    @Test
    fun chapterPageUrls_skipsDotEntriesAndTranslatedStore() {
        val folder = chapterFolder("1.png", "2.png", ".downloading", ".otaku.json")
        File(folder, ".translated/000").mkdirs()
        File(folder, ".translated/chapter.json").writeText("{}")

        assertEquals(
            listOf("1.png", "2.png").map { urlOf(File(folder, it)) },
            chapterPageUrls(folder.absolutePath),
        )
    }

    @Test
    fun chapterPages_downloadFolder_readsDisk_neverNetwork() = runTest {
        val folder = chapterFolder("1.png", "2.png")
        var networkAsked = false
        var downloaded = false

        val pages = chapterPagesFlow(
            findFolder = { folder.absolutePath },
            network = { flow { networkAsked = true; emit(listOf("https://example.com/1.png")) } },
            onDownloaded = { downloaded = true },
            io = StandardTestDispatcher(testScheduler),
        ).toList()

        assertEquals(listOf(listOf("1.png", "2.png").map { urlOf(File(folder, it)) }), pages)
        assertTrue(downloaded)
        assertFalse(networkAsked)
    }

    @Test
    fun chapterPages_noDownloadFolder_usesNetwork() = runTest {
        var downloaded = false

        val pages = chapterPagesFlow(
            findFolder = { null },
            network = { flow { emit(listOf("https://example.com/1.png")) } },
            onDownloaded = { downloaded = true },
            io = StandardTestDispatcher(testScheduler),
        ).toList()

        assertEquals(listOf(listOf("https://example.com/1.png")), pages)
        assertFalse(downloaded)
    }

    @Test
    fun chapterPages_unreadableFolder_emitsNoPages() = runTest {
        val pages = chapterPagesFlow(
            findFolder = { File(root, "gone").absolutePath },
            network = { flow { emit(listOf("https://example.com/1.png")) } },
            onDownloaded = {},
            io = StandardTestDispatcher(testScheduler),
        ).toList()

        assertEquals(listOf(emptyList()), pages)
    }
}
