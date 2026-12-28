package com.programmersbox.sharedcomponents.qrcode

import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ShowFailureTest {
    private val host = SnackbarHostState()

    @Test
    fun aFailureIsShownInsteadOfThrown() = runTest {
        val job = launch { host.showFailure("Couldn't save the image") { error("Disk is full") } }
        runCurrent()
        assertEquals("Couldn't save the image", host.currentSnackbarData?.visuals?.message)
        job.cancel()
    }

    @Test
    fun successShowsNothing() = runTest {
        var ran = false
        host.showFailure("Couldn't save the image") { ran = true }
        assertTrue(ran)
        assertNull(host.currentSnackbarData)
    }

    @Test
    fun cancellingIsNotAFailure() = runTest {
        val job = launch { host.showFailure("Couldn't save the image") { throw CancellationException() } }
        job.join()
        assertTrue(job.isCancelled)
        assertNull(host.currentSnackbarData)
    }
}
