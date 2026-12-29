package com.programmersbox.lnreader

import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnNovelItem
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnPluginRuntime
import com.programmersbox.lnreader.runtime.LnRuntime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class LnInstalledRuntimeTest {
    private val opened = mutableListOf<FakeRuntime>()
    private var chapter: suspend () -> String = { "text" }

    private inner class FakeRuntime : LnRuntime {
        var closes = 0
        var onClose: suspend () -> Unit = {}
        override suspend fun info(): LnPluginInfo = error("unused")
        override suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> = error("unused")
        override suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> = error("unused")
        override suspend fun parseNovel(path: String): LnNovel = error("unused")
        override suspend fun parsePage(path: String, page: String): List<LnChapter> = error("unused")
        override suspend fun parseChapter(path: String): String = chapter().also { check(closes == 0) }
        override suspend fun close() {
            closes++
            onClose()
        }
    }

    private fun TestScope.runtime() = LnInstalledRuntime("Foo", backgroundScope) { FakeRuntime().also { opened += it } }

    private val closes get() = opened.map { it.closes }

    @Test
    fun `a runtime closes after five idle minutes and opens again`() = runTest {
        val runtime = runtime()
        runtime.parseChapter("1")
        advanceTimeBy(5.minutes - 1.seconds)
        runCurrent()
        assertEquals(listOf(0), closes)
        // Each call starts the time again
        runtime.parseChapter("2")
        advanceTimeBy(5.minutes - 1.seconds)
        runCurrent()
        assertEquals(listOf(0), closes)
        advanceTimeBy(2.seconds)
        runCurrent()
        assertEquals(listOf(1), closes)
        assertEquals("text", runtime.parseChapter("3"))
        assertEquals(listOf(1, 0), closes)
    }

    @Test
    fun `a runtime does not close during a call`() = runTest {
        val runtime = runtime()
        val gate = CompletableDeferred<String>()
        val started = CompletableDeferred<Unit>()
        chapter = { started.complete(Unit); gate.await() }
        val slow = async { runtime.parseChapter("slow") }
        started.await()
        chapter = { "text" }
        // The end of another call must not start the time either
        runtime.parseChapter("quick")
        advanceTimeBy(20.minutes)
        runCurrent()
        assertEquals(listOf(0), closes)
        gate.complete("done")
        assertEquals("done", slow.await())
        advanceTimeBy(6.minutes)
        runCurrent()
        assertEquals(listOf(1), closes)
    }

    @Test
    fun `calls that fail or are cancelled count as ended`() = runTest {
        val runtime = runtime()
        chapter = { throw LnPluginException("no") }
        assertFailsWith<LnPluginException> { runtime.parseChapter("1") }
        val started = CompletableDeferred<Unit>()
        chapter = { started.complete(Unit); awaitCancellation() }
        val call = launch { runtime.parseChapter("2") }
        started.await()
        call.cancelAndJoin()
        advanceTimeBy(6.minutes)
        runCurrent()
        assertEquals(listOf(1), closes)
    }

    @Test
    fun `a call while the idle runtime closes gets a new one, and the old one still closes`() = runTest {
        val runtime = runtime()
        runtime.parseChapter("1")
        val gate = CompletableDeferred<Unit>()
        var closed = false
        opened.single().onClose = { gate.await(); closed = true }
        advanceTimeBy(6.minutes)
        runCurrent()
        assertEquals("text", runtime.parseChapter("2"))
        assertEquals(listOf(1, 0), closes)
        assertFalse(closed)
        gate.complete(Unit)
        runCurrent()
        assertTrue(closed)
    }

    @Test
    fun `a runtime is closed once, whatever closes it first`() = runTest {
        val runtime = runtime()
        runtime.parseChapter("1")
        runtime.restart()
        advanceTimeBy(6.minutes)
        runCurrent()
        assertEquals(listOf(1), closes)
        runtime.parseChapter("2")
        advanceTimeBy(6.minutes)
        runCurrent()
        runtime.restart()
        assertEquals(listOf(1, 1), closes)
        runtime.parseChapter("3")
        // The time from before a restart does not count for what is opened after it
        advanceTimeBy(4.minutes)
        runtime.restart()
        runtime.parseChapter("4")
        advanceTimeBy(4.minutes)
        runCurrent()
        assertEquals(listOf(1, 1, 1, 0), closes)
        runtime.close()
        advanceTimeBy(6.minutes)
        runCurrent()
        assertEquals(listOf(1, 1, 1, 1), closes)
        assertFailsWith<LnPluginException> { runtime.parseChapter("5") }
        assertEquals(4, opened.size)
    }

    @Test
    fun `what a plugin saved is there after its runtime was closed`() = runTest {
        val dir = Files.createTempDirectory("lnidle").toFile()
        try {
            val storage = LnFileStorage(File(dir, "storage.json"))
            val code = """
                const { storage } = require('@libs/storage');
                exports.default = { parseChapter: (path) => {
                    const before = storage.get('last');
                    storage.set('last', path);
                    return String(before);
                } };
            """.trimIndent()
            var count = 0
            val runtime = LnInstalledRuntime("Foo", backgroundScope) {
                count++
                LnPluginRuntime("foo", code, { error("No network") }, storage)
            }
            runtime.parseChapter("one")
            advanceTimeBy(6.minutes)
            runCurrent()
            assertEquals("one", runtime.parseChapter("two"))
            assertEquals(2, count)
            storage.flush()
            assertTrue("two" in LnFileStorage(File(dir, "storage.json")).get("last").orEmpty())
            runtime.close()
        } finally {
            dir.deleteRecursively()
        }
    }
}
