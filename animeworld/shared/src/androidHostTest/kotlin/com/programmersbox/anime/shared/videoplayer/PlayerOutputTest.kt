package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.SurfaceHolder
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlayerOutputTest {

    private val context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val built = mutableListOf<FakePlayer>()
    private val holder = PlayerHolder(testSession(context, scope)) { FakePlayer().also(built::add).player }
    private val output = holder.output
    private val player get() = built.last()

    private val first = Surface(SurfaceTexture(1))
    private val second = Surface(SurfaceTexture(2))
    private val pixels = IntSize(2560, 1440)

    @AfterTest
    fun tearDown() = scope.cancel()

    @Test
    fun a_new_surface_replaces_the_old_one() {
        open()
        output.show(first, pixels)
        output.show(second, IntSize(1920, 1440))

        assertSame(second, player.surface)
        assertEquals(IntSize(1920, 1440), player.pixels)
    }

    @Test
    fun clearing_an_old_surface_keeps_the_new_one() {
        open()
        output.show(first, pixels)
        output.show(second, pixels)

        output.clear(first)
        assertSame(second, player.surface)
        holder.rebuild(request(Upscaling.Off))
        assertSame(second, player.surface)

        output.clear(second)
        assertNull(player.surface)
    }

    @Test
    fun a_surface_that_comes_before_the_player_waits_for_it() {
        output.show(first, pixels)

        open()

        assertSame(first, player.surface)
        assertEquals(pixels, player.pixels)
    }

    @Test
    fun a_rebuilt_player_gets_the_current_surface() {
        open()
        output.show(first, pixels)
        output.show(second, pixels)

        holder.rebuild(request(Upscaling.Fsr))

        assertEquals(2, built.size)
        assertSame(second, player.surface)

        output.clear(second)
        holder.rebuild(request(Upscaling.Off))
        assertNull(player.surface)
    }

    @Test
    fun new_pixels_resize_the_same_surface() {
        open()
        output.show(first, pixels)

        output.show(first, IntSize(1920, 1440))

        assertEquals(IntSize(1920, 1440), player.pixels)
        assertEquals(1, player.surfacesSet)
    }

    @Test
    fun a_paused_player_shows_its_frame_on_a_new_surface() {
        open()
        player.positionMs = 5_000

        output.show(first, pixels)
        // The same surface with other pixels keeps its frame
        output.show(first, IntSize(1920, 1440))

        assertEquals(listOf(5_001L), player.seeks)
    }

    @Test
    fun a_paused_player_shows_its_frame_back_in_the_window() {
        open()
        player.positionMs = 5_000
        output.show(first, pixels)
        output.clear(first)
        assertEquals(1, player.seeks.size)

        player.windowShowsPicture()
        assertEquals(listOf(5_001L, 5_002L), player.seeks)

        // Only for the move: from here on the window is like a phone's
        player.windowShowsPicture()
        assertEquals(2, player.seeks.size)
    }

    @Test
    fun a_playing_player_is_left_alone() {
        open()
        player.playWhenReady = true
        output.show(first, pixels)
        output.clear(first)
        player.windowShowsPicture()

        assertEquals(emptyList(), player.seeks)
    }

    @Test
    fun a_paused_player_with_upscaling_shows_its_frame_the_same_way() {
        open(Upscaling.Fsr)
        player.positionMs = 5_000
        output.show(first, pixels)
        output.clear(first)
        player.windowShowsPicture()

        assertEquals(listOf(5_001L, 5_002L), player.seeks)
    }

    @Test
    fun a_player_paused_at_the_very_end_shows_its_last_frame_on_both_moves() {
        Upscaling.entries.forEach { upscaling ->
            open(upscaling)
            // Nothing is left to decode from here on, so only a seek back brings a picture
            player.positionMs = player.durationMs

            output.show(first, pixels)
            output.clear(first)
            player.windowShowsPicture()

            assertEquals(2, player.seeks.size, "$upscaling")
            assertTrue(player.seeks.all { it in player.durationMs - 3..<player.durationMs }, "$upscaling: ${player.seeks}")
            holder.close()
        }
    }

    @Test
    fun many_surfaces_leave_one_listener() {
        open()
        val before = player.listeners.size
        repeat(3) {
            output.show(first, pixels)
            output.show(second, pixels)
        }

        assertEquals(before + 1, player.listeners.size)
        output.clear(second)
        player.windowShowsPicture()
        assertEquals(before, player.listeners.size)
    }

    @Test
    fun the_shape_comes_from_the_selected_video_track() {
        assertEquals(16 / 9f, tracks(video(1280, 720)).videoAspectRatio())
        assertEquals(4 / 3f, tracks(video(720, 480, pixelRatio = 8 / 9f)).videoAspectRatio()!!, 0.001f)
        assertEquals(9 / 16f, tracks(video(1280, 720, rotation = 90)).videoAspectRatio())
        // Some streams don't say
        assertNull(tracks(video(Format.NO_VALUE, Format.NO_VALUE)).videoAspectRatio())
        assertNull(tracks(video(1280, 720), selected = false).videoAspectRatio())
        assertNull(Tracks.EMPTY.videoAspectRatio())
    }

    @Test
    fun the_picture_fits_inside_its_box() {
        val box = Size(1200f, 675f)
        assertEquals(box, box.fitted(16 / 9f))
        assertEquals(Size(900f, 675f), box.fitted(4 / 3f))
        assertEquals(Size(1200f, 600f), box.fitted(2f))
    }

    private fun open(upscaling: Upscaling = Upscaling.Off) = holder.open(request(upscaling))

    private fun request(upscaling: Upscaling) =
        PlayerRequest(proxy { method, _ -> error(method.name) }, 0, playWhenReady = false, upscaling, IntSize(900, 220))

    private fun video(width: Int, height: Int, pixelRatio: Float = 1f, rotation: Int = 0) = Format.Builder()
        .setSampleMimeType("video/avc").setWidth(width).setHeight(height)
        .setPixelWidthHeightRatio(pixelRatio).setRotationDegrees(rotation).build()

    private fun tracks(format: Format, selected: Boolean = true) =
        Tracks(listOf(Tracks.Group(TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selected))))

    /** Remembers where its picture goes. */
    private class FakePlayer {
        var playWhenReady = false
        var positionMs = 0L
        val durationMs = 60_000L
        var surface: Surface? = null
        var pixels: IntSize? = null
        var surfacesSet = 0
        val seeks = mutableListOf<Long>()
        val listeners = mutableListOf<Player.Listener>()

        private val callback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = resized(width, height)
        }

        val player: ExoPlayer = proxy { method, args ->
            when (method.name) {
                "getPlayWhenReady" -> playWhenReady
                "getPlaybackState" -> Player.STATE_READY
                "getCurrentPosition" -> positionMs
                "getDuration" -> durationMs
                "isCurrentMediaItemLive" -> false
                "getTrackSelectionParameters" -> TrackSelectionParameters.DEFAULT
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "seekTo" -> {
                    positionMs = args.first() as Long
                    seeks += positionMs
                }
                "setVideoSurfaceHolder" -> {
                    val holder = args.first() as SurfaceHolder
                    surface = holder.surface
                    surfacesSet++
                    holder.addCallback(callback)
                    resized(holder.surfaceFrame.width(), holder.surfaceFrame.height())
                }
                "clearVideoSurface" -> if (args.first() === surface) {
                    surface = null
                    resized(0, 0)
                }
                "addListener" -> listeners += args.first() as Player.Listener
                "removeListener" -> listeners -= args.first() as Player.Listener
                "equals" -> args.first() === self()
                "release", "setTrackSelectionParameters", "setPlaybackParameters" -> Unit
                else -> error(method.name)
            }
        }

        private fun self() = player

        fun windowShowsPicture() {
            resized(0, 0)
            resized(1024, 720)
        }

        private fun resized(width: Int, height: Int) {
            pixels = IntSize(width, height)
            listeners.toList().forEach { it.onSurfaceSizeChanged(width, height) }
        }
    }
}
