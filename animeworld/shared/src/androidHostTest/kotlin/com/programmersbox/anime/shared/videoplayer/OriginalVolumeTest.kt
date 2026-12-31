package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.Context
import android.media.AudioManager
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OriginalVolumeTest {
    private val audio = RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var level: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(value) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)

    private val first = OriginalVolume(audio)
    private val next = OriginalVolume(audio)

    @AfterTest
    fun tearDown() = listOf(first, next).forEach(OriginalVolume::leave)

    @Test
    fun a_player_gives_back_the_volume_it_found() {
        level = 3
        first.enter()
        level = 9
        first.leave()
        assertEquals(3, level)

        level = 5
        next.enter()
        level = 1
        next.leave()
        assertEquals(5, level)
    }

    @Test
    fun the_next_player_keeps_the_volume_and_gives_back_the_first_one() {
        level = 3
        first.enter()
        level = 9
        // The last one stops first, and is still on its way out when the next one enters
        first.stop(appIsAway = false)
        next.enter()
        first.leave()
        assertEquals(9, level)

        next.leave()
        assertEquals(3, level)
    }

    @Test
    fun it_is_given_back_while_the_app_is_away() {
        level = 3
        first.enter()
        level = 9
        first.stop(appIsAway = true)
        assertEquals(3, level)
    }

    @Test
    fun a_recreated_activity_enters_again_without_leaving() {
        level = 3
        first.enter()
        level = 9
        first.enter()
        first.leave()
        assertEquals(3, level)
    }
}
