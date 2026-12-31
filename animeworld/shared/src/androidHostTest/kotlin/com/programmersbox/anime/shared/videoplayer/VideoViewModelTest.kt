package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class VideoViewModelTest {

    private object Source : KmpApiService {
        override val baseUrl = "https://site"
        override val serviceName = "SITE"
    }

    private val episode = KmpChapterModel("Episode 1", "https://site/show/1", "", "https://site/show", Source)
    private val show = KmpInfoModel("Show", "", "https://site/show", "https://site/cover.jpg", listOf(episode), emptyList(), emptyList(), Source)
    private val stream = KmpStorage(link = "https://cdn/1.mp4").apply { headers["referer"] = "https://site" }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val holder = StorageHolder().apply { hold(stream, episode, show) }
    private val viewModels = ViewModelStore()

    private val jobs = mutableListOf<Job>()

    /** For the battery, which every view model reads in the background. */
    @BeforeTest
    fun setUp() {
        startKoin { modules(module { single { testSettings() } }) }
    }

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        // One that still runs without Koin would fail the next test
        while (jobs.any { !it.isCompleted }) shadowOf(Looper.getMainLooper()).idle()
        stopKoin()
    }

    @Test
    fun a_download_ignores_a_stream_that_is_still_held() {
        // A player that is still closing hasn't cleared the holder yet
        val viewModel = open(VideoScreen("/videos/other.mp4", "Other", downloadOrStream = true, referer = ""))

        assertEquals("/videos/other.mp4", viewModel.showPath)
        assertNull(viewModel.mimeType)
        assertEquals("/videos/other.mp4", viewModel.resumeKey)
        // Its picture size would be saved for the wrong show
        assertNull(viewModel.pictureZoom.showUrl)
        assertNull(viewModel.showTitle)
        assertNull(viewModel.posterUrl)
        assertNull(viewModel.sourceName)
    }

    @Test
    fun closing_a_download_keeps_the_stream_that_is_held() {
        open(VideoScreen("/videos/other.mp4", "Other", downloadOrStream = true, referer = ""))

        viewModels.clear()

        assertSame(stream, holder.storageModel)
        assertEquals(NowPlaying(show, episode), holder.nowPlaying)
    }

    @Test
    fun a_stream_plays_what_is_held_and_clears_it() {
        val viewModel = open(VideoScreen("https://old.example/1.mp4", "Episode 1", downloadOrStream = false, referer = "", episodeUrl = episode.url))
        assertEquals("https://cdn/1.mp4", viewModel.showPath)
        assertEquals("https://site/show", viewModel.pictureZoom.showUrl)
        assertEquals("Show", viewModel.showTitle)
        assertEquals("https://site/cover.jpg", viewModel.posterUrl)
        assertEquals("SITE", viewModel.sourceName)

        viewModels.clear()

        assertNull(holder.storageModel)
        assertNull(holder.nowPlaying)
    }

    @Test
    fun a_player_that_the_system_destroys_keeps_its_episode_for_the_next_one() {
        val screen = VideoScreen("https://old.example/1.mp4", "Episode 1", downloadOrStream = false, referer = "", episodeUrl = episode.url)
        open(screen).keepsEpisode = true

        viewModels.clear()

        assertEquals("Show", open(screen).showTitle)
    }

    private fun open(screen: VideoScreen) = VideoViewModel(
        screen, context, holder, InMemorySubtitleSettingsRepository(), testReadMarker(context), testContinueWatching(context),
    ).also {
        viewModels.put("player", it)
        jobs += it.viewModelScope.coroutineContext.job.children
    }
}
