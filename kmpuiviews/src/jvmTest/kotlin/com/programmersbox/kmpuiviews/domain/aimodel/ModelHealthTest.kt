package com.programmersbox.kmpuiviews.domain.aimodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModelHealthTest {
    private val dir = createTempDirectory("model-health").toFile()
    private val marker = File(dir, "attempt.json")
    private var clock = 1_000L
    private var lastPid = 100
    private val asked = mutableListOf<Pair<Int, Long>>()

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** A new process: its own pid, and [exit] as the reason the one before it ended. */
    private fun start(
        exit: ExitKind = ExitKind.Crash,
        versionCode: Long = 1,
        pid: Int = ++lastPid,
        dir: File = this.dir,
    ) = ModelHealthStore(
        dir = dir,
        exits = { p, since -> exit.also { asked += p to since } },
        versionCode = versionCode,
        pid = pid,
        now = { clock++ },
    )

    /** Runs one process that dies between begin and end. */
    private suspend fun dieDuring(id: AiModelId, mode: RunMode, stage: Stage, newFile: Boolean = false) {
        val store = start(ExitKind.Other)
        store.settle()
        store.begin(id, mode, stage, newFile)
    }

    private fun ModelHealthStore.of(id: AiModelId) = changes.value[id] ?: startingHealth(id)

    @Test
    fun `no marker changes nothing`() = runBlocking {
        val store = start()
        assertEquals(emptyList(), store.settle())
        assertEquals(emptyMap(), store.changes.value)
        assertFalse(store.waitsForTap.value)
    }

    @Test
    fun `models start in fast mode only when their spec says so`() {
        assertEquals(
            mapOf(
                AiModelId.Nano to RunMode.Slow,
                AiModelId.Qwen3 to RunMode.Fast,
                AiModelId.Qwen3Light to RunMode.Slow,
                AiModelId.Own to RunMode.Slow,
            ),
            AiModelId.entries.associateWith { startingHealth(it).mode },
        )
    }

    @Test
    fun `crash in the check after a download`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Check)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.CheckCrashed(AiModelId.Qwen3)), store.settle())
        assertEquals(Health(mode = RunMode.Slow, checkCrashed = true), store.of(AiModelId.Qwen3))
        assertTrue(store.waitsForTap.value)
    }

    @Test
    fun `crash in the slower check turns it off and still counts as a crashed check`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Slow, Stage.Check)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3, null)), store.settle())
        assertEquals(Health(mode = RunMode.Slow, checkCrashed = true, turnedOff = true), store.of(AiModelId.Qwen3))
    }

    @Test
    fun `crash in fast mode while in use`() = runBlocking {
        start().passed(AiModelId.Qwen3, RunMode.Fast)
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), store.settle())
        assertEquals(Health(checked = true, mode = RunMode.Slow), store.of(AiModelId.Qwen3))
        assertTrue(store.waitsForTap.value)
    }

    @Test
    fun `crash while trying fast mode again goes back to slower mode`() = runBlocking {
        val first = start()
        first.passed(AiModelId.Qwen3, RunMode.Slow)
        first.tryFastAgain(AiModelId.Qwen3)
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Check)

        val store = start()
        // It already works in slower mode, so there is nothing left to test
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), store.settle())
        assertEquals(Health(checked = true, mode = RunMode.Slow, checkCrashed = true), store.of(AiModelId.Qwen3))
    }

    @Test
    fun `crash in slower mode turns it off`() = runBlocking {
        start().passed(AiModelId.Qwen3, RunMode.Slow)
        dieDuring(AiModelId.Qwen3, RunMode.Slow, Stage.Use)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3, null)), store.settle())
        assertEquals(Health(checked = true, mode = RunMode.Slow, turnedOff = true), store.of(AiModelId.Qwen3))
        assertTrue(store.waitsForTap.value)
    }

    @Test
    fun `Light starts in slower mode, so its first crash turns it off`() = runBlocking {
        dieDuring(AiModelId.Qwen3Light, startingHealth(AiModelId.Qwen3Light).mode, Stage.Use)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3Light, null)), store.settle())
        assertTrue(store.of(AiModelId.Qwen3Light).turnedOff)
    }

    @Test
    fun `crash while checking an imported file keeps the old one`() = runBlocking {
        start().passed(AiModelId.Own, RunMode.Slow)
        dieDuring(AiModelId.Own, RunMode.Slow, Stage.Check, newFile = true)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.OwnFileCrashed), store.settle())
        assertEquals(Health(checked = true, mode = RunMode.Slow), store.of(AiModelId.Own))
        assertTrue(store.waitsForTap.value)
    }

    @Test
    fun `own file that crashes trying fast mode again goes back to slower mode`() = runBlocking {
        val first = start()
        first.passed(AiModelId.Own, RunMode.Slow)
        first.tryFastAgain(AiModelId.Own)
        dieDuring(AiModelId.Own, RunMode.Fast, Stage.Check)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Own)), store.settle())
        assertEquals(Health(checked = true, mode = RunMode.Slow, checkCrashed = true), store.of(AiModelId.Own))
    }

    @Test
    fun `turned off own file that crashes again stays turned off`() = runBlocking {
        start().passed(AiModelId.Own, RunMode.Slow)
        dieDuring(AiModelId.Own, RunMode.Slow, Stage.Use)
        val turnedOff = start()
        turnedOff.settle()
        assertTrue(turnedOff.of(AiModelId.Own).turnedOff)
        turnedOff.begin(AiModelId.Own, RunMode.Slow, Stage.Check)

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Own, null)), store.settle())
        assertTrue(store.of(AiModelId.Own).turnedOff)
    }

    @Test
    fun `swipe away is never a crash`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)

        val store = start(ExitKind.Other)
        assertEquals(emptyList(), store.settle())
        assertEquals(startingHealth(AiModelId.Qwen3), store.of(AiModelId.Qwen3))
        assertFalse(store.waitsForTap.value)
        assertFalse(marker.exists())
    }

    @Test
    fun `no exit reason counts as a crash`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)

        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), start(ExitKind.Unknown).settle())
    }

    @Test
    fun `the exit reason is asked for the process and time in the marker`() = runBlocking {
        clock = 5_000
        start(pid = 42).begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        start(pid = 43).settle()
        assertEquals(listOf(42 to 5_000L), asked)
    }

    @Test
    fun `second low memory kill suggests Light once`() = runBlocking {
        val seen = List(4) {
            dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
            val store = start(ExitKind.LowMemory)
            store.settle().also {
                assertEquals(startingHealth(AiModelId.Qwen3), store.of(AiModelId.Qwen3))
                assertFalse(store.waitsForTap.value)
            }
        }
        assertEquals(listOf(emptyList(), listOf<AiNotice>(AiNotice.TryLight), emptyList(), emptyList()), seen)
    }

    @Test
    fun `low memory kill of Light suggests nothing`() = runBlocking {
        repeat(3) {
            dieDuring(AiModelId.Qwen3Light, RunMode.Slow, Stage.Use)
            assertEquals(emptyList(), start(ExitKind.LowMemory).settle())
        }
    }

    @Test
    fun `low memory kill in a check is remembered without blame`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Check)
        val store = start(ExitKind.LowMemory)
        assertEquals(emptyList(), store.settle())
        assertEquals(Health(mode = RunMode.Fast, checkStopped = true), store.of(AiModelId.Qwen3))
        assertFalse(store.waitsForTap.value)
        assertTrue(start().also { it.settle() }.of(AiModelId.Qwen3).checkStopped)
    }

    @Test
    fun `a new check, a pass and forgetting clear a stopped check`() = runBlocking {
        suspend fun stopped(): ModelHealthStore {
            dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Check)
            return start(ExitKind.LowMemory).also {
                it.settle()
                assertTrue(it.of(AiModelId.Qwen3).checkStopped)
            }
        }
        stopped().run {
            begin(AiModelId.Qwen3, RunMode.Fast, Stage.Check)
            assertFalse(of(AiModelId.Qwen3).checkStopped)
            end()
        }
        // Also for the next process
        assertFalse(start().also { it.settle() }.of(AiModelId.Qwen3).checkStopped)
        stopped().run {
            passed(AiModelId.Qwen3, RunMode.Fast)
            assertFalse(of(AiModelId.Qwen3).checkStopped)
        }
        stopped().run {
            forget(AiModelId.Qwen3)
            assertFalse(of(AiModelId.Qwen3).checkStopped)
        }
    }

    @Test
    fun `low memory kill while checking an import says nothing about the current own file`() = runBlocking {
        start().passed(AiModelId.Own, RunMode.Slow)
        dieDuring(AiModelId.Own, RunMode.Slow, Stage.Check, newFile = true)
        val store = start(ExitKind.LowMemory)
        store.settle()
        assertEquals(Health(checked = true, mode = RunMode.Slow), store.of(AiModelId.Own))
    }

    @Test
    fun `app update clears turned off`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Slow, Stage.Use)
        start(versionCode = 1).settle()
        val same = start(versionCode = 1)
        same.settle()
        assertTrue(same.of(AiModelId.Qwen3).turnedOff)

        start(versionCode = 2).settle()
        val later = start(versionCode = 2)
        later.settle()
        assertEquals(Health(mode = RunMode.Slow), later.of(AiModelId.Qwen3))
    }

    @Test
    fun `wait for a tap survives the process that found the crash`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        start().settle()

        // A background worker found it and ended. This is the user opening the app.
        val opened = start()
        opened.settle()
        assertTrue(opened.waitsForTap.value)

        opened.userStarted()
        assertFalse(opened.waitsForTap.value)
        val later = start()
        later.settle()
        assertFalse(later.waitsForTap.value)
    }

    @Test
    fun `app update ends the wait for a tap`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        start().settle()
        val updated = start(versionCode = 2)
        updated.settle()
        assertFalse(updated.waitsForTap.value)
    }

    @Test
    fun `settling twice reports once`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val store = start()
        assertEquals(1, store.settle().size)
        assertEquals(emptyList(), store.settle())
        assertEquals(emptyList(), start().settle())
        assertTrue(store.waitsForTap.value)
    }

    @Test
    fun `killed before the marker is deleted, the next start repeats the same result`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val bytes = marker.readBytes()
        val expected = start().run { settle() to changes.value }
        // Put the marker back, as if the process ended between saving the health and deleting it
        marker.writeBytes(bytes)

        // The exit reason may be gone by now, or be another one
        val again = start(ExitKind.Other)
        assertEquals(expected, again.settle() to again.changes.value)
        assertTrue(again.waitsForTap.value)
        assertFalse(marker.exists())
    }

    @Test
    fun `killed before the marker is deleted, a low memory kill counts once`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val bytes = marker.readBytes()
        assertEquals(emptyList(), start(ExitKind.LowMemory).settle())
        marker.writeBytes(bytes)
        assertEquals(emptyList(), start(ExitKind.LowMemory).settle())

        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        assertEquals(listOf<AiNotice>(AiNotice.TryLight), start(ExitKind.LowMemory).settle())
    }

    @Test
    fun `an answer already running in this process is not a crash`() = runBlocking {
        val store = start()
        store.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        assertEquals(emptyList(), store.settle())
        assertFalse(store.waitsForTap.value)

        // Its marker still protects it
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), start().settle())
    }

    @Test
    fun `a crash still counts when the next process gets the same pid`() = runBlocking {
        start(pid = 42).begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)

        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), start(pid = 42).settle())
    }

    @Test
    fun `falling back to slower mode blames slower mode`() = runBlocking {
        val first = start()
        first.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        first.useSlowMode(AiModelId.Qwen3)
        first.begin(AiModelId.Qwen3, RunMode.Slow, Stage.Use)

        assertEquals(listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3, null)), start().settle())
    }

    @Test
    fun `broken health file starts fresh`() = runBlocking {
        File(dir, "health.json").writeText("{ not json")
        val store = start()
        assertEquals(emptyList(), store.settle())
        assertEquals(emptyMap(), store.changes.value)

        store.passed(AiModelId.Qwen3, RunMode.Fast)
        val next = start()
        next.settle()
        assertEquals(Health(checked = true, mode = RunMode.Fast), next.of(AiModelId.Qwen3))
    }

    @Test
    fun `half written marker is not a crash`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        marker.writeText(marker.readText().dropLast(5))

        val store = start()
        assertEquals(emptyList(), store.settle())
        assertEquals(startingHealth(AiModelId.Qwen3), store.of(AiModelId.Qwen3))
        assertFalse(marker.exists())
    }

    @Test
    fun `finished answer leaves no marker`() = runBlocking {
        val store = start()
        store.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        assertTrue(marker.exists())
        store.end()
        assertFalse(marker.exists())
        assertEquals(emptyList(), start().settle())
    }

    @Test
    fun `Nano never gets a marker`() {
        start().begin(AiModelId.Nano, RunMode.Slow, Stage.Use)
        assertFalse(marker.exists())
    }

    @Test
    fun `passing, trying fast again and forgetting are remembered`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Slow, Stage.Check)
        start().settle()

        suspend fun after(change: suspend ModelHealthStore.() -> Unit): Map<AiModelId, Health> {
            start().change()
            return start().run { settle(); changes.value }
        }
        assertEquals(
            mapOf(AiModelId.Qwen3 to Health(checked = true, mode = RunMode.Slow)),
            after { passed(AiModelId.Qwen3, RunMode.Slow) },
        )
        assertEquals(
            mapOf(AiModelId.Qwen3 to Health(checked = true, mode = RunMode.Fast)),
            after { tryFastAgain(AiModelId.Qwen3) },
        )
        assertEquals(
            mapOf(AiModelId.Qwen3 to Health(checked = true, mode = RunMode.Slow)),
            after { useSlowMode(AiModelId.Qwen3) },
        )
        assertEquals(emptyMap(), after { forget(AiModelId.Qwen3) })
    }

    @Test
    fun `crash just before an app update still waits for a tap`() = runBlocking {
        start().passed(AiModelId.Qwen3, RunMode.Fast)
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        assertTrue(start(versionCode = 2).run { settle(); waitsForTap.value })
        assertTrue(start(versionCode = 2).run { settle(); waitsForTap.value })
    }

    @Test
    fun `a folder that can't be written never throws`() = runBlocking {
        val blocked = File(dir, "blocked").apply { writeText("a file, not a folder") }
        val store = start(dir = blocked)
        assertEquals(emptyList(), store.settle())
        store.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        store.end()
        store.useSlowMode(AiModelId.Qwen3)
        assertEquals(RunMode.Slow, store.of(AiModelId.Qwen3).mode)
    }

    @Test
    fun `a marker that can't be written leaves no older one behind`() = runBlocking {
        val store = start()
        store.begin(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        marker.setWritable(false)
        store.begin(AiModelId.Qwen3, RunMode.Slow, Stage.Use)

        // The fast attempt is over, so it must not be blamed
        assertEquals(emptyList(), start().settle())
    }

    @Test
    fun `health that can't be saved keeps the marker for the next start`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        // A folder in the way makes the move fail
        val blocker = File(dir, "health.json/x").apply { parentFile.mkdirs(); writeText("x") }

        val store = start()
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), store.settle())
        assertEquals(RunMode.Slow, store.of(AiModelId.Qwen3).mode)
        assertTrue(marker.exists())

        // Already reported in this process
        store.userStarted()
        assertEquals(emptyList(), store.settle())
        assertFalse(store.waitsForTap.value)
        assertTrue(marker.exists())

        blocker.parentFile.deleteRecursively()
        val next = start()
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), next.settle())
        assertFalse(marker.exists())
    }

    @Test
    fun `notices are stored before the marker goes`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val stored = mutableListOf<AiNotice>()
        val store = start()
        val returned = store.settle {
            assertTrue(marker.exists())
            assertTrue(store.waitsForTap.value)
            stored += it
        }
        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), stored)
        assertEquals<List<AiNotice>>(stored, returned)
        assertFalse(marker.exists())

        store.settle { error("nothing to store") }
        Unit
    }

    @Test
    fun `cancelling settle does not lose the notices`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val stored = mutableListOf<AiNotice>()
        val storing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            start().settle {
                storing.complete(Unit)
                release.await()
                stored += it
            }
        }
        withTimeout(5_000) { storing.await() }
        job.cancel()
        release.complete(Unit)
        job.join()

        assertEquals(listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3)), stored)
        assertFalse(marker.exists())
    }

    @Test
    fun `notices that can't be stored come back at the next start`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val expected = listOf<AiNotice>(AiNotice.NowSlower(AiModelId.Qwen3))
        assertEquals(expected, start().settle { throw IOException("disk full") })

        val stored = mutableListOf<AiNotice>()
        val next = start()
        next.settle { stored += it }
        assertEquals(expected, stored)
        assertFalse(next.of(AiModelId.Qwen3).turnedOff)
    }

    @Test
    fun `an answer that starts while notices are stored keeps its marker`() = runBlocking {
        dieDuring(AiModelId.Qwen3, RunMode.Fast, Stage.Use)
        val store = start()
        store.settle { store.begin(AiModelId.Qwen3, RunMode.Slow, Stage.Use) }

        assertEquals(listOf<AiNotice>(AiNotice.TurnedOff(AiModelId.Qwen3, null)), start().settle())
    }

    @Test
    fun `changes from several threads are all kept`() = runBlocking {
        val store = start()
        val ids = listOf(AiModelId.Qwen3, AiModelId.Qwen3Light, AiModelId.Own)
        ids.map { id ->
            thread {
                repeat(20) {
                    store.begin(id, RunMode.Slow, Stage.Use)
                    runBlocking { store.passed(id, RunMode.Slow) }
                    store.end()
                }
            }
        }.forEach { it.join() }

        val next = start()
        assertEquals(emptyList(), next.settle())
        assertEquals(ids.associateWith { Health(checked = true, mode = RunMode.Slow) }, next.changes.value)
    }
}
