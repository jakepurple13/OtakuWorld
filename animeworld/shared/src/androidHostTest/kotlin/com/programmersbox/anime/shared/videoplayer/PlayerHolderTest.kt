package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.Context
import androidx.compose.ui.unit.IntSize
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlayerHolderTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val session = session()
    private val built = mutableListOf<ExoPlayer>()

    private val holder = PlayerHolder(session) { request ->
        assertTrue(built.all { it.isReleased }, "The old decoder must be free before the new player starts")
        buildExoPlayer(context, session, request, UpscalingApplier()).also(built::add)
    }

    @AfterTest
    fun tearDown() {
        built.forEach(ExoPlayer::release)
        scope.cancel()
    }

    @Test
    fun opening_twice_keeps_one_player() {
        val player = holder.open(request(startPositionMs = 5_000))

        assertSame(player, holder.open(request(startPositionMs = 9_000)))

        assertEquals(1, built.size)
        assertSame(player, holder.player)
        assertSame(player, session.player)
        assertEquals(5_000, player.currentPosition)
    }

    @Test
    fun a_rebuild_keeps_position_tracks_speed_and_play_state() {
        val old = holder.open(request(startPositionMs = 5_000, playWhenReady = true))
        old.seekTo(42_000)
        old.pause()
        old.setPlaybackSpeed(1.5f)
        val tracks = old.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setPreferredAudioLanguage("ja")
            .build()
        old.trackSelectionParameters = tracks

        val new = holder.rebuild(request(startPositionMs = 5_000, playWhenReady = true))

        assertNotSame(old, new)
        assertSame(new, holder.player)
        assertEquals(42_000, new.currentPosition)
        assertFalse(new.playWhenReady)
        assertEquals(1.5f, new.playbackParameters.speed)
        assertEquals(tracks, new.trackSelectionParameters)
    }

    @Test
    fun a_rebuild_releases_the_old_player_first_and_drops_its_listeners() {
        val errors = mutableListOf<PlaybackException>()
        val players = mutableListOf<ExoPlayer>()
        val holder = PlayerHolder(session) { request ->
            assertTrue(players.all { it.isReleased }, "The old decoder must be free before the new player starts")
            playerWithFailingRelease(buildExoPlayer(context, session, request, UpscalingApplier()).also(built::add)).also(players::add)
        }
        holder.open(request())
        holder.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                errors += error
            }
        })

        holder.rebuild(request())

        assertEquals(2, players.size)
        assertEquals(listOf(true, false), players.map { it.isReleased })

        // The new player starts without them too: whoever listens does so again for each player
        holder.close()
        assertEquals(emptyList(), errors)
    }

    @Test
    fun only_a_mode_other_than_off_needs_the_pipeline() {
        val holder = PlayerHolder(session) { request ->
            ExoPlayer.Builder(context).build().also(built::add).also { it.seekTo(request.startPositionMs) }
        }
        holder.open(request(upscaling = Upscaling.Off))
        assertFalse(holder.hasUpscalingPipeline)

        holder.rebuild(request(upscaling = Upscaling.Fsr))
        assertTrue(holder.hasUpscalingPipeline)

        holder.close()
        holder.open(request(upscaling = Upscaling.Off))
        assertFalse(holder.hasUpscalingPipeline)
    }

    @Test
    fun closing_saves_the_position() {
        val player = holder.open(request(startPositionMs = 42_000))

        holder.close()

        assertEquals(42_000, session.loadPosition())
        assertTrue(player.isReleased)
        assertNull(holder.player)
        assertNull(session.player)
    }

    @Test
    fun closing_an_episode_that_ended_saves_its_start() {
        session.savePosition(42_000)
        // A player with nothing to play is at its end at once
        val holder = PlayerHolder(session) { request ->
            ExoPlayer.Builder(context).build().also(built::add).apply {
                prepare()
                seekTo(request.startPositionMs)
            }
        }
        val player = holder.open(request(startPositionMs = 60_000))
        assertEquals(Player.STATE_ENDED, player.playbackState)
        assertEquals(60_000, player.currentPosition)

        holder.close()

        assertEquals(0, session.loadPosition())
    }

    @Test
    fun closing_twice_saves_once() {
        holder.open(request(startPositionMs = 42_000))
        holder.close()
        session.savePosition(7_000)

        holder.close()

        assertEquals(7_000, session.loadPosition())
    }

    @Test
    fun saving_the_position_keeps_the_player() {
        val player = holder.open(request(startPositionMs = 42_000))

        holder.savePosition()

        assertEquals(42_000, session.loadPosition())
        assertSame(player, holder.player)
        assertFalse(player.isReleased)
    }

    @Test
    fun a_closed_player_can_be_opened_again() {
        val first = holder.open(request())
        holder.close()

        val second = holder.open(request())

        assertNotSame(first, second)
        assertSame(second, holder.player)
        assertFalse(second.isReleased)
    }

    private fun request(startPositionMs: Long = 0, playWhenReady: Boolean = false, upscaling: Upscaling = Upscaling.Off) = PlayerRequest(
        // Nothing loads: the looper of a test stands still
        source = context.getMediaSource("https://videos.example/1.mp4".toUri(), false, DefaultBandwidthMeter.Builder(context).build(), emptyMap()),
        startPositionMs = startPositionMs,
        playWhenReady = playWhenReady,
        upscaling = upscaling,
        outputSize = IntSize(2400, 1080),
    )

    /** [player], but its release takes too long, which Media3 reports to the listeners that it still has. */
    private fun playerWithFailingRelease(player: ExoPlayer): ExoPlayer {
        val listeners = mutableListOf<Player.Listener>()
        return proxy { method, args ->
            when (method.name) {
                "addListener" -> listeners += args.first() as Player.Listener
                "removeListener" -> listeners -= args.first() as Player.Listener
                "release" -> listeners.toList().forEach {
                    it.onPlayerError(PlaybackException("Player release timed out.", null, PlaybackException.ERROR_CODE_TIMEOUT))
                }
            }
            try {
                method.invoke(player, *args)
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    private fun session(): PlaybackSession {
        val itemDao = proxy<ItemDao> { method, _ -> error(method.name) }
        val favorites = FavoritesRepository(
            itemDao, SystemAlerter(itemDao, context, context.packageName), proxy<AuthManager> { method, _ -> error(method.name) }, SourceRepository(),
        )
        val settings = object : DataStore<Settings> {
            override val data = flowOf(Settings())
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
        }
        return PlaybackSession(
            videoScreen = VideoScreen("https://videos.example/1.mp4", "Part 1", false, "", episodeUrl = "https://site.example/show/1"),
            context = context,
            storage = null,
            subtitleSettings = InMemorySubtitleSettingsRepository(),
            downloadReadMarker = DownloadReadMarker(favorites, NewSettingsHandling(settings)),
            scope = scope,
            nowPlaying = null,
            continueWatching = ContinueWatchingLog(proxy<HistoryDao> { method, _ -> error(method.name) }, favorites),
        )
    }

    private inline fun <reified T : Any> proxy(crossinline answer: (method: Method, args: Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method, args.orEmpty())
        } as T
}
