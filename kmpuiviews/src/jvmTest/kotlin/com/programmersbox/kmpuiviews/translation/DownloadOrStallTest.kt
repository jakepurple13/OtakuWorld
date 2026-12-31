package com.programmersbox.kmpuiviews.translation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadOrStallTest {

    private val pack = TranslatorPack("ja", "Japanese pack", bytes = 100)

    private fun packs(download: suspend (onBytes: (Long) -> Unit) -> Unit) = object : LanguagePacks {
        override suspend fun missing(source: String, target: String) = listOf(pack)
        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) = download(onBytes)
    }

    @Test
    fun `each report restarts the time limit`() = runTest {
        val seen = mutableListOf<Long>()
        val arrived = packs { onBytes -> repeat(3) { delay(2.minutes); onBytes(it * 50L) } }.downloadOrStall(pack) { seen += it }

        assertTrue(arrived)
        assertEquals(listOf(0L, 50L, 100L), seen)
    }

    @Test
    fun `a download that stalls is cancelled`() = runTest {
        var cancelled = false
        val arrived = packs { onBytes ->
            onBytes(10)
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }.downloadOrStall(pack) {}

        assertFalse(arrived)
        assertTrue(cancelled)
        assertEquals(PACK_STALL_TIMEOUT.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `a failed download throws its own error`() = runTest {
        val error = assertFailsWith<IllegalStateException> { packs { error("no route") }.downloadOrStall(pack) {} }
        assertEquals("no route", error.message)
    }
}
