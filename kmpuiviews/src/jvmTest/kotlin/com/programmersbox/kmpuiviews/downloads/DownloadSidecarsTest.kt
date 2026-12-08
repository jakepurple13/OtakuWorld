package com.programmersbox.kmpuiviews.downloads

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadSidecarsTest {

    private val sidecar = DownloadSidecar(
        chapterUrl = "https://x/c1",
        chapterName = "Chapter 1",
        itemUrl = "https://x/item",
        source = "src"
    )

    private fun tmp(): File = createTempDirectory().toFile()

    @Test
    fun `write then read round trips`() {
        val dir = tmp()
        val target = DownloadSidecars.chapterFile(dir)
        DownloadSidecars.write(target, sidecar)
        assertEquals(sidecar, DownloadSidecars.read(target))
        assertFalse(File(dir, target.name + ".tmp").exists())
    }

    @Test
    fun `write includes default version field`() {
        val target = DownloadSidecars.chapterFile(tmp())
        DownloadSidecars.write(target, sidecar)
        assertTrue(target.readText().replace(" ", "").contains("\"version\":1"))
    }

    @Test
    fun `read returns null for corrupt json`() {
        val f = File(tmp(), ".otaku.json").apply { writeText("{nope") }
        assertNull(DownloadSidecars.read(f))
    }

    @Test
    fun `read returns null for missing file`() {
        assertNull(DownloadSidecars.read(File(tmp(), ".otaku.json")))
    }

    @Test
    fun `read ignores unknown keys`() {
        val f = File(tmp(), ".otaku.json").apply {
            writeText("""{"chapterUrl":"a","chapterName":"b","itemUrl":"c","source":"d","foo":1}""")
        }
        assertEquals(
            DownloadSidecar(chapterUrl = "a", chapterName = "b", itemUrl = "c", source = "d"),
            DownloadSidecars.read(f)
        )
    }

    @Test
    fun `sweep deletes chapter sidecar with no pages`() {
        val root = tmp()
        val folder = File(root, "Ch1").apply { mkdirs() }
        DownloadSidecars.write(DownloadSidecars.chapterFile(folder), sidecar)
        assertEquals(1, DownloadSidecars.sweep(listOf(root)))
        assertFalse(folder.exists())
    }

    @Test
    fun `sweep keeps chapter sidecar with pages`() {
        val root = tmp()
        val folder = File(root, "Ch1").apply { mkdirs() }
        File(folder, "000.png").writeText("x")
        DownloadSidecars.write(DownloadSidecars.chapterFile(folder), sidecar)
        assertEquals(0, DownloadSidecars.sweep(listOf(root)))
        assertTrue(File(folder, "000.png").exists())
        assertTrue(DownloadSidecars.chapterFile(folder).exists())
    }

    @Test
    fun `sweep skips incomplete chapter folder`() {
        val root = tmp()
        val folder = File(root, "Ch1").apply { mkdirs() }
        File(folder, ".incomplete").writeText("")
        DownloadSidecars.write(DownloadSidecars.chapterFile(folder), sidecar)
        assertEquals(0, DownloadSidecars.sweep(listOf(root)))
        assertTrue(File(folder, ".incomplete").exists())
        assertTrue(DownloadSidecars.chapterFile(folder).exists())
    }

    @Test
    fun `sweep deletes video sidecar with no video`() {
        val root = tmp()
        val side = DownloadSidecars.videoFile(File(root, "Ep 1.mp4"))
        DownloadSidecars.write(side, sidecar)
        assertEquals(1, DownloadSidecars.sweep(listOf(root)))
        assertFalse(side.exists())
    }

    @Test
    fun `sweep keeps video sidecar beside its video`() {
        val root = tmp()
        File(root, "Ep 1.mp4").writeText("x")
        val side = DownloadSidecars.videoFile(File(root, "Ep 1.mp4"))
        DownloadSidecars.write(side, sidecar)
        assertEquals(0, DownloadSidecars.sweep(listOf(root)))
        assertTrue(side.exists())
    }

    @Test
    fun `sweep does not treat subtitles as the video`() {
        val root = tmp()
        File(root, "Ep 1.en.srt").writeText("x")
        val side = DownloadSidecars.videoFile(File(root, "Ep 1.mp4"))
        DownloadSidecars.write(side, sidecar)
        assertEquals(1, DownloadSidecars.sweep(listOf(root)))
        assertFalse(side.exists())
    }

    @Test
    fun `sweep keeps folder with hidden subdirectory`() {
        val root = tmp()
        val folder = File(root, "Ch1").apply { mkdirs() }
        File(folder, ".thumbs").mkdirs()
        DownloadSidecars.write(DownloadSidecars.chapterFile(folder), sidecar)
        assertEquals(1, DownloadSidecars.sweep(listOf(root)))
        assertFalse(DownloadSidecars.chapterFile(folder).exists())
        assertTrue(folder.exists())
        assertTrue(File(folder, ".thumbs").exists())
    }

    @Test
    fun `sweep never deletes the root`() {
        val root = tmp()
        DownloadSidecars.write(DownloadSidecars.chapterFile(root), sidecar)
        assertEquals(1, DownloadSidecars.sweep(listOf(root)))
        assertFalse(DownloadSidecars.chapterFile(root).exists())
        assertTrue(root.exists())
    }

    @Test
    fun `sweep does not treat a directory as the video`() {
        val root = tmp()
        File(root, "Ep 1.mkv").mkdirs()
        val side = DownloadSidecars.videoFile(File(root, "Ep 1.mp4"))
        DownloadSidecars.write(side, sidecar)
        assertEquals(1, DownloadSidecars.sweep(listOf(root)))
        assertFalse(side.exists())
    }

    @Test
    fun `sweep ignores missing root`() {
        assertEquals(0, DownloadSidecars.sweep(listOf(File("/nope"))))
    }

    private fun chapterDir(root: File, title: String, name: String, url: String? = null): File =
        File(root, "$title/$name").apply {
            mkdirs()
            File(this, "000.png").writeText("x")
            if (url != null) DownloadSidecars.write(DownloadSidecars.chapterFile(this), sidecar.copy(chapterUrl = url))
        }

    private val anyFolder: (File) -> Boolean = { it.isDirectory }

    @Test
    fun `chapterFolders matches by sidecar url when the folder name differs`() {
        val root = tmp()
        val dir = chapterDir(root, "Other Title", "Chapter One", url = "https://x/c1")
        val found = DownloadSidecars.chapterFolders(root, mapOf("https://x/c1" to File(root, "Title/Chapter 1")), anyFolder)
        assertEquals(mapOf("https://x/c1" to dir), found)
    }

    @Test
    fun `chapterFolders falls back to the folder name when it has no sidecar`() {
        val root = tmp()
        val dir = chapterDir(root, "Title", "Chapter 1")
        val found = DownloadSidecars.chapterFolders(root, mapOf("https://x/c1" to dir), anyFolder)
        assertEquals(mapOf("https://x/c1" to dir), found)
    }

    @Test
    fun `chapterFolders skips a name match whose sidecar names another chapter`() {
        val root = tmp()
        val dir = chapterDir(root, "Title", "Chapter 1", url = "https://other/c1")
        val found = DownloadSidecars.chapterFolders(root, mapOf("https://x/c1" to dir), anyFolder)
        assertEquals(emptyMap(), found)
    }

    @Test
    fun `chapterFolders leaves out folders that are not complete`() {
        val root = tmp()
        val dir = chapterDir(root, "Title", "Chapter 1", url = "https://x/c1")
        val found = DownloadSidecars.chapterFolders(root, mapOf("https://x/c1" to dir)) { false }
        assertEquals(emptyMap(), found)
    }

    @Test
    fun `chapterFolders ignores missing root`() {
        assertEquals(emptyMap(), DownloadSidecars.chapterFolders(File("/nope"), mapOf("a" to File("/nope/a")), anyFolder))
    }
}
