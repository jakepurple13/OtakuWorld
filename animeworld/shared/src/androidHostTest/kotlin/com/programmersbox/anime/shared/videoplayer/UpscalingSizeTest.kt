package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.roundToIntSize
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.VideoFrameProcessor
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.videoplayer.upscaling.PlayerUpscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscaleChainEffect
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class UpscalingSizeTest {

    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            // The manifest of a library has none
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }

        override fun after() = scope.cancel()
    }).around(compose)

    private var window by mutableStateOf(IntSize(2400, 1080))
    private var ratio by mutableStateOf(16 / 9f)
    private var inFullSpace by mutableStateOf(false)
    private val modes = MutableStateFlow(Upscaling.Off)
    private var playWhenReady = true

    /** What every player was given, in order: "new 2400 x 1080" effects, or a "redraw" with the ones it has. */
    private val calls = mutableListOf<String>()
    private var built = 0
    private val applier = UpscalingApplier()
    private val holder = PlayerHolder(testSession(RuntimeEnvironment.getApplication(), scope)) { request ->
        built++
        fakePlayer().also {
            if (request.upscaling != Upscaling.Off) applier.apply(it, request.upscaling, request.outputSize, hdr = false, redrawIfPaused = false)
        }
    }

    private val spatialPlayer = object : SpatialPlayer {
        override fun pictureSize(videoAspectRatio: Float) = Size(2560f, 1440f).fitted(videoAspectRatio).roundToIntSize()

        @Composable
        override fun Content(state: SpatialPlayerState) = error("unused")

        @Composable
        override fun Menu(onDismiss: () -> Unit, content: @Composable () -> Unit) = error("unused")
    }

    @Test
    fun a_new_output_size_reinstalls_the_chain() {
        open(Upscaling.Fsr)
        assertEquals(listOf("new 2400 x 1080"), calls)

        compose.runOnIdle { inFullSpace = true }
        compose.waitForIdle()
        assertEquals("new 2560 x 1440", calls.last())

        compose.runOnIdle { ratio = 4 / 3f }
        compose.waitForIdle()
        assertEquals("new 1920 x 1440", calls.last())

        compose.runOnIdle { inFullSpace = false }
        compose.waitForIdle()
        assertEquals(listOf("new 2400 x 1080", "new 2560 x 1440", "new 1920 x 1440", "new 2400 x 1080"), calls)
    }

    @Test
    fun a_player_built_in_full_space_gets_the_surfaces_size() {
        inFullSpace = true
        // The bar for the controls
        window = IntSize(900, 220)

        open(Upscaling.Anime4k)

        assertEquals(listOf("new 2560 x 1440"), calls)
    }

    @Test
    fun the_windows_size_changes_nothing_in_full_space() {
        inFullSpace = true
        open(Upscaling.Fsr)

        compose.runOnIdle { window = IntSize(900, 220) }
        compose.waitForIdle()

        assertEquals(listOf("new 2560 x 1440"), calls)
    }

    @Test
    fun changing_space_never_rebuilds_the_player() {
        listOf(true, false).forEach { playing ->
            Upscaling.entries.forEach { mode ->
                playWhenReady = playing
                compose.runOnIdle {
                    holder.close()
                    built = 0
                    modes.value = mode
                    holder.open(request(mode))
                }
                if (built == 1 && !isShown) show()
                repeat(3) {
                    compose.runOnIdle { inFullSpace = !inFullSpace }
                    compose.waitForIdle()
                }
                assertEquals(1, built, "$mode, playing: $playing")
            }
        }
    }

    @Test
    fun a_paused_player_keeps_its_chain_when_the_space_changes() {
        playWhenReady = false
        open(Upscaling.Fsr)

        compose.runOnIdle { inFullSpace = true }
        compose.waitForIdle()

        assertEquals(listOf("new 2400 x 1080"), calls)
    }

    @Test
    fun a_mode_picked_in_full_space_shows_on_a_paused_picture() {
        playWhenReady = false
        open(Upscaling.Fsr)
        compose.runOnIdle { inFullSpace = true }
        compose.waitForIdle()

        modes.value = Upscaling.Anime4k
        compose.waitForIdle()

        assertEquals(listOf("new 2400 x 1080", "redraw"), calls)
        assertEquals(1, built)
    }

    @Test
    fun turning_it_on_in_full_space_rebuilds_the_player_for_the_surface() {
        inFullSpace = true
        open(Upscaling.Off)
        assertEquals(emptyList(), calls)

        modes.value = Upscaling.Fsr
        compose.waitForIdle()

        assertEquals(2, built)
        assertEquals(listOf("new 2560 x 1440"), calls)
    }

    private var isShown = false

    private fun outputSize() = upscalingOutputSize(spatialPlayer.takeIf { inFullSpace }, window) { ratio }

    private fun request(mode: Upscaling) =
        PlayerRequest(proxy { method, _ -> error(method.name) }, 0, playWhenReady, mode, outputSize())

    private fun open(mode: Upscaling) {
        modes.value = mode
        holder.open(request(mode))
        show()
    }

    private fun show() {
        isShown = true
        compose.setContent {
            val player = holder.player ?: return@setContent
            PlayerUpscaling(player, holder, applier, { modes }, UpscalingSupport.Full, outputSize(), hdr = false, ::request)
        }
        compose.waitForIdle()
    }

    private fun fakePlayer(): ExoPlayer {
        lateinit var player: ExoPlayer
        player = proxy { method, args ->
            when (method.name) {
                "getPlayWhenReady" -> playWhenReady
                "getPlaybackState" -> Player.STATE_READY
                "getCurrentPosition", "getDuration" -> 0L
                "getTrackSelectionParameters" -> TrackSelectionParameters.DEFAULT
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "isCurrentMediaItemLive" -> false
                "setVideoEffects" -> calls += if (args.first() === VideoFrameProcessor.REDRAW) "redraw" else {
                    val chain = (args.first() as List<*>).single() as UpscaleChainEffect
                    "new ${chain.screenW} x ${chain.screenH}"
                }
                "equals" -> args.first() === player
                "hashCode" -> System.identityHashCode(player)
                "addListener", "removeListener", "release", "setTrackSelectionParameters", "setPlaybackParameters" -> Unit
                else -> error(method.name)
            }
        }
        return player
    }
}
