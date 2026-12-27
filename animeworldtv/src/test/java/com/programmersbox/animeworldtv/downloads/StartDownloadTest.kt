package com.programmersbox.animeworldtv.downloads

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.EpisodeDownloadRequest
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.anime.shared.downloads.episodeDownloadRequest
import com.programmersbox.anime.shared.downloads.episodeDownloadsDir
import com.programmersbox.anime.shared.hold
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.player.testFavorites
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

/** From "Download" on an episode to the queue. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StartDownloadTest {

    private val asked = AtomicInteger()

    /** What the source answers with. */
    private var streams = CompletableDeferred(listOf(KmpStorage(link = "https://videos.example/1.mp4", quality = "1080p")))
    private var broken = false

    private val hoshi = object : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            asked.incrementAndGet()
            return streams.await()
        }

        override suspend fun resolve(storage: KmpStorage) = if (broken) error("HTTP 503") else storage
    }

    private val drives = TestDrives()
    private val queue = MutableStateFlow(emptyList<QueuedDownload>())
    private val notifier = DefaultInAppNotifier()
    private val holder = StorageHolder()
    private val actions = Navigation3Actions()
    private lateinit var settings: DataStoreHandling
    private lateinit var tv: GenericAnimeTv

    private val episodes = (1..2).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", hoshi) }
    private val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "", episodes, emptyList(), emptyList(), hoshi)

    private inline fun <reified T> unused() =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ -> error(method.name) } as T

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(drives.context)
        otakuDataStore = TestPreferences()
        settings = DataStoreHandling()
        tv = GenericAnimeTv(
            context = drives.context,
            storageHolder = holder,
            watchLog = WatchLog(unused<HistoryDao>(), unused<HeatMapDao>(), testFavorites(drives.context), settings),
            episodeFiles = EpisodeFiles(drives.context) { queue },
            downloadQueue = DownloadQueueSource(drives.context),
            dataStoreHandling = settings,
            notifier = notifier,
            appConfig = AppConfig("AnimeWorld", BuildType.NoFirebase, isDebug = true),
        )
    }

    @After
    fun tearDown() {
        drives.delete()
    }

    private fun download(episode: KmpChapterModel = episodes[0]) = tv.downloadChapter(episode, episodes, show, actions)

    private fun nextBanner(): Pair<String, String?> = runBlocking {
        withTimeout(5_000) { notifier.banners.first { it.isNotEmpty() } }.first().let { it.title to it.subtitle }
    }

    private fun requests() = episodeDownloadsDir(drives.context).listFiles().orEmpty()
        .map { Json.decodeFromString<EpisodeDownloadRequest>(it.readText()) }

    @Test
    fun it_goes_to_the_tv_unless_a_drive_is_chosen() {
        download()
        assertEquals("Download started" to null, nextBanner())
        val storage = streams.getCompleted().single()
        val own = episodeDownloadRequest(storage, episodes[0], show, "${drives.own}/Episodes/")
        assertEquals(listOf(own), requests())

        notifier.dismissAll()
        runBlocking { settings.tvDownloadDrive.set(TestDrives.USB) }
        download()
        assertEquals("Download started" to null, nextBanner())
        assertEquals(setOf(own, own.copy(folder = "${drives.usb}/Episodes/")), requests().toSet())
    }

    @Test
    fun it_does_not_start_without_the_chosen_drive() {
        runBlocking { settings.tvDownloadDrive.set(TestDrives.USB) }
        drives.pullOutUsb()

        download()

        assertEquals("The USB drive isn't connected", nextBanner().first)
        assertEquals(0, asked.get())
        assertEquals(emptyList<Any>(), requests())
    }

    @Test
    fun it_does_not_start_when_there_is_little_space() {
        drives.setSpace(drives.own, freeBytes = 499_000_000)

        download()

        assertEquals("Not enough space", nextBanner().first)
        assertEquals(0, asked.get())
        assertEquals(emptyList<Any>(), requests())
    }

    @Test
    fun a_drive_that_goes_while_the_source_answers_stops_it() {
        runBlocking { settings.tvDownloadDrive.set(TestDrives.USB) }
        val answer = streams.getCompleted()
        streams = CompletableDeferred()
        download()
        waitUntil { asked.get() == 1 }

        drives.pullOutUsb()
        streams.complete(answer)

        assertEquals("The USB drive isn't connected", nextBanner().first)
        assertEquals(emptyList<Any>(), requests())
    }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out. State: ${tv.episodeLoader.state}" }
            Thread.sleep(5)
        }
    }

    @Test
    fun a_failure_is_a_banner() {
        broken = true
        download()
        assertEquals("Couldn't load 1080p" to "HTTP 503", nextBanner())

        notifier.dismissAll()
        waitUntil { tv.episodeLoader.state == null }
        streams = CompletableDeferred(emptyList())
        // The loader is free a moment after its state is gone
        waitUntil {
            download()
            nextBanner().also { notifier.dismissAll() }.first == "No sources found for Part 1"
        }
        assertEquals(emptyList<Any>(), requests())
    }

    @Test
    fun a_second_episode_while_the_first_one_loads_says_so() {
        val answer = streams.getCompleted()
        streams = CompletableDeferred()
        download()
        waitUntil { tv.episodeLoader.state != null }

        download(episodes[1])

        assertEquals("Another download is still starting" to "Try again in a moment", nextBanner())
        assertEquals(1, asked.get())
        streams.complete(answer)
        waitUntil { requests().isNotEmpty() }
        assertEquals(listOf("Lantern Road - Part 1"), requests().map { it.title })
    }

    private fun save(part: Int) = drives.write("Lantern Road - Part $part.mp4").also {
        val sidecar = DownloadSidecar(1, episodes[part - 1].url, "Part $part", show.url, "hoshi")
        DownloadSidecars.write(DownloadSidecars.videoFile(it), sidecar)
    }

    private fun states(vararg expected: Pair<Int, ChapterDownloadUiState>) = runBlocking {
        val wanted = expected.associate { (part, state) -> episodes[part - 1].url to state }
        withTimeout(5_000) { tv.observeChapterDownloadStates(episodes, show.title).first { it == wanted } }
    }

    @Test
    fun the_state_of_each_episode() {
        states()
        save(2)
        states(2 to ChapterDownloadUiState.Downloaded)

        val answer = streams.getCompleted()
        streams = CompletableDeferred()
        download()
        // Nothing here tells a snapshotFlow about later changes
        waitUntil { tv.episodeLoader.state != null }
        states(1 to ChapterDownloadUiState.Queued, 2 to ChapterDownloadUiState.Downloaded)
        streams.complete(answer)
        waitUntil { requests().isNotEmpty() && tv.episodeLoader.state == null }

        fun row(state: QueuedDownloadState, progress: Float?) =
            QueuedDownload("${drives.own}/Episodes/Lantern Road - Part 1", "Lantern Road - Part 1", state, progress)
        queue.value = listOf(row(QueuedDownloadState.Waiting, 0f))
        states(1 to ChapterDownloadUiState.Queued, 2 to ChapterDownloadUiState.Downloaded)
        queue.value = listOf(row(QueuedDownloadState.Running, .4f))
        states(1 to ChapterDownloadUiState.Downloading(.4f), 2 to ChapterDownloadUiState.Downloaded)
        queue.value = listOf(row(QueuedDownloadState.Running, null))
        states(1 to ChapterDownloadUiState.Downloading(-1f), 2 to ChapterDownloadUiState.Downloaded)
        queue.value = listOf(row(QueuedDownloadState.Failed, null))
        states(2 to ChapterDownloadUiState.Downloaded)
    }

    @Test
    fun cancelling_a_download() {
        // While the source is still asked
        val answer = streams.getCompleted()
        streams = CompletableDeferred()
        download()
        waitUntil { tv.episodeLoader.state != null }
        tv.cancelDownload(episodes[1], show)
        tv.cancelDownload(episodes[0], show)
        waitUntil { tv.episodeLoader.state == null }

        // In the queue
        streams = CompletableDeferred(answer)
        waitUntil {
            download()
            nextBanner().also { notifier.dismissAll() }.first == "Download started"
        }
        queue.value = listOf(
            QueuedDownload("${drives.own}/Episodes/Lantern Road - Part 1", "Lantern Road - Part 1", QueuedDownloadState.Waiting)
        )
        assertEquals(1, requests().size)
        tv.cancelDownload(episodes[0], show)
        waitUntil { requests().isEmpty() }
    }

    @Test
    fun playing_and_deleting_the_download_of_an_episode() {
        val file = save(1)
        val other = save(2)

        tv.playDownload(episodes[0], actions)
        waitUntil {
            shadowOf(Looper.getMainLooper()).idle()
            actions.backStack.lastOrNull() is VideoScreen
        }
        assertEquals(Uri.fromFile(file).toString(), (actions.backStack.last() as VideoScreen).showPath)
        assertEquals(0, asked.get())

        tv.deleteDownload(episodes[0])
        waitUntil { !file.exists() }
        assertEquals(true, other.exists())

        tv.playDownload(episodes[0], actions)
        assertEquals("The download isn't there anymore", nextBanner().first)
    }

    @Test
    fun playing_a_file_forgets_what_was_held() {
        val storage = streams.getCompleted().single()
        holder.hold(storage, episodes[0], show)
        val file = drives.write("Lantern Road - Part 1.mp4")
        val episode = SavedEpisode(file, "Lantern Road", "Part 1", null, 1, 1, "")

        tv.playSaved(episode, actions)

        assertNull(holder.storageModel)
        assertNull(holder.nowPlaying)
        assertNull(holder.showUrl)
        val first = actions.backStack.last() as VideoScreen
        assertEquals(episode.toVideoScreen(), first.copy(seedColor = null))
        assertEquals(0, asked.get())

        // An equal page could get the closed player of the one that still fades out
        actions.popBackStack()
        tv.playSaved(episode, actions)
        assertNotEquals(first, actions.backStack.last())
    }
}
