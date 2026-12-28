package com.programmersbox.animeworldtv.player

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.downloads.SavedEpisode
import com.programmersbox.animeworldtv.downloads.toVideoScreen
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext

@OptIn(ExperimentalCoroutinesApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvPlayerViewModelTest {

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val holder = StorageHolder()
    private val subtitles = InMemorySubtitleSettingsRepository()
    private val preferences = MutableSharedFlow<Preferences>(replay = 1)
    private val watched = Semaphore(0)
    private val rows = LinkedBlockingQueue<ContinueWatching>()
    private val stores = mutableListOf<ViewModelStore>()

    private val episodes = (1..2).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", Hoshi) }
    private val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "", episodes, emptyList(), emptyList(), Hoshi)

    @Before
    fun loadPreferences() {
        preferences.tryEmit(emptyPreferences())
        otakuDataStore = object : DataStore<Preferences> {
            override val data = preferences
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = error("unused")
        }
    }

    @After
    fun clear() = stores.forEach { it.clear() }

    /** Opens the player for an episode, as playOrCast does. Clearing the store closes it. */
    private inner class Opened(
        episode: KmpChapterModel = episodes[0],
        val storage: KmpStorage = KmpStorage(link = "https://cdn.example/${episode.name}.mp4"),
        val player: TestPlayer = TestPlayer(),
    ) {
        val store = ViewModelStore().also { stores += it }
        val viewModel: TvPlayerViewModel

        init {
            holder.hold(storage, episode, show)
            viewModel = TvPlayerViewModel(
                videoScreen = episodeVideoScreen(storage, episode, show, null),
                context = context,
                storageHolder = holder,
                subtitleSettings = subtitles,
                downloadReadMarker = idleReadMarker(context) { watched.release() },
                favoritesRepository = testFavorites(context),
                continueWatching = testContinueWatchingLog(context, onSave = rows::add),
                remote = PlayerRemote(context),
                upscalingProbe = testUpscaling(),
                buildPlayer = { player.asExoPlayer() },
            )
            store.put("player", viewModel)
            idle()
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun saved(episode: KmpChapterModel = episodes[0]) = context.streamPositions().getLong(episode.url, -1)

    private fun saveBefore(positionMs: Long) =
        context.streamPositions().edit().putLong(episodes[0].url, positionMs).commit()

    private fun ignoreSsl(ignore: Boolean) = preferences.tryEmit(preferencesOf(booleanPreferencesKey("ignore_ssl") to ignore))

    // region Shared code turns the checks of certificates off for the whole process

    /** Runs [test] with checks of its own, which it can tell from the ones that accept everything. */
    private fun withOwnChecks(test: (assertChecked: (Boolean) -> Unit) -> Unit) {
        val factory = HttpsURLConnection.getDefaultSSLSocketFactory()
        val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
        val ownFactory = SSLContext.getInstance("TLS").apply { init(null, null, null) }.socketFactory
        val ownVerifier = HostnameVerifier { _, _ -> false }
        HttpsURLConnection.setDefaultSSLSocketFactory(ownFactory)
        HttpsURLConnection.setDefaultHostnameVerifier(ownVerifier)
        try {
            test { checked ->
                assertEquals(checked, HttpsURLConnection.getDefaultSSLSocketFactory() === ownFactory)
                assertEquals(checked, HttpsURLConnection.getDefaultHostnameVerifier() === ownVerifier)
            }
        } finally {
            stores.forEach { it.clear() }
            HttpsURLConnection.setDefaultSSLSocketFactory(factory)
            HttpsURLConnection.setDefaultHostnameVerifier(verifier)
        }
    }

    @Test
    fun certificates_are_checked_again_after_the_episode() = withOwnChecks { assertChecked ->
        ignoreSsl(true)
        val a = Opened()
        assertChecked(false)
        a.viewModel.close()
        assertChecked(true)
        // Released again
        a.store.clear()
        assertChecked(true)
    }

    @Test
    fun the_next_episode_keeps_the_checks_off_when_the_old_one_is_released() = withOwnChecks { assertChecked ->
        ignoreSsl(true)
        val a = Opened(episodes[0])
        val b = Opened(episodes[1])
        a.viewModel.close()
        a.store.clear()
        assertChecked(false)
        b.store.clear()
        assertChecked(true)
    }

    @Test
    fun an_episode_that_checks_does_not_change_it_for_one_that_does_not() = withOwnChecks { assertChecked ->
        ignoreSsl(true)
        val a = Opened(episodes[0])
        ignoreSsl(false)
        val b = Opened(episodes[1])
        assertChecked(false)
        a.store.clear()
        assertChecked(true)
        b.store.clear()
        assertChecked(true)
    }

    // endregion

    @Test
    fun closing_the_old_player_keeps_the_new_episode() {
        val a = Opened(episodes[0])
        val b = Opened(episodes[1])

        a.store.clear()

        assertSame(b.storage, holder.storageModel)
        assertEquals(NowPlaying(show, episodes[1]), holder.nowPlaying)
        assertEquals(1, a.player.calls.count { it == "release" })
        assertEquals(0, b.player.calls.count { it == "release" })
    }

    @Test
    fun closing_the_old_server_keeps_the_new_one_of_the_same_episode() {
        val a = Opened()
        // Equal, as when the source answers with the same link again
        val b = Opened(storage = a.storage.copy())

        a.store.clear()

        assertSame(b.storage, holder.storageModel)
        assertEquals("Lantern Road", holder.showTitle)
    }

    @Test
    fun closing_the_old_page_keeps_the_new_one_when_the_source_reuses_its_answer() {
        val a = Opened()
        val b = Opened(storage = a.storage)

        a.store.clear()

        assertSame(b.storage, holder.storageModel)
        assertSame(b.viewModel.nowPlaying, holder.nowPlaying)
    }

    @Test
    fun a_player_that_is_ready_during_a_switch_loads_nothing_until_it_plays_again() {
        saveBefore(90_000)
        preferences.resetReplayCache()
        val a = Opened(player = TestPlayer().apply { changeTo(Player.STATE_IDLE) })

        a.viewModel.prepareToSwitch()
        preferences.tryEmit(emptyPreferences())
        idle()

        assertFalse("${a.player.calls}", "prepare" in a.player.calls)
        assertFalse(a.player.isPlaying)
        assertEquals(90_000L, saved())

        // The switch was cancelled
        Util.handlePlayButtonAction(a.viewModel.session.player!!)
        idle()
        assertTrue(a.player.isPlaying)
        assertEquals(90_000L, a.player.positionMs)
    }

    @Test
    fun closing_the_last_player_clears_the_holder() {
        val a = Opened()
        assertEquals(NowPlaying(show, episodes[0]), a.viewModel.nowPlaying)

        a.store.clear()

        assertNull(holder.storageModel)
        assertNull(holder.nowPlaying)
        assertNull(holder.showTitle)
        assertNull(holder.showUrl)
        assertNull(holder.posterUrl)
    }

    @Test
    fun prepareToSwitch_saves_the_position_first() {
        val a = Opened()
        a.player.positionMs = 90_000
        a.player.calls.clear()

        a.viewModel.prepareToSwitch()

        assertEquals(90_000L, saved())
        assertEquals(listOf("pause", "stop"), a.player.calls)
        // The next load reads it
        assertEquals(listOf(90_000L), Opened().player.seeks)
    }

    @Test
    fun closing_saves_and_then_releases_once() {
        val a = Opened()
        a.player.positionMs = 90_000
        var savedAtRelease = -1L
        a.player.onRelease = { savedAtRelease = saved() }

        a.viewModel.close()
        assertNull(a.viewModel.session.player)
        a.viewModel.close()
        a.store.clear()

        assertEquals(90_000L, savedAtRelease)
        assertEquals(1, a.player.calls.count { it == "release" })
    }

    @Test
    fun a_finished_episode_starts_from_the_beginning_next_time() {
        val a = Opened()
        a.player.positionMs = 600_000
        a.player.changeTo(Player.STATE_ENDED)

        a.viewModel.close()

        assertEquals(0L, saved())
        assertEquals(emptyList<Long>(), Opened().player.seeks)
    }

    @Test
    fun a_live_stream_has_no_position_to_come_back_to() {
        val a = Opened(player = TestPlayer(live = true))
        a.player.positionMs = 90_000

        a.viewModel.close()

        assertEquals(0L, saved())
    }

    /** Plays near the end for a while. */
    private fun isWatchedAt95Percent(player: TestPlayer): Boolean {
        val jobs = Opened(player = player).viewModel.viewModelScope.coroutineContext.job.children
        // What to mark is read in the background. After that only the progress is left, which goes on until the player closes.
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (jobs.count() > 1) {
            check(System.nanoTime() < deadline) { "Still busy: ${jobs.toList()}" }
            Thread.sleep(5)
            idle()
        }
        player.positionMs = 570_000
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        return watched.tryAcquire(500, TimeUnit.MILLISECONDS)
    }

    @Test
    fun closing_the_player_saves_where_to_continue() {
        val opened = Opened()
        opened.player.positionMs = 1_000
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        opened.player.positionMs = 14_000
        opened.store.clear()

        val row = rows.poll(5, TimeUnit.SECONDS)!!
        assertEquals(listOf(show.url, episodes[0].url), listOf(row.itemUrl, row.episodeUrl))
        assertEquals(14_000L to 600_000L, row.positionMs to row.durationMs)
    }

    @Test
    fun an_episode_that_is_left_at_its_end_starts_over() {
        val ways = mapOf<String, (Opened) -> Unit>(
            "Back" to { it.viewModel.close() },
            "Home" to { it.viewModel.pause() },
            "another episode" to { it.viewModel.prepareToSwitch() },
            "a load that was cancelled" to { it.viewModel.prepareToSwitch(); it.store.clear() },
        )
        ways.forEach { (way, leave) ->
            val opened = Opened()
            opened.player.positionMs = 569_999
            leave(opened)
            assertEquals(way, 569_999L, saved())

            opened.store.clear()
            val atItsEnd = Opened()
            atItsEnd.player.positionMs = 570_000
            leave(atItsEnd)
            assertEquals(way, 0L, saved())
            atItsEnd.store.clear()
        }
    }

    @Test
    fun an_episode_that_ended_before_a_cancelled_load_starts_over() {
        val opened = Opened()
        opened.player.positionMs = 600_000
        opened.player.changeTo(Player.STATE_ENDED)

        opened.viewModel.prepareToSwitch()
        assertEquals(Player.STATE_IDLE, opened.player.playbackState)
        opened.store.clear()

        assertEquals(0L, saved())
    }

    // The jump of a held key, which the player doesn't know yet
    @Test
    fun a_jump_to_the_end_that_waits_starts_the_episode_over() {
        val opened = Opened()
        opened.player.positionMs = 500_000
        opened.viewModel.pendingJump.targetMs = 599_000

        opened.viewModel.prepareToSwitch()
        opened.store.clear()

        assertEquals(0L, saved())
    }

    @Test
    fun an_episode_that_starts_over_still_reports_where_it_was() {
        // The other one is newer
        val opened = Opened(episodes[1])
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        opened.player.positionMs = 570_000

        opened.store.clear()

        assertEquals(0L, saved(episodes[1]))
        // From the beginning of the episode it would be this one
        assertEquals(episodes[0].url, rows.poll(5, TimeUnit.SECONDS)?.episodeUrl)
    }

    @Test
    fun another_server_goes_on_near_the_end_too() {
        val opened = Opened()
        opened.player.positionMs = 575_000

        opened.viewModel.prepareToSwitch(changesServer = true)
        assertEquals(575_000L, saved())
        // Home while it loads
        opened.viewModel.pause()
        assertEquals(575_000L, saved())
        // The new page is there
        opened.store.clear()
        assertEquals(575_000L, saved())
    }

    @Test
    fun another_server_after_the_end_starts_over() {
        val opened = Opened()
        opened.player.positionMs = 600_000
        opened.player.changeTo(Player.STATE_ENDED)

        opened.viewModel.prepareToSwitch(changesServer = true)
        opened.store.clear()

        assertEquals(0L, saved())
    }

    @Test
    fun an_episode_is_watched_near_its_end() = assertTrue(isWatchedAt95Percent(TestPlayer()))

    @Test
    fun a_live_stream_is_never_watched() = assertFalse(isWatchedAt95Percent(TestPlayer(live = true)))

    @Test
    fun pausing_saves_the_position() {
        val a = Opened()
        a.player.positionMs = 90_000

        a.viewModel.session.player!!.pause()
        idle()

        assertEquals(90_000L, saved())
    }

    @Test
    fun the_background_pauses_and_saves() {
        val a = Opened()
        a.player.positionMs = 90_000

        a.viewModel.pause()

        assertEquals(false, a.viewModel.session.player!!.playWhenReady)
        assertEquals(90_000L, saved())
        assertEquals(0, a.player.calls.count { it == "release" })
    }

    @Test
    fun a_player_that_is_ready_in_the_background_does_not_start() {
        preferences.resetReplayCache()
        val a = Opened()
        assertNull(a.viewModel.session.player)

        a.viewModel.pause()
        preferences.tryEmit(emptyPreferences())
        idle()

        assertEquals(false, a.viewModel.session.player!!.playWhenReady)
    }

    @Test
    fun closing_before_the_player_is_there_never_builds_it() {
        saveBefore(90_000)
        preferences.resetReplayCache()
        val a = Opened()

        a.viewModel.close()
        preferences.tryEmit(emptyPreferences())
        idle()

        assertEquals(emptyList<String>(), a.player.calls)
        assertEquals(90_000L, saved())
    }

    @Test
    fun starts_where_it_was_left() {
        saveBefore(90_000)

        val a = Opened()

        assertEquals(listOf(90_000L), a.player.seeks)
        assertEquals(true, a.viewModel.session.player!!.playWhenReady)
        assertTrue("prepare" in a.player.calls)
    }

    private val withSubtitles = KmpStorage(
        link = "https://cdn.example/1.mp4",
        subtitles = listOf("Spanish", "English").map { KmpSubtitle("https://cdn.example/$it.vtt", it) },
    )

    @Test
    fun the_default_subtitle_is_preferred() {
        val tracks = Opened(storage = withSubtitles).viewModel.session.player!!.trackSelectionParameters

        assertEquals(1, tracks.preferredTextLanguages.size)
        assertTrue(C.TRACK_TYPE_TEXT !in tracks.disabledTrackTypes)
    }

    @Test
    fun subtitles_stay_off_when_they_are_not_turned_on_by_default() {
        runBlocking { subtitles.update { it.copy(autoEnable = false) } }

        val tracks = Opened(storage = withSubtitles).viewModel.session.player!!.trackSelectionParameters

        assertTrue(C.TRACK_TYPE_TEXT in tracks.disabledTrackTypes)
    }

    @Test
    fun the_real_player_is_set_up_for_video() {
        val player = buildExoPlayer(context, null)

        assertEquals(C.AUDIO_CONTENT_TYPE_MOVIE, player.audioAttributes.contentType)
        assertEquals(C.USAGE_MEDIA, player.audioAttributes.usage)
        player.release()
    }

    @Test
    fun playing_a_file_forgets_the_last_stream() {
        holder.hold(KmpStorage(link = "https://cdn.example/1.mp4", quality = "1080p"), episodes[0], show)
        val file = File(context.filesDir, "Tea House - Part 7.mp4").apply { writeText("video") }
        val screen = SavedEpisode(file, "Tea House", "Part 7", null, 5, 0, "").toVideoScreen()

        holder.clear()
        val viewModel = TvPlayerViewModel(
            screen, context, holder, subtitles, idleReadMarker(context), testFavorites(context), testContinueWatchingLog(context),
            PlayerRemote(context), testUpscaling(),
            buildPlayer = { TestPlayer().asExoPlayer() },
        ).also { stores += ViewModelStore().apply { put("player", it) } }

        assertEquals("Tea House - Part 7", screen.showName)
        assertEquals(file, viewModel.session.localFile)
        assertTrue(viewModel.session.downloadOrStream)
        assertNull(viewModel.nowPlaying)
        assertNull(viewModel.server)
    }
}
