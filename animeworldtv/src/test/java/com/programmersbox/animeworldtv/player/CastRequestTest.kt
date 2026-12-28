package com.programmersbox.animeworldtv.player

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.VideoViewModel
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** What the phone's player hands to a TV. Tested here because this module has the libraries for it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CastRequestTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** The view model watches the battery, which asks for the settings. */
    @Before
    fun setUp() {
        val settings = NewSettingsHandling(
            object : DataStore<Settings> {
                override val data = flowOf(Settings())
                override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
            }
        )
        startKoin { modules(module { single { settings } }) }
    }

    @After
    fun tearDown() = stopKoin()

    private fun request(screen: VideoScreen, storage: KmpStorage? = null): CastRequest = runBlocking {
        val viewModel = VideoViewModel(
            screen,
            context,
            StorageHolder().apply { storageModel = storage },
            InMemorySubtitleSettingsRepository(),
            idleReadMarker(context),
            testContinueWatchingLog(context),
        )
        viewModel.castRequest().also { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() }
    }

    private val CastRequest.episode get() = listOf(itemUrl, episodeUrl, source)

    private fun download(file: File) =
        request(VideoScreen(showPath = file.path, showName = "Part 1", downloadOrStream = true, referer = ""))

    @Test
    fun a_stream_says_what_it_is() {
        val screen = VideoScreen(
            showPath = "https://cdn.example/1.m3u8",
            showName = "Part 1",
            downloadOrStream = false,
            referer = "https://hoshi.example/",
            episodeUrl = "https://hoshi.example/lantern/1",
            itemUrl = "https://hoshi.example/lantern",
            source = "hoshi",
        )
        val request = request(screen, KmpStorage(link = screen.showPath))

        assertEquals(listOf(screen.itemUrl, screen.episodeUrl, "hoshi"), request.episode)
        assertEquals("https://hoshi.example/", request.headers.entries.single { it.key.equals("referer", ignoreCase = true) }.value)
    }

    @Test
    fun a_download_says_what_its_sidecar_says() {
        val video = folder.newFile("Lantern.mp4").apply { writeText("video") }
        val sidecar = DownloadSidecar(chapterUrl = "episode-url", chapterName = "Part 1", itemUrl = "item-url", source = "hoshi")
        DownloadSidecars.write(DownloadSidecars.videoFile(video), sidecar)
        val request = download(video)

        assertEquals(video, request.localFile)
        assertEquals(listOf("item-url", "episode-url", "hoshi"), request.episode)
    }

    @Test
    fun a_download_without_a_sidecar() {
        assertEquals(listOf(null, null, null), download(folder.newFile("Lantern.mp4").apply { writeText("video") }).episode)
    }
}
