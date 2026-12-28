package com.programmersbox.kmpuiviews.domain.aimodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds

class LocalModelRunnerTest {
    private val a = File("a")
    private val b = File("b")
    private val runtime = FakeRuntime()

    /** A runner in an app that is on screen. */
    private fun TestScope.runner() = LocalModelRunner(runtime, backgroundScope).apply { setBackground(false) }

    private fun LocalModelRunner.ask(file: File = a, fast: Boolean = false, onSlowFallback: suspend () -> Unit = {}) =
        generate(file, fast, "system", "user", onLoad = { if (fast && !it) onSlowFallback() })

    @Test
    fun `second answer within 60 seconds reuses the session`() = runTest {
        val runner = runner()
        assertEquals(listOf("Hel", "lo"), runner.ask().toList())
        delay(59.seconds)
        assertEquals(listOf("Hel", "lo"), runner.ask().toList())
        // The timer starts over with the second answer
        delay(59.seconds)
        assertEquals(listOf("open a"), runtime.events)
    }

    @Test
    fun `session closes 60 seconds after the last answer`() = runTest {
        runner().ask().toList()
        delay(59.seconds)
        assertEquals(listOf("open a"), runtime.events)
        delay(2.seconds)
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `an answer longer than the idle time keeps its session`() = runTest {
        val runner = runner()
        runner.ask().toList()
        delay(59.seconds)
        runtime.reply = { _, _ -> flow { emit("Hel"); delay(90.seconds); emit("lo") } }
        assertEquals(listOf("Hel", "lo"), runner.ask().toList())
        assertEquals(listOf("open a"), runtime.events)
    }

    @Test
    fun `a different file closes the old session first`() = runTest {
        val runner = runner()
        runner.ask(a).toList()
        runner.ask(b).toList()
        assertEquals(listOf("open a", "close a", "open b"), runtime.events)
    }

    @Test
    fun `fast mode that fails to open falls back once and reports it`() = runTest {
        var reports = 0
        runtime.onOpen = { _, fast -> if (fast) throw IOException("no OpenCL") }
        val reply = runner().ask(fast = true) {
            reports++
            // A crash marker for slower mode has to be on disk before it loads
            assertEquals(listOf("open a fast"), runtime.events)
        }.toList()
        assertEquals(listOf("Hel", "lo"), reply)
        assertEquals(listOf("open a fast", "open a"), runtime.events)
        assertEquals(1, reports)
    }

    @Test
    fun `fast mode that fails on the first answer falls back`() = runTest {
        var reports = 0
        runtime.reply = { _, fast -> if (fast) flow { throw IOException("OpenCL") } else flowOf("ok") }
        assertEquals(listOf("ok"), runner().ask(fast = true) { reports++ }.toList())
        assertEquals(listOf("open a fast", "close a fast", "open a"), runtime.events)
        assertEquals(1, reports)
    }

    @Test
    fun `fast mode that worked before is not given up on a later failure`() = runTest {
        var reports = 0
        val runner = runner()
        runner.ask(fast = true).toList()
        runtime.reply = { _, _ -> flow { throw IOException("prompt too long") } }
        assertFailsWith<IOException> { runner.ask(fast = true) { reports++ }.toList() }
        assertEquals(0, reports)
        assertEquals(listOf("open a fast", "close a fast"), runtime.events)
    }

    @Test
    fun `slower mode that fails is not retried`() = runTest {
        runtime.onOpen = { _, _ -> throw IOException("bad file") }
        assertFailsWith<IOException> { runner().ask(fast = false).toList() }
        assertEquals(listOf("open a"), runtime.events)
    }

    @Test
    fun `failure after some text is not retried`() = runTest {
        val shown = mutableListOf<String>()
        runtime.reply = { _, _ -> flow { emit("Hel"); throw IOException("lost") } }
        assertFailsWith<IOException> {
            runner().ask(fast = true) { error("must not fall back") }.collect { shown += it }
        }
        assertEquals(listOf("Hel"), shown)
        assertEquals(listOf("open a fast", "close a fast"), runtime.events)
    }

    @Test
    fun `cancelling an answer closes the session exactly once`() = runTest {
        runtime.reply = { _, _ -> flow { emit("Hel"); awaitCancellation() } }
        val job = launch { runner().ask(fast = true) { error("must not fall back") }.collect {} }
        runCurrent()
        job.cancel()
        job.join()
        assertEquals(listOf("open a fast", "close a fast"), runtime.events)
        delay(120.seconds)
        assertEquals(listOf("open a fast", "close a fast"), runtime.events)
    }

    @Test
    fun `a collector that stops early unloads too`() = runTest {
        assertEquals("Hel", runner().ask().first())
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `cancelling while loading does not fall back`() = runTest {
        // Loading can also end in an ordinary error once its caller is gone
        runtime.onOpen = { _, _ ->
            try {
                awaitCancellation()
            } catch (_: CancellationException) {
                throw IOException("interrupted")
            }
        }
        val job = launch { runner().ask(fast = true) { error("must not fall back") }.collect {} }
        runCurrent()
        job.cancel()
        job.join()
        assertEquals(listOf("open a fast"), runtime.events)
    }

    @Test
    fun `cancelling a waiting answer leaves the running one alone`() = runTest {
        val gate = CompletableDeferred<Unit>()
        runtime.reply = { _, _ -> flow { gate.await(); emit("ok") } }
        val runner = runner()
        val running = launch { runner.ask().toList() }
        runCurrent()
        val waiting = launch { runner.ask(b).toList() }
        runCurrent()
        waiting.cancel()
        waiting.join()
        gate.complete(Unit)
        running.join()
        assertEquals(listOf("open a"), runtime.events)
    }

    @Test
    fun `going to the background unloads when idle`() = runTest {
        val runner = runner()
        runner.ask().toList()
        runner.setBackground(true)
        delay(1.seconds)
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `going to the background waits for the running answer`() = runTest {
        val gate = CompletableDeferred<Unit>()
        runtime.reply = { _, _ -> flow { emit("Hel"); gate.await(); emit("lo") } }
        val runner = runner()
        val reply = mutableListOf<String>()
        val job = launch { runner.ask().collect { reply += it } }
        runCurrent()
        runner.setBackground(true)
        delay(1.seconds)
        assertEquals(listOf("open a"), runtime.events)
        gate.complete(Unit)
        job.join()
        assertEquals(listOf("Hel", "lo"), reply)
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `coming back during the answer keeps the session`() = runTest {
        val gate = CompletableDeferred<Unit>()
        runtime.reply = { _, _ -> flow { gate.await(); emit("ok") } }
        val runner = runner()
        val job = launch { runner.ask().toList() }
        runCurrent()
        runner.setBackground(true)
        runCurrent()
        runner.setBackground(false)
        gate.complete(Unit)
        job.join()
        delay(1.seconds)
        assertEquals(listOf("open a"), runtime.events)
    }

    @Test
    fun `an answer started in the background unloads when it ends`() = runTest {
        val runner = runner()
        runner.setBackground(true)
        runner.ask().toList()
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `a runner that was never told anything unloads right after its answer`() = runTest {
        val runner = LocalModelRunner(runtime, backgroundScope)
        assertEquals(listOf("Hel", "lo"), runner.ask().toList())
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `unload waits for the running answer`() = runTest {
        val gate = CompletableDeferred<Unit>()
        runtime.reply = { _, _ -> flow { gate.await(); emit("ok") } }
        val runner = runner()
        val job = launch { runner.ask().toList() }
        runCurrent()
        val unload = launch { runner.unload() }
        runCurrent()
        assertEquals(listOf("open a"), runtime.events)
        gate.complete(Unit)
        job.join()
        unload.join()
        assertEquals(listOf("open a", "close a"), runtime.events)
    }

    @Test
    fun `check always loads the file and leaves nothing open`() = runTest {
        val runner = runner()
        runner.ask().toList()
        // A replaced file has the same path, so the open session says nothing about it
        runner.check(a, fast = false)
        assertEquals(listOf("open a", "close a", "open a", "close a"), runtime.events)
    }

    @Test
    fun `check fails without trying slower mode`() = runTest {
        runtime.reply = { _, _ -> flow { throw IOException("OpenCL") } }
        assertFailsWith<IOException> { runner().check(a, fast = true) }
        assertEquals(listOf("open a fast", "close a fast"), runtime.events)
    }

    @Test
    fun `each load is announced and a loaded session is not`() = runTest {
        val seen = mutableListOf<String>()
        runtime.onOpen = { _, fast -> if (fast) throw IOException("no OpenCL") }
        val runner = runner()
        fun answer(fast: Boolean) =
            runner.generate(a, fast, "s", "u", onLoad = { seen += "load $it" }, onSettled = { seen += "settled $it" })
        answer(fast = true).toList()
        answer(fast = false).toList()
        assertEquals(listOf("load true", "load false", "settled true", "settled true"), seen)
    }

    @Test
    fun `failed answer settles after the model is unloaded`() = runTest {
        var before: List<String>? = null
        runtime.reply = { _, _ -> flow { throw IOException("lost") } }
        assertFailsWith<IOException> {
            runner().generate(a, false, "s", "u", onSettled = { answered ->
                assertEquals(false, answered)
                before = runtime.events.toList()
            }).toList()
        }
        assertEquals(listOf("open a", "close a"), before)
    }

    @Test
    fun `reply without text is not an answer`() = runTest {
        val seen = mutableListOf<Boolean>()
        val runner = runner()
        listOf(flowOf(), flowOf("", " \n"), flowOf(" ", "ok")).forEach { reply ->
            runtime.reply = { _, _ -> reply }
            runner.generate(a, false, "s", "u", onSettled = { seen += it }).toList()
        }
        assertEquals(listOf(false, false, true), seen)
    }

    @Test
    fun `replacing a file drops its session and holds back the next answer`() = runTest {
        val runner = runner()
        runner.ask().toList()
        val gate = CompletableDeferred<Unit>()
        val replacing = launch { runner.whileUnloaded { gate.await() } }
        delay(1.seconds)
        val next = launch { runner.ask().toList() }
        delay(1.seconds)
        assertEquals(listOf("open a", "close a"), runtime.events)
        gate.complete(Unit)
        replacing.join()
        next.join()
        assertEquals(listOf("open a", "close a", "open a"), runtime.events)
    }

    @Test
    fun `a check runs when and as often as it is let`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val runner = LocalModelRunner(runtime, backgroundScope, aroundCheck = { check ->
            gate.await()
            check()
            check()
        })
        val checking = launch { runner.check(a, fast = false) }
        runCurrent()
        assertEquals(emptyList(), runtime.events)
        // It doesn't keep an answer waiting meanwhile
        runner.ask(b).toList()
        assertEquals(listOf("open b", "close b"), runtime.events)
        gate.complete(Unit)
        checking.join()
        assertEquals(listOf("open a", "close a", "open a", "close a"), runtime.events.drop(2))
    }

    private class FakeRuntime : LlmRuntime {
        val events = mutableListOf<String>()
        var onOpen: suspend (File, Boolean) -> Unit = { _, _ -> }
        var reply: (File, Boolean) -> Flow<String> = { _, _ -> flowOf("Hel", "lo") }

        override suspend fun open(file: File, fast: Boolean): LlmSession {
            val name = if (fast) "${file.name} fast" else file.name
            events += "open $name"
            onOpen(file, fast)
            return object : LlmSession {
                private var streaming = false

                override fun generate(system: String, user: String): Flow<String> = flow {
                    streaming = true
                    try {
                        reply(file, fast).collect { emit(it) }
                    } finally {
                        streaming = false
                    }
                }

                override suspend fun close() {
                    check(!streaming) { "closed while streaming" }
                    // Suspends like the real one, so a cancelled caller has to let it finish
                    delay(10)
                    events += "close $name"
                }
            }
        }
    }
}
