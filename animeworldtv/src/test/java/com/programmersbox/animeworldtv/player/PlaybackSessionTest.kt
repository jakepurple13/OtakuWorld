package com.programmersbox.animeworldtv.player

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlaybackSession
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlaybackSessionTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val videos = context.getSharedPreferences("videos", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    /** Every episode marked as watched, in order. */
    private val marked = LinkedBlockingQueue<ChapterWatched>()

    private val itemDao = proxy<ItemDao> { name, args ->
        when (name) {
            "getIncognitoSourceSync" -> null
            "insertChapter" -> marked.add(args.first() as ChapterWatched).let { }
            else -> error(name)
        }
    }

    private val marker = DownloadReadMarker(
        FavoritesRepository(
            dao = itemDao,
            systemAlerter = SystemAlerter(itemDao, context, context.packageName),
            authManager = proxy<AuthManager> { name, _ -> error(name) },
            sourceRepository = SourceRepository(),
        ),
        NewSettingsHandling(
            object : DataStore<Settings> {
                override val data = flowOf(Settings())
                override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
            }
        ),
    )

    private inline fun <reified T : Any> proxy(crossinline answer: (name: String, args: Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, args.orEmpty())
        } as T

    @After
    fun tearDown() = scope.cancel()

    private fun session(videoScreen: VideoScreen, storage: KmpStorage? = null) =
        PlaybackSession(videoScreen, context, storage, InMemorySubtitleSettingsRepository(), marker, scope)

    /** The episode, played from [link]. */
    private fun stream(link: String, storage: KmpStorage = KmpStorage(link = link)) = session(
        VideoScreen(
            showPath = link,
            showName = "Part 1",
            downloadOrStream = false,
            referer = "",
            episodeUrl = EPISODE,
            itemUrl = "https://hoshi.example/lantern",
            episodeName = "Part 1",
            source = "hoshi",
        ),
        storage,
    )

    private fun download(path: String) =
        session(VideoScreen(showPath = path, showName = "Part 1", downloadOrStream = true, referer = ""))

    @Test
    fun a_stream_resumes_from_a_new_link() {
        stream("https://cdn.example/1.m3u8?token=a").savePosition(90_000)

        assertEquals(90_000L, stream("https://cdn.example/1.m3u8?token=b").loadPosition())
        assertEquals(90_000L, context.streamPositions().getLong(EPISODE, -1))
    }

    @Test
    fun a_download_resumes_by_its_path() {
        download("/videos/a.mp4").savePosition(90_000)

        assertEquals(90_000L, download("/videos/a.mp4").loadPosition())
        assertEquals(0L, download("/videos/b.mp4").loadPosition())
        assertEquals(mapOf("/videos/a.mp4" to 90_000L), videos.all)
        assertEquals(emptyMap<String, Any>(), context.streamPositions().all)
    }

    @Test
    fun a_stream_saved_by_an_older_version_resumes_from_its_link() {
        videos.edit().putLong("https://cdn.example/1.mp4", 90_000).commit()

        assertEquals(90_000L, stream("https://cdn.example/1.mp4").loadPosition())

        // Even 0, saved at the end of an episode, wins over the old entry
        context.streamPositions().edit().putLong(EPISODE, 0).commit()
        assertEquals(0L, stream("https://cdn.example/1.mp4").loadPosition())
    }

    @Test
    fun saving_a_stream_removes_the_old_links() {
        videos.edit()
            .putLong("https://cdn.example/1.mp4", 1)
            .putLong("http://cdn.example/2.mp4", 2)
            .putLong("/videos/a.mp4", 3)
            .commit()

        stream("https://cdn.example/3.mp4").savePosition(90_000)

        assertEquals(mapOf("/videos/a.mp4" to 3L), videos.all)
    }

    @Test
    fun an_episode_is_marked_once_at_90_percent() {
        val session = stream("https://cdn.example/1.mp4")
        // What to mark is read in the background
        runBlocking { scope.coroutineContext.job.children.forEach { it.join() } }

        session.onPlaybackProgress(89_000, 100_000)
        assertNull(marked.poll(300, TimeUnit.MILLISECONDS))

        session.onPlaybackProgress(90_000, 100_000)
        assertEquals(EPISODE, marked.poll(5, TimeUnit.SECONDS)?.url)

        session.onPlaybackProgress(95_000, 100_000)
        assertNull(marked.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test
    fun the_media_source_has_the_link_the_type_and_the_subtitles() {
        val link = "https://cdn.example/1"
        val storage = KmpStorage(
            link = link,
            mimeType = "application/x-mpegURL",
            subtitles = listOf(KmpSubtitle("https://cdn.example/en.srt", "English")),
        )

        val video = stream(link, storage).mediaSource(ignoreSsl = false).mediaItem.localConfiguration!!

        assertEquals(link, video.uri.toString())
        assertEquals("application/x-mpegURL", video.mimeType)
        assertEquals(listOf("English"), video.subtitleConfigurations.map { it.label })
    }

    private companion object {
        const val EPISODE = "https://hoshi.example/lantern/1"
    }
}
