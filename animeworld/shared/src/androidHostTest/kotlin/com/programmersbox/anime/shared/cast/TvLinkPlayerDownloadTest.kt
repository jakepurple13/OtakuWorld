package com.programmersbox.anime.shared.cast

import android.app.Application
import com.programmersbox.anime.shared.videos.SharedVideoContent
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The one test of [TvLinkPlayer] that needs Android: it asks the app's settings for where a download was left. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
internal class TvLinkPlayerDownloadTest : TvLinkPlayerHarness() {

    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun a_download_of_an_incognito_source() = test {
        connect()
        val video = folder.newFile("Episode 1.mp4").apply { writeText("the video") }
        val sidecar = DownloadSidecar(chapterUrl = "episode-url", chapterName = "Episode 1", itemUrl = "item-url", source = "Secret source")
        DownloadSidecars.write(DownloadSidecars.videoFile(video), sidecar)
        val request = downloadCastRequest(app, SharedVideoContent("Episode 1", video.path, 0, 0)) { null }
        assertEquals(video, request.localFile)
        val sent = cast(request)
        assertEquals(listOf("item-url", "episode-url", "Secret source"), listOf(sent.itemUrl, sent.episodeUrl, sent.source))
        assertTrue(sent.incognito)
    }
}
