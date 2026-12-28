package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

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

    private fun runtime(parseChapter: String, callTimeout: Duration = 60.seconds) = LnPluginRuntime(
        pluginId = "inline",
        code = "exports.default = { parseChapter: function (path) { $parseChapter } };",
        fetcher = { fetcher.fetch(it) },
        storage = storage,
        callTimeout = callTimeout,
    ).also { runtimes += it }
}
