package com.programmersbox.animeworldtv.player

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/** Starting an episode, from OK on its row to the player, writes to the history and the heat map. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class WatchLogTest {

    private class Source(private val streams: List<KmpStorage>, private val broken: Boolean = false) : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        override suspend fun chapterInfo(chapterModel: KmpChapterModel) = streams
        override suspend fun resolve(storage: KmpStorage) = if (broken) error("HTTP 503") else storage
    }

    /** What was written, in order. */
    private val written = CopyOnWriteArrayList<Any>()
    private var incognito: String? = null

    /** What was looked up, to be incognito or not. */
    private val asked = CopyOnWriteArrayList<String>()

    private val historyDao = proxy<HistoryDao> { method, args ->
        written += if (method == "insertRecentlyViewed") args[0] else "$method ${args[0]}"
    }
    private val heatMapDao = proxy<HeatMapDao> { method, _ -> written += method }
    private val itemDao = proxy<ItemDao> { method, args ->
        check(method == "getIncognitoSourceSync")
        val source = args[0] as String
        asked += source
        if (source == incognito) IncognitoSource(source, source, isIncognito = true) else null
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, arrayOf(*args.orEmpty())).let { if (it is Boolean) Unit else it }
        } as T

    private val favorites = FavoritesRepository(
        dao = itemDao,
        systemAlerter = SystemAlerter(itemDao, ApplicationProvider.getApplicationContext(), "tv"),
        authManager = proxy<AuthManager> { method, _ -> error(method) },
        sourceRepository = SourceRepository(),
    )
    private val actions = Navigation3Actions()
    private val notifier = DefaultInAppNotifier()
    private val tv by lazy {
        GenericAnimeTv(
            context = ApplicationProvider.getApplicationContext(),
            storageHolder = StorageHolder(),
            watchLog = WatchLog(historyDao, heatMapDao, favorites, DataStoreHandling()),
            episodeFiles = EpisodeFiles(ApplicationProvider.getApplicationContext()) { flowOf(emptyList()) },
            downloadQueue = DownloadQueueSource(ApplicationProvider.getApplicationContext()),
            dataStoreHandling = DataStoreHandling(),
            notifier = notifier,
            appConfig = AppConfig("AnimeWorld", BuildType.NoFirebase, isDebug = true),
        )
    }

    private val stream = KmpStorage(link = "https://videos.example/1.mp4", quality = "1080p")

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        otakuDataStore = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out. State: ${tv.episodeLoader.state}, written: $written" }
            Thread.sleep(5)
        }
    }

    /** Runs [during] while the episode loads, then waits until the load is over. */
    private fun play(source: KmpApiService, number: Int = 1, during: () -> Unit = {}) = runBlocking {
        val episode = KmpChapterModel("Part $number", "https://hoshi.example/lantern/$number", "", "", source)
        val show = KmpInfoModel(
            "Lantern Road", "About lanterns", "https://hoshi.example/lantern", "cover", listOf(episode), emptyList(), emptyList(), source,
        )
        val job = launch(Dispatchers.IO) { tv.chapterOnClick(episode, show.chapters, show, actions, null) }
        during()
        job.join()
    }

    @Test
    fun a_started_episode_is_saved_once() {
        play(Source(listOf(stream)))
        waitUntil { "upsertHeatMap" in written }

        assertTrue(actions.backStack.last() is VideoScreen)
        assertEquals(3, written.size)
        val recent = written[0] as RecentModel
        assertEquals(
            listOf("Lantern Road", "About lanterns", "https://hoshi.example/lantern", "cover", "hoshi"),
            listOf(recent.title, recent.description, recent.url, recent.imageUrl, recent.source),
        )
        assertEquals("removeOldData 50", written[1])
    }

    @Test
    fun a_dash_stream_plays() {
        play(Source(listOf(stream.copy(link = "https://videos.example/manifest.mpd"))))
        waitUntil { "upsertHeatMap" in written }
        assertEquals("https://videos.example/manifest.mpd", (actions.backStack.last() as VideoScreen).showPath)
    }

    @Test
    fun a_second_ok_while_the_player_opens_is_not_another_start() {
        play(Source(listOf(stream)))
        waitUntil { "upsertHeatMap" in written }
        // Nobody called finishHandoff, so the loader ignores this one
        play(Source(listOf(stream)))

        Thread.sleep(200)
        assertEquals(1, written.count { it == "upsertHeatMap" })
    }

    @Test
    fun the_same_episode_from_another_server_is_not_another_start() {
        play(Source(listOf(stream)))
        waitUntil { "upsertHeatMap" in written }
        val first = actions.backStack.last()
        tv.episodeLoader.finishHandoff()
        waitUntil { tv.episodeLoader.state == null }
        // The loader's lock is released a moment later
        waitUntil {
            play(Source(listOf(stream)))
            actions.backStack.last() != first
        }

        Thread.sleep(200)
        assertEquals(1, written.count { it == "upsertHeatMap" })
        // A page of its own although the link is the same, or it wouldn't open. The old one is gone.
        assertTrue(actions.backStack.last() is VideoScreen)
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun another_episode_from_the_player_takes_its_place_and_counts() {
        play(Source(listOf(stream)))
        waitUntil { "upsertHeatMap" in written }
        tv.episodeLoader.finishHandoff()
        waitUntil {
            play(Source(listOf(stream)), number = 2)
            (actions.backStack.last() as VideoScreen).episodeName == "Part 2"
        }

        waitUntil { written.count { it == "upsertHeatMap" } == 2 }
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun the_same_episode_opened_again_later_counts_again() {
        play(Source(listOf(stream)))
        waitUntil { "upsertHeatMap" in written }
        val first = actions.backStack.last()
        tv.episodeLoader.finishHandoff()
        actions.popBackStack()
        waitUntil {
            play(Source(listOf(stream)))
            actions.backStack.size == 2
        }

        waitUntil { written.count { it == "upsertHeatMap" } == 2 }
        // An equal page could get the closed player of the one that still fades out
        assertNotEquals(first, actions.backStack.last())
    }

    @Test
    fun a_cancelled_choice_is_not_saved() {
        play(Source(listOf(stream, stream.copy(quality = "480p")))) {
            waitUntil { tv.episodeLoader.state?.step is EpisodeLoadStep.ChooseSource }
            tv.episodeLoader.decide(EpisodeLoadDecision.Cancel)
        }

        Thread.sleep(200)
        assertEquals(emptyList<Any>(), written)
    }

    @Test
    fun a_failed_episode_is_not_saved() {
        play(Source(listOf(stream), broken = true)) {
            waitUntil { tv.episodeLoader.state?.step is EpisodeLoadStep.Failed }
            tv.episodeLoader.decide(EpisodeLoadDecision.Cancel)
        }

        Thread.sleep(200)
        assertEquals(emptyList<Any>(), written)
    }

    @Test
    fun ok_while_a_cancelled_episode_still_blocks_says_so_and_nothing_opens_later() {
        val answer = CountDownLatch(1)
        val source = object : KmpApiService by Source(listOf(stream)) {
            override suspend fun resolve(storage: KmpStorage) = storage.also { answer.await() }
        }
        play(source) {
            try {
                waitUntil { tv.episodeLoader.state?.step is EpisodeLoadStep.Resolving }
                tv.episodeLoader.decide(EpisodeLoadDecision.Cancel)
                assertEquals(emptyList<Any>(), notifier.banners.value)

                play(Source(listOf(stream)))
                play(Source(listOf(stream)))

                assertEquals(listOf("The last episode is still stopping"), notifier.banners.value.map { it.title })
            } finally {
                answer.countDown()
            }
        }

        Thread.sleep(200)
        assertEquals(emptyList<Any>(), written)
        assertEquals(1, actions.backStack.size)

        play(Source(listOf(stream)))
        assertTrue(actions.backStack.last() is VideoScreen)
        waitUntil { "upsertHeatMap" in written }
    }

    @Test
    fun an_incognito_title_or_source_is_not_counted() {
        for (name in listOf("https://hoshi.example/lantern", "hoshi")) {
            incognito = name
            asked.clear()
            play(Source(listOf(stream)))
            waitUntil { name in asked }
            tv.episodeLoader.finishHandoff()
            waitUntil { tv.episodeLoader.state == null }
            actions.popBackStack()
        }

        Thread.sleep(200)
        assertEquals(emptyList<Any>(), written)
    }
}
