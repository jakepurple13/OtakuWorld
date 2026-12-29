package com.programmersbox.animeworldtv.player

import android.app.Application
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlayerStyleTest {

    // Without a style there are no bars
    @Test
    fun a_style_that_cannot_be_read_is_classic_until_it_can() = runTest {
        var reads = 0
        val stored = flow {
            if (reads++ == 0) throw IOException("No space left on device")
            emit(PlayerStyle.Floating)
        }
        assertEquals(listOf(PlayerStyle.Classic, PlayerStyle.Floating), stored.orClassic().take(2).toList())
    }

    @Test
    fun a_known_style_stays_when_it_cannot_be_read_later() = runTest {
        var reads = 0
        val stored = flow {
            if (reads++ == 0) {
                emit(PlayerStyle.Floating)
                throw IOException("No space left on device")
            }
            emit(PlayerStyle.Theater)
        }
        assertEquals(listOf(PlayerStyle.Floating, PlayerStyle.Theater), stored.orClassic().take(2).toList())
    }
}
