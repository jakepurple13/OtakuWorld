package com.programmersbox.desktop

import com.programmersbox.sharedcomponents.notify.DesktopNotifier
import com.programmersbox.sharedcomponents.notify.DesktopNotificationType
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastMediaServer
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.cast.DesktopTv
import com.programmersbox.anime.shared.cast.TvLinkPlayer
import com.programmersbox.anime.shared.downloads.EpisodeDownloadQueue
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.anime.shared.subtitles.JvmSubtitleSettingsRepository
import com.programmersbox.anime.shared.videos.SharedVideoContent
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GenericAnimeDesktopTest {

    private class FakeSource(
        var storages: List<KmpStorage>,
        var resolveError: Exception? = null,
    ) : KmpApiService {
        override val baseUrl = "http://test"
        override suspend fun chapterInfo(chapterModel: KmpChapterModel) = storages
        override suspend fun resolve(storage: KmpStorage): KmpStorage {
            resolveError?.let { throw it }
            return storage.copy(link = storage.link + "?resolved").also { it.headers.putAll(storage.headers) }
        }
    }

    private class TestInfo(
        holder: StorageHolder,
        tv: DesktopTv,
        folder: File,
    ) : GenericAnimeDesktop(
        appConfig = AppConfig("test", BuildType.NoFirebase, false),
        episodeDownloads = EpisodeDownloadQueue { _, _, _, _, _ -> error("enqueueDownload is overridden") },
        storageHolder = holder,
        notifier = object : DesktopNotifier {
            override fun notify(title: String, message: String, type: DesktopNotificationType) = Unit
        },
        tv = tv,
        subtitleSettings = JvmSubtitleSettingsRepository(File(folder, "style.json")),
        generatedSubtitles = SubtitleFallbackDirs(File(folder, "generated")),
    ) {
        var tvPlays = false
        val casts = CompletableDeferred<CastRequest>()
        override fun isCasting() = tvPlays || super.isCasting()
        override suspend fun cast(request: CastRequest) {
            casts.complete(request)
        }

        val messages = mutableListOf<String>()
        val enqueued = mutableListOf<KmpStorage>()

        override fun notifyUser(title: String, message: String, isError: Boolean) {
            messages += "$title: $message"
        }

        override fun enqueueDownload(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) {
            enqueued += storage
        }
    }

    private val navigated = mutableListOf<Any>()
    private val holder = StorageHolder()

    @get:Rule
    val folder = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)

    /** Nothing is linked. */
    private val tv by lazy {
        val link = TvLink(
            LinkedTvs({ error("Nothing to read") }, hasFile = { false }),
            object : TvFinder {
                override val open = flowOf(emptyList<OpenTv>())
            },
            scope,
            { "Computer" },
        )
        val player = TvLinkPlayer(link, CastMediaServer(OkHttpClient(), { null }), { false }, scope, onSession = {})
        DesktopTv(link, player, DefaultInAppNotifier(scope), scope)
    }
    private val info by lazy { TestInfo(holder, tv, folder.root) }

    @AfterTest
    fun reset() {
        info.episodeLoader.decide(EpisodeLoadDecision.Cancel)
        scope.cancel()
    }

    /** Waits until the loader shows a step that is waiting on the user. */
    private suspend fun awaitWaiting(): com.programmersbox.anime.shared.episodeload.EpisodeLoadState {
        repeat(200) {
            val st = info.episodeLoader.state
            if (st != null && (st.step is EpisodeLoadStep.ChooseSource || st.step is EpisodeLoadStep.Failed)) return st
            kotlinx.coroutines.delay(10)
        }
        error("loader never waited, state=${info.episodeLoader.state}")
    }

    private fun storage(quality: String) = KmpStorage(link = "http://v/$quality", quality = quality, source = "src")

    private fun fixtures(source: KmpApiService): Pair<KmpChapterModel, KmpInfoModel> {
        val chapter = KmpChapterModel("Ep 1", "u", "", "u", source)
        return chapter to KmpInfoModel("Show", "", "u", "http://img", listOf(chapter), emptyList(), emptyList(), source)
    }

    @Test
    fun singleVideoPlaysImmediately() = runBlocking {
        val source = FakeSource(listOf(storage("720p")))
        val (chapter, show) = fixtures(source)

        info.chapterOnClick(chapter, listOf(chapter), show, nav(navigated))

        val screen = navigated.single() as VideoScreen
        assertEquals("http://v/720p?resolved", screen.showPath)
        assertEquals("http://v/720p?resolved", holder.storageModel?.link)
        assertEquals("Show", holder.showTitle)
        assertEquals("http://img", holder.posterUrl)
        assertEquals(show.url, holder.showUrl)
        // chapterOnClick returns once navigated; the overlay is held until the player finishes the hand-off.
        assertEquals(EpisodeLoadStep.OpeningPlayer, info.episodeLoader.state?.step)
        info.episodeLoader.finishHandoff()
        assertNull(info.episodeLoader.state)
    }

    @Test
    fun playGoesToTheTvWhileItPlays() = runBlocking {
        val stream = storage("720p").copy(subtitles = listOf(KmpSubtitle("http://v/en.vtt", "English")))
        val source = FakeSource(listOf(stream))
        val (chapter, show) = fixtures(source)
        info.tvPlays = true

        info.chapterOnClick(chapter, listOf(chapter), show, nav(navigated))

        val request = withTimeout(10_000) { info.casts.await() }
        assertEquals("http://v/720p?resolved", request.url)
        assertEquals(listOf("Show", "Ep 1", "http://img"), listOf(request.showTitle, request.episodeName, request.posterUrl))
        assertEquals(listOf("u", "u"), listOf(request.itemUrl, request.episodeUrl))
        assertEquals("src", request.headers["referer"])
        assertTrue(navigated.isEmpty())
        assertNull(holder.storageModel)
        assertNull(info.episodeLoader.state)
    }

    @Test
    fun playOpensThePlayerOtherwise() = runBlocking {
        val (chapter, show) = fixtures(FakeSource(listOf(storage("720p"))))

        info.chapterOnClick(chapter, listOf(chapter), show, nav(navigated))

        assertEquals("Ep 1", (navigated.single() as VideoScreen).showName)
        assertTrue(!info.casts.isCompleted)
    }

    @Test
    fun aVideoOfTheLibraryGoesToTheTv() = runBlocking {
        val video = folder.newFile("Episode 1.mp4")
        folder.newFile("Episode 1.0.English.srt")

        info.castDownload(SharedVideoContent("Episode 1", video.path, duration = 1_000, lastPlayedPositionMs = 500))

        val request = withTimeout(10_000) { info.casts.await() }
        assertEquals(video, request.localFile)
        assertEquals(500, request.startPositionMs)
        assertEquals(listOf("English"), request.subtitles.map { it.lang })
    }

    @Test
    fun multipleVideosOpenChoice() = runBlocking {
        val source = FakeSource(listOf(storage("720p"), storage("1080p")))
        val (chapter, show) = fixtures(source)

        val job = launch { info.chapterOnClick(chapter, listOf(chapter), show, nav(navigated)) }
        val st = awaitWaiting()

        val step = st.step as EpisodeLoadStep.ChooseSource
        assertEquals(2, step.sources.size)
        assertEquals(EpisodeAction.Play, st.action)
        assertTrue(navigated.isEmpty())
        info.episodeLoader.decide(EpisodeLoadDecision.Cancel)
        job.join()
    }

    @Test
    fun resolveFailureReported() = runBlocking {
        val source = FakeSource(listOf(storage("720p")), resolveError = IllegalStateException("boom"))
        val (chapter, show) = fixtures(source)

        val job = launch { info.chapterOnClick(chapter, listOf(chapter), show, nav(navigated)) }
        val st = awaitWaiting()

        assertTrue(st.step is EpisodeLoadStep.Failed)
        assertTrue(navigated.isEmpty())
        assertNull(holder.storageModel)
        assertTrue(info.messages.isEmpty(), info.messages.toString())
        info.episodeLoader.decide(EpisodeLoadDecision.Cancel)
        job.join()
    }

    @Test
    fun downloadWithMultipleVideosOpensChoice() = runBlocking {
        val source = FakeSource(listOf(storage("720p"), storage("1080p")))
        val (chapter, show) = fixtures(source)

        val job = launch { info.startDownload(chapter, show) }
        val st = awaitWaiting()

        assertEquals(EpisodeAction.Download, st.action)
        assertTrue(st.step is EpisodeLoadStep.ChooseSource)
        assertTrue(info.enqueued.isEmpty())
        info.episodeLoader.decide(EpisodeLoadDecision.Cancel)
        job.join()
    }

    @Test
    fun downloadResolveFailureReported() = runBlocking {
        val source = FakeSource(listOf(storage("720p")), resolveError = IllegalStateException("boom"))
        val (chapter, show) = fixtures(source)

        info.startDownload(chapter, show)

        assertTrue(info.messages.single().contains("boom"), info.messages.toString())
        assertTrue(info.enqueued.isEmpty())
    }

    @Test
    fun downloadWithSingleVideoResolvesThenEnqueues() = runBlocking {
        val source = FakeSource(listOf(storage("720p")))
        val (chapter, show) = fixtures(source)

        info.startDownload(chapter, show)

        assertEquals("http://v/720p?resolved", info.enqueued.single().link)
    }

    @Test
    fun downloadWithNoVideosReportsError() = runBlocking {
        val source = FakeSource(emptyList())
        val (chapter, show) = fixtures(source)

        info.startDownload(chapter, show)

        assertTrue(info.messages.single().contains("no videos"), info.messages.toString())
        assertTrue(info.enqueued.isEmpty())
    }
}

private fun nav(log: MutableList<Any>): NavigationActions =
    Proxy.newProxyInstance(
        NavigationActions::class.java.classLoader,
        arrayOf(NavigationActions::class.java)
    ) { _, method, args ->
        if (method.name == "navigate") log += args!![0]
        null
    } as NavigationActions
