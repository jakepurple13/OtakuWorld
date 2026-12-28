package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.time.measureTime

/** Native work that QuickJs cannot interrupt. Here it ends by itself, after [STUCK]. */
class LnRuntimeStuckTest : InlinePluginTest() {
    @Test
    fun `the call and all others fail when the plugin stops responding`() = test {
        val rt = stuckPlugin()
        val other = async { runCatching { rt.parseChapter("wait") } }
        rt.info()
        val stuck = async { runCatching { rt.parseChapter("stuck") } }
        delay(100.milliseconds)
        val queued = async { runCatching { rt.parseChapter("") } }

        val time = measureTime {
            listOf(stuck, other, queued).forEach { assertStuck(it.await()) }
        }
        assertTrue(time < LIMIT + SOON, "took $time")

        val again = measureTime { assertStuck(runCatching { rt.parseChapter("") }) }
        assertTrue(again < AT_ONCE, "took $again")
        assertEquals(1, threads())
    }

    @Test
    fun `the plugin gets a fresh context when the work ends`() = test {
        val rt = stuckPlugin()
        assertEquals("1", rt.parseChapter(""))
        assertStuck(runCatching { rt.parseChapter("stuck") })
        assertEquals("1", rt.awaitRecovery())
        assertEquals("2", rt.parseChapter(""))
        // The late result would have been saved with the work's other events.
        assertEquals(emptySet(), storage.values.keys)
    }

    @Test
    fun `cancelling a stuck call returns at once`() = test {
        val rt = stuckPlugin()
        rt.info()
        val call = launch { rt.parseChapter("stuck") }
        delay(100.milliseconds)
        val time = measureTime { call.cancelAndJoin() }
        assertTrue(time < AT_ONCE, "took $time")

        // Nobody waits for the work any more, but it still counts as stuck.
        val next = measureTime { assertStuck(runCatching { rt.parseChapter("") }) }
        assertTrue(next < LIMIT + SOON, "took $next")
        assertEquals("1", rt.awaitRecovery())
    }

    @Test
    fun `closing a stuck plugin returns soon and ends its thread later`() = test {
        val rt = stuckPlugin()
        rt.info()
        val call = async { runCatching { rt.parseChapter("stuck") } }
        delay(100.milliseconds)
        val time = measureTime {
            rt.close()
            assertEquals("stuck was closed", assertFailsWith<LnPluginException> { call.await().getOrThrow() }.message)
        }
        assertTrue(time < GRACE + SOON, "took $time")
        assertFailsWith<LnPluginException> { rt.info() }

        val start = TimeSource.Monotonic.markNow()
        while (threads() > 0 && start.elapsedNow() < 60.seconds) delay(50.milliseconds)
        assertEquals(0, threads())
        assertEquals(emptySet(), storage.values.keys)
    }

    /** Real time, unlike `runTest`. */
    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default, block)

    private fun stuckPlugin() = plugin(
        """
        var count = 0;
        var search = function (length) {
            var list = [];
            list.length = length;
            var start = Date.now();
            list.indexOf(1);
            return Date.now() - start;
        };
        var length = Math.floor(2e6 * ${STUCK.inWholeMilliseconds} / Math.max(1, search(2e6)));
        exports.default = { parseChapter: function (path) {
            count++;
            if (path === 'wait') return new Promise(function () {});
            if (path === 'stuck') {
                search(length);
                require('@libs/storage').storage.set('late', 1);
            }
            return Promise.resolve(count);
        } };
        """,
        pluginId = "stuck",
        evalTimeout = LIMIT - GRACE,
        gracePeriod = GRACE,
    )

    private fun assertStuck(result: Result<String>) =
        assertEquals("stuck stopped responding", assertFailsWith<LnPluginException> { result.getOrThrow() }.message)

    private suspend fun LnPluginRuntime.awaitRecovery(): String {
        val start = TimeSource.Monotonic.markNow()
        while (true) {
            val result = runCatching { parseChapter("") }
            if (result.isSuccess || start.elapsedNow() > 60.seconds) return result.getOrThrow()
            assertStuck(result)
            delay(50.milliseconds)
        }
    }

    private fun threads() = Thread.getAllStackTraces().keys.count { it.name.startsWith("lnreader-stuck") }

    private companion object {
        val STUCK: Duration = 9.seconds
        val GRACE: Duration = 1.seconds

        /** When the evaluation limit and the grace period are over. */
        val LIMIT: Duration = 3.seconds

        // Slack for a busy machine; both stay well below what is left of STUCK.
        val SOON: Duration = 3.seconds
        val AT_ONCE: Duration = 2.seconds
    }
}
