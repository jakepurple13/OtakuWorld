package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.Player
import androidx.media3.common.VideoFrameProcessor
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class UpscalingApplierTest {

    private var playWhenReady = true
    private val listeners = mutableListOf<Player.Listener>()

    /** What the player was given, in order: "new" effects, or a "redraw" with the ones it has. */
    private val calls = mutableListOf<String>()

    private val player: ExoPlayer = proxy { method, args ->
        when (method.name) {
            "getPlayWhenReady" -> playWhenReady
            "getPlaybackState" -> Player.STATE_READY
            "addListener" -> listeners += args.first() as Player.Listener
            "removeListener" -> listeners -= args.first() as Player.Listener
            "setVideoEffects" -> calls += if (args.first() === VideoFrameProcessor.REDRAW) "redraw" else "new"
            // There is only one
            "equals" -> true
            else -> error(method.name)
        }
    }

    private val applier = UpscalingApplier()

    private fun playWhenReady(value: Boolean) {
        playWhenReady = value
        listeners.toList().forEach { it.onPlayWhenReadyChanged(value, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) }
    }

    @Test
    fun a_new_size_while_playing_applies_at_once() {
        applier.apply(player, Upscaling.Fsr, IntSize(2400, 1080), hdr = false)
        applier.apply(player, Upscaling.Fsr, IntSize(1080, 2400), hdr = false)

        assertEquals(listOf("new", "new"), calls)
    }

    @Test
    fun a_paused_player_gets_only_the_last_size_once_it_plays() {
        applier.apply(player, Upscaling.Fsr, IntSize(2400, 1080), hdr = false)
        playWhenReady(false)

        applier.apply(player, Upscaling.Fsr, IntSize(1080, 2400), hdr = false)
        applier.apply(player, Upscaling.Fsr, IntSize(2300, 1080), hdr = false)
        assertEquals(listOf("new"), calls)

        playWhenReady(true)
        playWhenReady(false)
        playWhenReady(true)
        assertEquals(listOf("new", "new"), calls)
    }

    @Test
    fun a_paused_player_back_at_its_size_keeps_its_effects() {
        applier.apply(player, Upscaling.Fsr, IntSize(2400, 1080), hdr = false)
        playWhenReady(false)
        applier.apply(player, Upscaling.Fsr, IntSize(1080, 2400), hdr = false)
        applier.apply(player, Upscaling.Fsr, IntSize(2400, 1080), hdr = false)

        playWhenReady(true)

        assertEquals(listOf("new"), calls)
    }

    @Test
    fun a_new_mode_shows_on_a_paused_player_that_waits_for_its_size() {
        applier.apply(player, Upscaling.Fsr, IntSize(2400, 1080), hdr = false)
        playWhenReady(false)
        applier.apply(player, Upscaling.Fsr, IntSize(1080, 2400), hdr = false)

        applier.apply(player, Upscaling.Off, IntSize(1080, 2400), hdr = false)

        assertEquals(listOf("new", "redraw"), calls)
    }
}
