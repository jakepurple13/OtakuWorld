package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Plugins that hand over more than Kotlin should work through. */
class LnRuntimeFloodTest : InlinePluginTest() {
    @Test
    fun `a flood of logs is cut short`() = runTest {
        val rt = runtime("for (var i = 0; i < 500000; i++) console.log('line ' + i); return Promise.resolve('ok');")
        val out = ByteArrayOutputStream()
        val old = System.out
        System.setOut(PrintStream(out, true))
        try {
            assertEquals("ok", rt.parseChapter(""))
        } finally {
            System.setOut(old)
        }
        val lines = out.toString().lines().filter { it.startsWith("LNReader inline") }
        assertTrue("line 0" in lines.first(), lines.first())
        assertTrue("499500 more messages" in lines.last(), lines.last())
        assertEquals(501, lines.size)
    }

    @Test
    fun `a call that floods and never settles still ends on time`() = runTest {
        val rt = runtime(
            "for (var i = 0; i < 500000; i++) console.log(''); return new Promise(function () {});",
            callTimeout = 2.seconds,
        )
        val time = measureTime { assertFailsWith<LnPluginException> { rt.parseChapter("") } }
        assertTrue(time < 10.seconds, "took $time")
    }

    @Test
    fun `floods of work fail the call and the next one works`() = runTest {
        mapOf(
            "timers" to "for (var i = 0; i < 100000; i++) setTimeout(function () {}, 1e6);",
            "requests" to "for (var i = 0; i < 100000; i++) fetch('https://a.com');",
            "cleared timers" to "for (var i = 0; i < 100000; i++) clearTimeout(setTimeout(function () {}, 1e6));",
            "storage" to "var s = require('@libs/storage').storage; for (var i = 0; i < 100000; i++) s.set('k', i);",
            "text" to "for (var i = 0; i < 40; i++) require('@libs/storage').storage.set('k', 'x'.repeat(1e6));",
            "caught" to "for (var i = 0; i < 100000; i++) { try { setTimeout(function () {}, 1e6); } catch (e) {} }",
        ).forEach { (name, flood) ->
            val rt = plugin(
                "var count = 0; exports.default = { parseChapter: function (path) { count++; if (path) { $flood } return Promise.resolve(count); } };",
            )
            val error = assertFailsWith<LnPluginException>(name) { rt.parseChapter("flood") }
            assertTrue("too much at once" in error.message!!, "$name: ${error.message}")
            assertEquals("1", rt.parseChapter(""), name)
        }
    }

    @Test
    fun `timers that add up over evaluations are limited too`() = runTest {
        val rt = runtime(
            """
            var add = function () { for (var i = 0; i < 100; i++) setTimeout(function () {}, 1e6); setTimeout(add, 0); };
            add();
            return new Promise(function () {});
            """,
            callTimeout = 30.seconds,
        )
        val error = assertFailsWith<LnPluginException> { rt.parseChapter("") }
        assertTrue("too much at once" in error.message!!, error.message)
    }

    @Test
    fun `timers left by ended calls do not use up the limit`() = runTest {
        val rt = runtime("for (var i = 0; i < 400; i++) setTimeout(function () {}, 1e6); return Promise.resolve('ok');")
        repeat(6) { assertEquals("ok", rt.parseChapter("")) }
    }

    @Test
    fun `the limits hold when a plugin replaces the script's own`() = runTest {
        mapOf(
            "length" to "'x'.repeat(3e7)",
            "values" to "'[' + '1,'.repeat(5e6) + '1]'",
            "events" to """'[' + '{"type":"log","level":"info","message":""},'.repeat(5e4) + '1]'""",
            "timers" to """'[' + '{"type":"timer","id":1,"call":1,"delay":1000000},'.repeat(5e4) + '1]'""",
            "depth" to "'['.repeat(1e5) + ']'.repeat(1e5)",
        ).forEach { (name, output) ->
            val rt = runtime("__ln.takeEvents = function () { return $output; };")
            val time = measureTime { assertFailsWith<LnPluginException>(name) { rt.parseChapter("") } }
            assertTrue(time < 10.seconds, "$name took $time")
        }
    }

    @Test
    fun `the largest response still passes as a chapter`() = runTest {
        // Quotes are escaped, which makes the text twice as long on its way.
        val page = "\"".repeat(MAX_BODY_BYTES.toInt())
        fetcher = LnFetcher { LnResponse(200, "", it.url, emptyList(), page.encodeToByteArray()) }
        val rt = runtime("return fetch('https://a.com').then(function (r) { return r.text(); });")
        assertTrue(rt.parseChapter("") == page)
    }

    @Test
    fun `storage that cannot be read fails the call with a plugin error`() = runTest {
        var broken = true
        val rt = plugin(
            "exports.default = { parseChapter: function () { return Promise.resolve('ok'); } };",
            object : LnStorage by storage {
                override fun keys() = if (broken) error("disk gone") else storage.keys()
            },
        )
        val error = assertFailsWith<LnPluginException> { rt.parseChapter("") }
        assertIs<IllegalStateException>(error.cause)
        broken = false
        assertEquals("ok", rt.parseChapter(""))
    }

    @Test
    fun `an error while handling output fails the call and drops the context`() = runTest {
        var broken = true
        val rt = plugin(
            """
            var count = 0;
            exports.default = { parseChapter: function () { count++; require('@libs/storage').storage.set('k', 1); return Promise.resolve(count); } };
            """,
            object : LnStorage by storage {
                override fun set(key: String, value: String) = if (broken) throw OutOfMemoryError("no memory") else Unit
            },
        )
        val error = assertFailsWith<LnPluginException> { rt.parseChapter("") }
        assertIs<OutOfMemoryError>(error.cause)
        broken = false
        assertEquals("1", rt.parseChapter(""))
    }
}
