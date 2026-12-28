package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class PlayerCastRequestTest {

    @get:Rule
    val folder = TemporaryFolder()
    private val fallback by lazy { SubtitleFallbackDirs(File(folder.root, "generated")) }

    @Test
    fun aStreamKeepsItsShowWhenAnotherTabPlaysSomethingElse() = runBlocking {
        val english = KmpSubtitle("https://hoshi.example/en.vtt", "English")
        val german = KmpSubtitle("https://hoshi.example/de.vtt", "Deutsch")
        val holder = StorageHolder().apply {
            storageModel = KmpStorage(link = "https://hoshi.example/1.m3u8", subtitles = listOf(english, german))
            showTitle = "Hoshi"
            posterUrl = "https://hoshi.example/hoshi.jpg"
        }
        val make = playerCastRequest(VideoScreen("https://hoshi.example/1.m3u8", "Episode 1", false, ""), holder, fallback)
        holder.storageModel = KmpStorage(link = "https://lantern.example/2.m3u8")
        holder.showTitle = "Lantern Road"
        holder.posterUrl = null

        val request = make(61_000, german)
        assertEquals("https://hoshi.example/1.m3u8", request.url)
        assertEquals(listOf("Hoshi", "Episode 1", "https://hoshi.example/hoshi.jpg"), listOf(request.showTitle, request.episodeName, request.posterUrl))
        assertEquals(61_000, request.startPositionMs)
        assertEquals(1, request.selectedSubtitle)
        assertNull(make(0, null).selectedSubtitle)
    }

    @Test
    fun aDownloadComesWithItsSubtitles() = runBlocking {
        val video = folder.newFile("Episode 1.mp4")
        val subtitle = folder.newFile("Episode 1.0.English.srt")
        val make = playerCastRequest(VideoScreen(video.path, "Episode 1", true, ""), StorageHolder(), fallback)
        val found = make(0, null).subtitles.single()
        assertEquals(subtitle.name, File(java.net.URI(found.url)).name)
        val request = make(5_000, found)
        assertEquals(video, request.localFile)
        assertEquals(5_000, request.startPositionMs)
        assertEquals(0, request.selectedSubtitle)
    }
}
