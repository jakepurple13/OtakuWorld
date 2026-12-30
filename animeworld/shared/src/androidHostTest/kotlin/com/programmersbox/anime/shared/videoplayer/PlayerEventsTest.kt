package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.Analytics
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlayerEventsTest {

    private val calls = mutableListOf<String>()
    private val viewModels = ViewModelStore()
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            // The manifest of a library has none
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
            startKoin {
                modules(module {
                    single<InAppNotifier> { recording("notifier") }
                    single<Analytics> { recording("analytics") }
                    // For the battery
                    single { testSettings() }
                })
            }
        }

        override fun after() {
            stopKoin()
            viewModels.clear()
        }
    }).around(compose)

    private var staysOnError by mutableStateOf(false)
    private val player = FakePlayer()

    @Test
    fun an_error_closes_the_player() {
        val viewModel = open()

        compose.runOnIdle { player.fails("Source error") }

        assertEquals(listOf("analytics log", "notifier error", "nav popBackStack"), calls)
        assertNull(viewModel.playbackError)
    }

    @Test
    fun in_full_space_an_error_stays_until_play_tries_again() {
        staysOnError = true
        val viewModel = open()

        compose.runOnIdle { player.fails("Source error") }
        assertEquals("Playback failed: Source error", viewModel.playbackError)
        assertEquals(listOf("analytics log"), calls)

        compose.runOnIdle { viewModel.playPause(inFullSpace = true) }
        assertNull(viewModel.playbackError)
    }

    @Test
    fun an_error_closes_the_player_again_after_full_space() {
        staysOnError = true
        open()
        compose.runOnIdle { staysOnError = false }

        compose.runOnIdle { player.fails("Source error") }

        assertEquals(listOf("analytics log", "notifier error", "nav popBackStack"), calls)
    }

    @Test
    fun a_rebuilt_player_keeps_the_shape_of_the_picture_until_it_knows_its_own() {
        val viewModel = open()
        compose.runOnIdle { player.finds(videoTracks(640, 480)) }
        assertEquals(4 / 3f, viewModel.videoAspectRatio)

        val rebuilt = FakePlayer()
        compose.runOnIdle { viewModel.session.player = rebuilt.exo }
        compose.waitForIdle()
        assertEquals(4 / 3f, viewModel.videoAspectRatio)
        compose.runOnIdle { rebuilt.finds(Tracks.EMPTY) }
        assertEquals(4 / 3f, viewModel.videoAspectRatio)

        compose.runOnIdle { rebuilt.finds(videoTracks(1280, 720)) }
        assertEquals(16 / 9f, viewModel.videoAspectRatio)
    }

    @Test
    fun a_rebuilt_player_keeps_the_shape_that_only_the_picture_told() {
        val viewModel = open()
        compose.runOnIdle {
            player.finds(videoTracks(Format.NO_VALUE, Format.NO_VALUE))
            player.shows(VideoSize(640, 480))
        }
        assertEquals(4 / 3f, viewModel.videoAspectRatio)

        val rebuilt = FakePlayer()
        compose.runOnIdle { viewModel.session.player = rebuilt.exo }
        compose.waitForIdle()
        assertEquals(4 / 3f, viewModel.videoAspectRatio)
        // With upscaling, the picture never tells its size
        compose.runOnIdle { rebuilt.finds(videoTracks(Format.NO_VALUE, Format.NO_VALUE)) }
        assertEquals(4 / 3f, viewModel.videoAspectRatio)

        val again = FakePlayer()
        compose.runOnIdle { viewModel.session.player = again.exo }
        compose.waitForIdle()
        assertEquals(4 / 3f, viewModel.videoAspectRatio)
        compose.runOnIdle { again.shows(VideoSize(1280, 720)) }
        assertEquals(16 / 9f, viewModel.videoAspectRatio)
    }

    private fun videoTracks(width: Int, height: Int) = Tracks(
        listOf(
            Tracks.Group(
                TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(width).setHeight(height).build()),
                false,
                intArrayOf(C.FORMAT_HANDLED),
                booleanArrayOf(true),
            )
        )
    )

    private fun open(): VideoViewModel {
        val context = compose.activity.applicationContext
        val viewModel = VideoViewModel(
            VideoScreen("/videos/1.mp4", "Part 1", downloadOrStream = true, referer = ""),
            context, StorageHolder(), InMemorySubtitleSettingsRepository(), testReadMarker(context), testContinueWatching(context),
        )
        viewModels.put("player", viewModel)
        viewModel.session.player = player.exo
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides recording<NavigationActions>("nav")) {
                viewModel.exoPlayer?.let { PlayerEvents(viewModel, it, staysOnError) {} }
            }
        }
        return viewModel
    }

    private class FakePlayer {
        private val listeners = mutableListOf<Player.Listener>()
        private var error: ExoPlaybackException? = null

        val exo: ExoPlayer = proxy { method, args ->
            when (method.name) {
                "addListener" -> listeners += args.first() as Player.Listener
                "removeListener" -> listeners -= args.first() as Player.Listener
                "getPlayerError" -> error
                "prepare" -> show(null)
                "getCurrentTracks" -> Tracks.EMPTY
                "getVideoSize" -> VideoSize.UNKNOWN
                "getPlayWhenReady" -> true
                "getPlaybackState" -> Player.STATE_IDLE
                "getCurrentPosition", "getDuration" -> 0L
                "isCurrentMediaItemLive" -> false
                "play", "release" -> Unit
                "equals" -> args.first() === self()
                else -> error(method.name)
            }
        }

        private fun self() = exo

        fun finds(tracks: Tracks) = listeners.toList().forEach { it.onTracksChanged(tracks) }

        fun shows(size: VideoSize) = listeners.toList().forEach { it.onVideoSizeChanged(size) }

        fun fails(message: String) = show(ExoPlaybackException.createForSource(IOException(message), PlaybackException.ERROR_CODE_IO_UNSPECIFIED))

        private fun show(error: ExoPlaybackException?) {
            this.error = error
            listeners.toList().forEach {
                it.onPlayerErrorChanged(error)
                if (error != null) it.onPlayerError(error)
            }
        }
    }

    private inline fun <reified T : Any> recording(name: String): T = proxy { method, _ ->
        // Kotlin adds a hash for the id that some return
        calls += "$name ${method.name.substringBefore('-')}"
        if (method.returnType == Long::class.java) 0L else null
    }
}
