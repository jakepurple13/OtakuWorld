package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** The parts of the runtime that the real plugins do not reach, with tiny inline plugins. */
class LnPluginRuntimeTest {
    private val storage = MapStorage()
    private var fetcher = LnFetcher { LnResponse(200, "", it.url, emptyList(), it.url.encodeToByteArray()) }
    private val runtimes = mutableListOf<LnPluginRuntime>()

    @AfterTest
    fun closeRuntimes() = runBlocking { runtimes.forEach { it.close() } }

    @Test
    fun `promises follow ES6 order and combinators`() = runTest {
        val rt = runtime(
            """
            var out = [];
            setTimeout(function () { out.push('timer'); }, 0);
            Promise.resolve().then(function () { out.push('then 1'); }).then(function () { out.push('then 2'); });
            Promise.resolve().then(function () { out.push('other'); });
            out.push('sync');
            var fail = function () { return Promise.reject(new Error('no')); };
            return Promise.all([1, Promise.resolve(2), fail().catch(function (e) { return e.message; })])
                .then(function (v) { out.push(v.join()); return Promise.allSettled([1, fail()]); })
                .then(function (v) { out.push(v[0].status + ' ' + v[1].reason.message); return Promise.any([fail(), 3]); })
                .then(function (v) { out.push(v); return Promise.race([new Promise(function () {}), 4]); })
                .finally(function () { out.push('finally'); })
                .then(function (v) { out.push(v); return new Promise(function (r) { setTimeout(r, 5); }); })
                .then(function () { return out.join('|'); });
            """,
        )
        assertEquals("sync|then 1|other|then 2|1,2,no|fulfilled no|3|finally|4|timer", rt.parseChapter(""))
    }

    @Test
    fun `storage writes and removals reach Kotlin`() = runTest {
        storage.values["old"] = """{"value":1}"""
        val rt = runtime(
            """
            var s = require('@libs/storage').storage;
            s.delete('old');
            s.set('new', { a: s.get('old') === undefined });
            return Promise.resolve(JSON.stringify(s.get('new')));
            """,
        )
        assertEquals("""{"a":true}""", rt.parseChapter(""))
        assertEquals(setOf("new"), storage.values.keys)
    }

    @Test
    fun `bytes that are not text survive the trip`() = runTest {
        val bytes = byteArrayOf(0, -1, 127, -128)
        fetcher = LnFetcher { LnResponse(200, "", it.url, emptyList(), if (it.body == null) bytes else it.body) }
        val rt = runtime(
            """
            return fetch('https://a.com').then(function (r) { return r.arrayBuffer(); })
                .then(function (b) { return fetch('https://a.com', { method: 'POST', body: new Uint8Array(b) }); })
                .then(function (r) { return r.arrayBuffer(); })
                .then(function (b) { return Array.from(new Uint8Array(b)).join(); });
            """,
        )
        assertEquals("0,255,127,128", rt.parseChapter(""))
    }

    @Test
    fun `cancelling one call stops its request and leaves other calls alone`() = runTest {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fetcher = LnFetcher {
            if (it.url.endsWith("slow")) {
                try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    stopped.complete(Unit)
                }
            }
            release.await()
            LnResponse(200, "", it.url, emptyList(), "done".encodeToByteArray())
        }
        val rt = runtime("return fetch('https://a.com/' + path).then(function (r) { return r.text(); });")

        val slow = launch { rt.parseChapter("slow") }
        val other = async { rt.parseChapter("other") }
        started.await()
        slow.cancelAndJoin()
        stopped.await()
        release.complete(Unit)
        assertEquals("done", other.await())
        assertEquals("done", rt.parseChapter("next"))
    }

    @Test
    fun `a call that never settles fails, and so does one on a closed runtime`() = runTest {
        val rt = runtime("return new Promise(function () {});", callTimeout = 200.milliseconds)
        assertFailsWith<LnPluginException> { rt.parseChapter("") }

        val closing = runtime("return new Promise(function () {});")
        val waiting = async { runCatching { closing.parseChapter("") } }
        closing.info()
        closing.close()
        assertFailsWith<LnPluginException> { waiting.await().getOrThrow() }
        assertFailsWith<LnPluginException> { closing.info() }
    }

    @Test
    fun `odd values from a plugin are normalised`() = runTest {
        val rt = plugin(
            """
            exports.default = {
                pluginSettings: ['not', 'an', 'object'],
                parseNovel: function (path) {
                    return Promise.resolve({ name: 5, path: path, totalPages: path === 'big' ? 1e20 : 2.5, chapters: [{ path: 'c', chapterNumber: 'x' }] });
                },
                parseChapter: function () {
                    var s = require('@libs/storage').storage;
                    s.set(7, 'seven');
                    return new Promise(function (r) { setTimeout(function () { r(s.get('7')); }, Infinity); });
                },
            };
            """,
        )
        assertEquals(emptyMap(), rt.info().settings)
        assertEquals(LnNovel(name = "5", path = "n", totalPages = 2, chapters = listOf(LnChapter(path = "c"))), rt.parseNovel("n"))
        assertEquals(null, rt.parseNovel("big").totalPages)
        assertEquals("seven", rt.parseChapter(""))
        assertEquals(setOf("7"), storage.values.keys)
    }

    @Test
    fun `output that cannot be read fails the call with a plugin error`() = runTest {
        val cyclic = plugin("var s = {}; s.self = s; exports.default = { pluginSettings: s };")
        assertFailsWith<LnPluginException> { cyclic.info() }

        val wrongType = runtime("__ln.takeEvents = function () { return 1; };")
        assertFailsWith<LnPluginException> { wrongType.parseChapter("") }

        val notJson = runtime("__ln.takeEvents = function () { return 'nope'; };")
        assertFailsWith<LnPluginException> { notJson.parseChapter("") }

        val wrongValue = plugin(
            changeEvents("events.forEach(function (e) { if (e.type === 'settled') e.value = [1]; });") +
                "exports.default = { parseNovel: function () { return Promise.resolve({}); } };",
        )
        assertFailsWith<LnPluginException> { wrongValue.info() }
        assertFailsWith<LnPluginException> { wrongValue.parseNovel("") }
    }

    @Test
    fun `a bad event fails its own call and keeps the rest of the batch`() = runTest {
        // Without its result, a call would only end after the 60 second limit.
        val rt = plugin(
            changeEvents(
                """
                events.forEach(function (e) { if (e.type === 'settled' && e.value === 'bad') e.error = 5; });
                events.unshift({ type: 'unknown' }, { type: 'timer', id: 'x' }, 3);
                """,
            ) + """
                var release;
                exports.default = { parseChapter: function (path) {
                    if (path === 'good') return new Promise(function (r) { release = r; });
                    release('good');
                    return Promise.resolve('bad');
                } };
            """,
        )
        val good = async { rt.parseChapter("good") }
        testScheduler.runCurrent()
        val error = assertFailsWith<LnPluginException> { rt.parseChapter("bad") }
        assertFalse("took longer" in error.message!!, error.message)
        assertEquals("good", good.await())
    }

    @Test
    fun `a failed storage write does not lose the result`() = runTest {
        val rt = plugin(
            "exports.default = { parseChapter: function () { require('@libs/storage').storage.set('k', 1); return Promise.resolve('ok'); } };",
            object : LnStorage by storage {
                override fun set(key: String, value: String) = error("disk full")
            },
        )
        assertEquals("ok", rt.parseChapter(""))
    }

    @Test
    fun `a failure while ending a call keeps its outcome`() = runTest {
        val started = Channel<Unit>(Channel.UNLIMITED)
        fetcher = LnFetcher {
            started.send(Unit)
            awaitCancellation()
        }
        // Ending the call rejects the open fetch, and its handler then never returns.
        val hangOnEnd = "fetch('https://a.com').catch(function () { while (true) {} });"

        assertEquals("ok", runtime("$hangOnEnd return Promise.resolve('ok');", evalTimeout = 1.seconds).parseChapter(""))

        val failing = runtime("$hangOnEnd return Promise.reject(new Error('mine'));", evalTimeout = 1.seconds)
        assertEquals("mine", assertFailsWith<LnPluginException> { failing.parseChapter("") }.message)

        while (started.tryReceive().isSuccess) { // forget the calls above
        }
        val waiting = runtime("$hangOnEnd return new Promise(function () {});", evalTimeout = 1.seconds)
        var outcome: Throwable? = null
        val job = launch { outcome = runCatching { waiting.parseChapter("") }.exceptionOrNull() }
        started.receive()
        job.cancelAndJoin()
        assertIs<CancellationException>(outcome)
    }

    @Test
    fun `endless promise chains are stopped once`() = runTest {
        val rt = runtime(
            // The interrupt ends the chain it hits, so the others are what a second evaluation would carry on with.
            "var loop = function () { Promise.resolve().then(loop); }; loop(); loop(); loop(); return new Promise(function () {});",
            evalTimeout = 1.seconds,
        )
        rt.info()
        val time = measureTime { assertFailsWith<LnPluginException> { rt.parseChapter("") } }
        assertTrue(time < 1.9.seconds, "took $time")
    }

    /** Plugin code that runs [change] on every batch of `events` before Kotlin reads it. */
    private fun changeEvents(change: String) =
        "var take = __ln.takeEvents; __ln.takeEvents = function () { var events = JSON.parse(take()); $change return JSON.stringify(events); };\n"

    private fun runtime(parseChapter: String, callTimeout: Duration = 60.seconds, evalTimeout: Duration = 30.seconds) = plugin(
        "exports.default = { parseChapter: function (path) { $parseChapter } };",
        callTimeout = callTimeout,
        evalTimeout = evalTimeout,
    )

    private fun plugin(
        code: String,
        storage: LnStorage = this.storage,
        callTimeout: Duration = 60.seconds,
        evalTimeout: Duration = 30.seconds,
    ) = LnPluginRuntime(
        pluginId = "inline",
        code = code,
        fetcher = { fetcher.fetch(it) },
        storage = storage,
        callTimeout = callTimeout,
        evalTimeout = evalTimeout,
    ).also { runtimes += it }
}
