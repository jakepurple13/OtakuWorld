package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.helpfulutils.audioManager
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SpatialPlayerControlsTest {

    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            // The manifest of a library has none
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }).around(compose)

    @Test
    fun play_pauses_and_plays() {
        val player = FakePlayer(Player.STATE_READY, wantsToPlay = true)

        assertTrue(player.exo.playPause(inFullSpace = true))
        assertFalse(player.exo.playPause(inFullSpace = true))
        assertTrue(player.exo.playPause(inFullSpace = false))
        assertFalse(player.exo.playPause(inFullSpace = false))

        assertEquals(listOf("pause", "play", "pause", "play"), player.calls)
    }

    @Test
    fun only_full_space_pauses_while_buffering() {
        val player = FakePlayer(Player.STATE_BUFFERING, wantsToPlay = true)

        assertFalse(player.exo.playPause(inFullSpace = false))
        assertEquals(listOf("play"), player.calls)

        assertTrue(player.exo.playPause(inFullSpace = true))
        assertEquals(listOf("play", "pause"), player.calls)
    }

    @Test
    fun play_tries_again_after_an_error() {
        // A player that failed still wants to play
        val player = FakePlayer(Player.STATE_IDLE, wantsToPlay = true, failed = true)
        assertFalse(player.exo.isPlayingOrBuffering)

        assertFalse(player.exo.playPause(inFullSpace = true))

        assertEquals(listOf("prepare", "play"), player.calls)
    }

    @Test
    fun only_full_space_prepares_after_an_error() {
        val player = FakePlayer(Player.STATE_IDLE, wantsToPlay = true, failed = true)

        assertFalse(player.exo.playPause(inFullSpace = false))

        assertEquals(listOf("play"), player.calls)
    }

    @Test
    fun volume_is_the_music_streams_and_follows_it() {
        val audio = compose.activity.audioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        lateinit var volume: MusicVolume
        compose.setContent { volume = rememberMusicVolume() }

        compose.runOnIdle { volume.set(1f) }
        assertEquals(max, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(1f, volume.level)

        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        compose.activity.sendBroadcast(Intent(VolumeChanged))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0f, volume.level)
    }

    private class FakePlayer(var state: Int, var wantsToPlay: Boolean, val failed: Boolean = false) {
        val calls = mutableListOf<String>()

        val exo: ExoPlayer = proxy { method, _ ->
            when (method.name) {
                "isPlaying" -> wantsToPlay && state == Player.STATE_READY
                "getPlayWhenReady" -> wantsToPlay
                "getPlaybackState" -> state
                "getPlaybackSuppressionReason" -> Player.PLAYBACK_SUPPRESSION_REASON_NONE
                "getPlayerError" -> if (failed) PlaybackException("", null, PlaybackException.ERROR_CODE_UNSPECIFIED) else null
                "play", "pause", "prepare" -> {
                    calls += method.name
                    if (method.name != "prepare") wantsToPlay = method.name == "play"
                }
                else -> error(method.name)
            }
        }
    }
}
