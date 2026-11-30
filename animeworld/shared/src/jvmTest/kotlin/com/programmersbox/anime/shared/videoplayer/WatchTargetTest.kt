package com.programmersbox.anime.shared.videoplayer

import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchTargetTest {
    private fun stream(itemUrl: String? = "item") = VideoScreen(
        showPath = "https://cdn/x.m3u8",
        showName = "Ep 1",
        downloadOrStream = false,
        referer = "",
        episodeUrl = "ep-url",
        itemUrl = itemUrl,
        episodeName = "Ep 1",
        source = "src",
    )

    private fun download() = VideoScreen(showPath = "x", showName = "x", downloadOrStream = true, referer = "")

    @Test
    fun `stream target built from screen fields`() {
        assertEquals(DownloadSidecar(chapterUrl = "ep-url", chapterName = "Ep 1", itemUrl = "item", source = "src"), stream().watchTarget(null))
    }

    @Test
    fun `stream without item url has no target`() {
        assertNull(stream(itemUrl = null).watchTarget(null))
    }

    @Test
    fun `download target read from sidecar`() {
        val dir = Files.createTempDirectory("watch").toFile()
        try {
            val video = File(dir, "ep.mp4").apply { writeText("v") }
            val sidecar = DownloadSidecar(chapterUrl = "c", chapterName = "n", itemUrl = "i", source = "s")
            DownloadSidecars.write(DownloadSidecars.videoFile(video), sidecar)
            assertEquals(sidecar, download().watchTarget(video))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `download without sidecar has no target`() {
        val dir = Files.createTempDirectory("watch").toFile()
        try {
            assertNull(download().watchTarget(File(dir, "ep.mp4").apply { writeText("v") }))
        } finally {
            dir.deleteRecursively()
        }
    }
}
