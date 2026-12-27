package com.programmersbox.animeworldtv.link

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.anime.shared.PlaybackStart
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.cast.CastTrack
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkPlayerState
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.player.TestPlayer
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import com.programmersbox.animeworldtv.player.buildExoPlayer
import com.programmersbox.animeworldtv.player.idleReadMarker
import com.programmersbox.animeworldtv.player.testContinueWatchingLog
import com.programmersbox.animeworldtv.player.testFavorites
import com.programmersbox.animeworldtv.player.testUpscaling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlayerRemoteTest {

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val holder = StorageHolder()
    private val remote = PlayerRemote(context)
    private val scope = MainScope()
    private val states = mutableListOf<LinkPlayerState?>()
    private val rows = LinkedBlockingQueue<ContinueWatching>()
    private val marked = CopyOnWriteArrayList<Unit>()
    private val stores = mutableListOf<ViewModelStore>()

    private val episodes = (1..2).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", Hoshi) }
    private val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "https://hoshi.example/cover.jpg", episodes, emptyList(), emptyList(), Hoshi)

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
        scope.launch { remote.state.collect { states += it } }
        idle()
        assertEquals(listOf<LinkPlayerState?>(null), states)
        states.clear()
    }

    @After
    fun tearDown() {
        stores.forEach { it.clear() }
        scope.cancel()
    }

    private fun idle(millis: Long = 0) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    private fun open(
        player: TestPlayer = TestPlayer(),
        start: PlaybackStart? = null,
        storage: KmpStorage = KmpStorage(link = "https://cdn.example/1.mp4"),
        buildPlayer: (RenderersFactory?) -> ExoPlayer = { player.asExoPlayer() },
    ): TvPlayerViewModel {
        holder.hold(storage, episodes[0], show)
        holder.start = start
        val viewModel = TvPlayerViewModel(
            videoScreen = episodeVideoScreen(storage, episodes[0], show, null),
            context = context,
            storageHolder = holder,
            subtitleSettings = InMemorySubtitleSettingsRepository(),
            downloadReadMarker = idleReadMarker(context) { marked += Unit },
            favoritesRepository = testFavorites(context),
            continueWatching = testContinueWatchingLog(context, rows::add),
            remote = remote,
            upscalingProbe = testUpscaling(),
            buildPlayer = buildPlayer,
        )
        stores += ViewModelStore().also { it.put("player", viewModel) }
        // What is read in the background. After that only the progress is left, which goes on until the player closes.
        waitUntil { viewModel.session.player != null && viewModel.viewModelScope.coroutineContext.job.children.count() == 1 }
        idle()
        return viewModel
    }

    /** For what comes back from other threads. Time stands still meanwhile. */
    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out" }
            Thread.sleep(1)
            idle()
        }
    }

    private fun control(action: LinkAction, positionMs: Long? = null, trackId: Long? = null, volume: Float? = null) {
        remote.control(Control(action, positionMs, trackId, volume))
        idle()
    }

    private fun saved() = context.streamPositions().getLong(episodes[0].url, -1)

    private fun text(label: String?, language: String? = null) =
        TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).setLabel(label).setLanguage(language).build())

    @Test
    fun state_once_a_second_and_on_change() {
        val player = TestPlayer()
        val viewModel = open(player)
        val first = states.last()!!
        assertEquals("Lantern Road" to "Part 1", first.showTitle to first.episodeName)
        assertEquals("https://hoshi.example/cover.jpg", first.posterUrl)
        assertEquals(Triple(true, 0L, 600_000L), Triple(first.playing, first.positionMs, first.durationMs))
        states.clear()

        repeat(20) {
            player.positionMs += 250
            idle(250)
        }
        assertEquals(5, states.size)
        assertEquals(listOf(1_000L, 1_000L, 1_000L, 1_000L), states.zipWithNext { a, b -> b!!.positionMs - a!!.positionMs })
        states.clear()

        viewModel.session.player!!.pause()
        idle()
        assertEquals(listOf(false), states.map { it!!.playing })
        states.clear()
        idle(10_000)
        assertEquals(emptyList<Any>(), states)

        player.cue = "Light the lantern."
        idle()
        assertEquals(listOf("Light the lantern."), states.map { it!!.currentCue })
        states.clear()

        viewModel.close()
        idle()
        assertEquals(listOf<LinkPlayerState?>(null), states)
    }

    // Karaoke subtitles change many times a second, and a phone that falls behind is disconnected
    @Test
    fun subtitles_that_change_all_the_time() {
        val player = TestPlayer()
        val viewModel = open(player)
        viewModel.session.player!!.pause()
        idle()
        states.clear()
        repeat(80) {
            player.cue = "Line $it"
            idle(25)
        }
        assertTrue("${states.size}", states.size in 6..11)
        idle(250)
        assertEquals("Line 79", states.last()!!.currentCue)

        // Anything else doesn't wait for them
        player.cue = "Another"
        idle()
        viewModel.session.player!!.play()
        idle()
        assertTrue(states.last()!!.playing)
        states.clear()
        idle(10_000)
        assertEquals(emptyList<Any>(), states)
    }

    @Test
    fun an_old_page_that_ends_late_leaves_the_new_one() {
        val old = open()
        val player = TestPlayer()
        val new = open(player)
        states.clear()

        old.close()
        idle()
        assertFalse(null in states)
        control(LinkAction.TogglePlay)
        assertFalse(player.isPlaying)

        new.close()
        idle()
        assertNull(states.last())
        // Nothing is open, and nothing happens
        LinkAction.entries.forEach { control(it, positionMs = 1, volume = .5f) }
    }

    @Test
    fun play_and_seek() {
        val player = TestPlayer()
        val viewModel = open(player)
        control(LinkAction.TogglePlay)
        assertFalse(player.isPlaying)
        control(LinkAction.TogglePlay)
        assertTrue(player.isPlaying)

        // A jump of the remote waits
        viewModel.pendingJump.targetMs = 5_000
        listOf(90_000L, -5L, Long.MIN_VALUE, 600_001L, Long.MAX_VALUE, null).forEach { control(LinkAction.SeekTo, positionMs = it) }
        assertEquals(listOf(90_000L, 0L, 0L, 600_000L, 600_000L), player.seeks)
        assertNull(viewModel.pendingJump.targetMs)
    }

    @Test
    fun no_seek_without_a_length_or_when_live() {
        listOf(TestPlayer(durationMs = C.TIME_UNSET), TestPlayer(seekable = false)).forEach {
            open(it)
            control(LinkAction.SeekTo, positionMs = 90_000)
            assertEquals(emptyList<Long>(), it.seeks)
        }
        open(TestPlayer(live = true))
        assertEquals(0L, states.last()!!.durationMs)
    }

    @Test
    fun subtitles() {
        val player = TestPlayer(groups = listOf(text("English"), text(null, "ja")))
        val storage = KmpStorage(link = "https://cdn.example/1.mp4", subtitles = listOf(KmpSubtitle("https://cdn.example/en.vtt", "English")))
        val viewModel = open(player, PlaybackStart(0, subtitle = 0, subtitleOrigin = "downloaded"), storage)

        val tracks = listOf(CastTrack(0, "English", null, "downloaded"), CastTrack(1, "Embedded (ja)", "ja", "stream"))
        assertEquals(tracks to 0L, states.last()!!.run { this.tracks to activeTrackId })
        assertEquals(0, viewModel.session.defaultSubtitle)

        control(LinkAction.SelectTrack, trackId = 1)
        assertEquals(1L, states.last()!!.activeTrackId)
        // Not one of them
        listOf(2L, -1L, Long.MAX_VALUE).forEach { control(LinkAction.SelectTrack, trackId = it) }
        assertEquals(1L, states.last()!!.activeTrackId)
        control(LinkAction.SelectTrack, trackId = null)
        assertNull(states.last()!!.activeTrackId)
        assertTrue(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
    }

    @Test
    fun volume() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val viewModel = open()
        viewModel.session.player!!.pause()
        idle()
        assertTrue(states.last()!!.canSetVolume)

        control(LinkAction.SetVolume, volume = 1f)
        assertEquals(1f, states.last()!!.volume)
        listOf(Float.NaN, Float.POSITIVE_INFINITY, null).forEach { control(LinkAction.SetVolume, volume = it) }
        assertEquals(max, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        control(LinkAction.SetVolume, volume = -3f)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_MUSIC))

        // By the TV's own remote
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        idle(1_000)
        assertEquals(1f, states.last()!!.volume)
    }

    @Test
    fun incognito_keeps_and_tells_nothing() {
        val start = PlaybackStart(90_000, incognito = true)
        val player = TestPlayer()
        val viewModel = open(player, start)
        assertEquals(listOf(90_000L), player.seeks)
        idle(600)
        player.positionMs = 114_000
        idle(600)
        player.positionMs = 560_000
        player.cue = "Light the lantern."
        idle(1_000)
        viewModel.session.player!!.pause()
        idle()
        viewModel.close()
        idle()

        assertEquals(-1L, saved())
        // For the same episode from another server
        assertEquals(560_000L, start.positionMs)
        states.filterNotNull().forEach {
            assertEquals(listOf(null, null, null, null), listOf(it.showTitle, it.episodeName, it.posterUrl, it.currentCue))
        }
        // Another episode writes both. They would come after those of the first.
        val next = TestPlayer()
        val nextViewModel = open(next)
        idle(600)
        listOf(14_000L, 560_000L).forEach {
            next.positionMs = it
            idle(600)
        }
        waitUntil { marked.isNotEmpty() && rows.isNotEmpty() }
        nextViewModel.close()
        assertEquals(1, marked.size)
        assertEquals(listOf(14_000L), rows.map { it.positionMs })
        assertEquals(560_000L, saved())
    }

    @Test
    fun a_position_past_the_end_starts_over() {
        val player = TestPlayer()
        open(player, PlaybackStart(600_000))
        assertEquals(0L, player.positionMs)

        val atItsEnd = TestPlayer()
        open(atItsEnd, PlaybackStart(599_000))
        assertEquals(599_000L, atItsEnd.positionMs)
    }

    // The phone serves its own files without TLS
    @Test
    fun a_file_on_the_phone_is_asked_for_over_http() {
        val requests = LinkedBlockingQueue<List<String>>()
        val phone = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val serving = thread {
            runCatching {
                while (true) phone.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    requests += generateSequence { reader.readLine()?.ifEmpty { null } }.toList()
                    socket.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
        }
        try {
            val storage = KmpStorage(link = "http://127.0.0.1:${phone.localPort}/f/token")
            storage.headers["X-Key"] = "7"
            val viewModel = open(start = PlaybackStart(0), storage = storage, buildPlayer = { buildExoPlayer(context, it) })
            waitUntil { requests.isNotEmpty() }

            val request = requests.first()
            assertEquals("GET /f/token HTTP/1.1", request.first())
            assertTrue("$request", request.any { it.equals("X-Key: 7", ignoreCase = true) })
            waitUntil {
                // It tries again after a while
                idle(1_000)
                viewModel.session.player!!.playerError != null
            }
        } finally {
            phone.close()
            serving.join()
        }
    }
}
