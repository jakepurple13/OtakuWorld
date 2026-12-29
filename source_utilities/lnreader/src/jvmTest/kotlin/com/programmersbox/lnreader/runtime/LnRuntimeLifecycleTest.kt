package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Calls that overlap, are cancelled, never end, or break the script they run in. */
class LnRuntimeLifecycleTest : InlinePluginTest() {
    /** Loads `count`, which starts again at 1 when the plugin got a new context. */
    private val counting = "var count = 0; exports.default = { parseChapter: function (path) { count++;"

    @Test
    fun `then callbacks run before a timer`() = runTest {
        val rt = runtime(
            """
            var out = [];
            return new Promise(function (resolve) {
                setTimeout(function () { out.push('timer'); resolve(out.join()); }, 0);
                Promise.resolve().then(function () { out.push('then 1'); }).then(function () { out.push('then 2'); });
            });
            """,
        )
        assertEquals("then 1,then 2,timer", rt.parseChapter(""))
    }

    @Test
    fun `fetches of one call run in parallel up to a limit`() = runTest {
        val running = AtomicInteger()
        val most = AtomicInteger()
        val full = CompletableDeferred<Unit>()
        fetcher = LnFetcher {
            val now = running.incrementAndGet()
            most.accumulateAndGet(now, ::maxOf)
            if (now == MAX_PARALLEL_REQUESTS) full.complete(Unit)
            full.await()
            delay(5)
            running.decrementAndGet()
            LnResponse(200, "", it.url, emptyList(), "x".encodeToByteArray())
        }
        val rt = runtime(
            """
            var all = [];
            for (var i = 0; i < 20; i++) all.push(fetch('https://a.com/' + i).then(function (r) { return r.text(); }));
            return Promise.all(all).then(function (texts) { return texts.join(''); });
            """,
            callTimeout = 10.seconds,
        )
        assertEquals("x".repeat(20), rt.parseChapter(""))
        assertEquals(MAX_PARALLEL_REQUESTS, most.get())
    }

    @Test
    fun `cancelling a call cancels its fetch and the next call works`() = runTest {
        val hanging = HangingFetcher()
        val rt = plugin("$counting return path === 'hang' ? fetch('https://a.com') : Promise.resolve(count); } };")
        val call = launch { rt.parseChapter("hang") }
        hanging.started.await()
        call.cancelAndJoin()
        hanging.stopped.await()
        assertEquals("2", rt.parseChapter(""))
    }

    @Test
    fun `an endless loop fails and the next call gets a new context`() = runTest {
        val rt = plugin("$counting if (path === 'loop') while (true) {} return Promise.resolve(count); } };", evalTimeout = 1.seconds)
        assertEquals("1", rt.parseChapter(""))
        val time = measureTime { assertFailsWith<LnPluginException> { rt.parseChapter("loop") } }
        assertTrue(time < 2.seconds, "took $time")
        assertEquals("1", rt.parseChapter(""))
        assertEquals("2", rt.parseChapter(""))
    }

    @Test
    fun `an endless loop at load fails and is tried again`() = runTest {
        storage.values["loop"] = """{"value":true}"""
        val rt = plugin(
            "if (require('@libs/storage').storage.get('loop')) while (true) {} exports.default = {};",
            evalTimeout = 500.milliseconds,
        )
        assertFailsWith<LnPluginException> { rt.info() }
        storage.values.clear()
        rt.info()
    }

    @Test
    fun `other calls fail at once when their context is dropped`() = runTest {
        val hanging = HangingFetcher()
        val rt = plugin(
            "$counting if (path === 'loop') while (true) {} return path ? fetch('https://a.com') : Promise.resolve(count); } };",
            evalTimeout = 500.milliseconds,
        )
        val other = async { runCatching { rt.parseChapter("hang") } }
        hanging.started.await()
        assertFailsWith<LnPluginException> { rt.parseChapter("loop") }
        val time = measureTime { assertFailsWith<LnPluginException> { other.await().getOrThrow() } }
        assertTrue(time < 1.seconds, "took $time")
        hanging.stopped.await()
        assertEquals("1", rt.parseChapter(""))
    }

    @Test
    fun `scripts that fill the heap are stopped`() = runTest {
        // Once the heap is full, QuickJs throws null for lack of memory, also to stop a script, and these catch it.
        mapOf(
            "objects" to "var a = []; while (true) { try { a.push({}); } catch (e) {} }",
            "text" to "var a = [], i = 0; while (true) { try { a.push('x'.repeat(1000) + i++); } catch (e) {} }",
            "closures" to "var a = null; while (true) { try { a = (function (p) { return function () { return p; }; })(a); } catch (e) {} }",
            "promises" to
                "var a = []; var loop = function () { a.push({}); Promise.resolve().then(loop, loop).then(loop, loop); }; loop(); return new Promise(function () {});",
        ).forEach { (name, script) ->
            val rt = plugin("$counting if (path) { $script } return Promise.resolve(count); } };", evalTimeout = 5.seconds)
            val time = measureTime { assertFailsWith<LnPluginException>(name) { rt.parseChapter("fill") } }
            assertTrue(time < 6.seconds, "$name took $time")
            assertEquals("1", rt.parseChapter(""), name)
        }
    }

    @Test
    fun `a script is stopped even when the heap is already full`() = runTest {
        // Fills it in fewer steps than QuickJs takes between two checks.
        val rt = runtime(
            """
            var a = [];
            [1e6, 1e4, 100, 1].forEach(function (size) { try { while (true) a.push('x'.repeat(size) + a.length); } catch (e) {} });
            while (true) { try { a.push({}); } catch (e) {} }
            """,
            evalTimeout = 1.seconds,
        )
        val time = measureTime { assertFailsWith<LnPluginException> { rt.parseChapter("") } }
        assertTrue(time < 2.seconds, "took $time")
    }

    @Test
    fun `a promise that never settles fails after the call limit`() = runTest {
        val rt = runtime("return new Promise(function () {});", callTimeout = 200.milliseconds)
        val error = assertFailsWith<LnPluginException> { rt.parseChapter("") }
        assertTrue("took longer" in error.message!!, error.message)
    }

    @Test
    fun `two calls at once both finish`() = runTest {
        val rt = runtime("return fetch('https://a.com/' + path).then(function (r) { return r.text(); });")
        val calls = listOf("a", "b").map { async { rt.parseChapter(it) } }
        assertEquals(listOf("https://a.com/a", "https://a.com/b"), calls.map { it.await() })
    }

    @Test
    fun `endless retries stop with their call`() = runTest {
        val hanging = HangingFetcher()
        val rt = plugin(
            """
            var tries = 0;
            var retry = function () { tries++; return fetch('https://a.com').catch(retry); };
            exports.default = { parseChapter: function (path) {
                if (path === 'retry') return retry();
                return new Promise(function (r) { setTimeout(function () { r(tries); }, path === 'wait' ? 350 : 0); });
            } };
            """,
            evalTimeout = 1.seconds,
        )
        val call = launch { rt.parseChapter("retry") }
        hanging.started.await()
        val time = measureTime { call.cancelAndJoin() }
        assertTrue(time < 500.milliseconds, "took $time")
        // The first try and the one that was refused. A new context would answer 0.
        assertEquals("2", rt.parseChapter(""))
        // Nor do they spin while another call runs.
        val tries = rt.parseChapter("wait").toInt()
        assertTrue(tries in 2..10, "$tries tries")
    }

    @Test
    fun `a timer outlives the call that set it`() = runTest {
        val rt = plugin(
            """
            var shared;
            exports.default = { parseChapter: function (path) {
                if (path === 'start') {
                    shared = new Promise(function (r) { setTimeout(function () { r('done'); }, 300); });
                    return Promise.resolve('started');
                }
                return shared;
            } };
            """,
            callTimeout = 5.seconds,
        )
        rt.parseChapter("start")
        assertEquals("done", rt.parseChapter("join"))

        // The same when the second call is already waiting.
        val hanging = HangingFetcher()
        val overlapping = plugin(
            """
            var shared;
            exports.default = { parseChapter: function (path) {
                shared = shared || new Promise(function (r) { setTimeout(function () { r('done'); }, 300); });
                return path === 'start' ? shared.then(function () { return fetch('https://a.com'); }) : shared;
            } };
            """,
            callTimeout = 5.seconds,
        )
        val first = launch { overlapping.parseChapter("start") }
        overlapping.info()
        val second = async { overlapping.parseChapter("join") }
        overlapping.info()
        first.cancelAndJoin()
        assertEquals("done", second.await())
        assertFalse(hanging.started.isCompleted)
    }

    @Test
    fun `odd rejections still end the call`() = runTest {
        listOf(
            "Object.create(null)",
            "{ get message() { throw 1; }, toString: null, toJSON: function () { throw 2; } }",
            "Object.defineProperty(new Error('x'), 'message', { get: function () { throw 3; } })",
            "{ message: 'fine', get code() { throw 4; } }",
            "undefined",
        ).forEach {
            val rt = runtime("return Promise.reject($it);", callTimeout = 3.seconds)
            val error = assertFailsWith<LnPluginException>(it) { rt.parseChapter("") }
            assertFalse("took longer" in error.message!!, it)
        }
    }

    @Test
    fun `unhandled rejections are logged`() = runTest {
        val rt = runtime(
            """
            Promise.reject(new Error('caught later')).catch(function () {});
            Promise.reject(new Error('nobody cares')).then(function () {});
            return Promise.resolve('ok');
            """,
        )
        val out = ByteArrayOutputStream()
        val old = System.out
        System.setOut(PrintStream(out, true))
        try {
            assertEquals("ok", rt.parseChapter(""))
        } finally {
            System.setOut(old)
        }
        val lines = out.toString().lines().filter { "Unhandled promise rejection" in it }
        assertEquals(1, lines.size, out.toString())
        assertTrue("nobody cares" in lines.single(), lines.single())
    }

    @Test
    fun `closing during the first call leaves no thread`() = runTest {
        withContext(Dispatchers.Default) {
            repeat(300) {
                val rt = LnPluginRuntime("race", "exports.default = {};", { error("no fetch") }, storage)
                val call = launch { assertFailsWith<LnPluginException> { while (true) rt.info() } }
                launch { rt.close() }
                call.join()
            }
        }
        fun threads() = Thread.getAllStackTraces().keys.count { it.name.startsWith("lnreader-race") }
        val end = System.nanoTime() + 5.seconds.inWholeNanoseconds
        while (threads() > 0 && System.nanoTime() < end) Thread.sleep(20)
        assertEquals(0, threads())
    }

    @Test
    fun `a cancelled close still ends the thread`() = runTest {
        val rt = LnPluginRuntime("cancelled-close", "exports.default = {};", { error("no fetch") }, storage)
        rt.info()
        val closing = launch(Dispatchers.Default) { rt.close() }
        closing.cancelAndJoin()
        rt.close()
        fun threads() = Thread.getAllStackTraces().keys.count { it.name.startsWith("lnreader-cancelled-close") }
        val end = System.nanoTime() + 5.seconds.inWholeNanoseconds
        while (threads() > 0 && System.nanoTime() < end) Thread.sleep(20)
        assertEquals(0, threads())
    }

    /** Becomes the [fetcher]; its requests only end when they are cancelled. */
    private inner class HangingFetcher {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()

        init {
            fetcher = LnFetcher {
                try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    stopped.complete(Unit)
                }
            }
        }
    }
}
