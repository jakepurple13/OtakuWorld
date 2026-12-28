package com.programmersbox.animeworldtv.settings

import android.app.Application
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.currentTime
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
class StoredSettingTest {

    @Test
    fun reading_again_waits_longer_each_time_until_it_works() = runTest {
        val times = mutableListOf<Long>()
        val stored = flow {
            times += currentTime
            // Works once, after eight that failed
            if (times.size == 9) emit(1)
            if (times.size == 11) emit(2)
            throw IOException("No space left on device")
        }
        assertEquals(2, stored.readAgain().first { it == 2 })
        assertEquals(listOf(2L, 4, 8, 16, 32, 60, 60, 60, 2, 4).map { it * 1_000 }, times.zipWithNext { a, b -> b - a })
    }
}
