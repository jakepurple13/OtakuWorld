package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Makes runtimes for tiny plugins written in the test, and closes them after it. */
abstract class InlinePluginTest {
    protected val storage = MapStorage()
    protected var fetcher = LnFetcher { LnResponse(200, "", it.url, emptyList(), it.url.encodeToByteArray()) }
    private val runtimes = mutableListOf<LnPluginRuntime>()

    @AfterTest
    fun closeRuntimes() = runBlocking { runtimes.forEach { it.close() } }

    protected fun runtime(parseChapter: String, callTimeout: Duration = 60.seconds, evalTimeout: Duration = 30.seconds) = plugin(
        "exports.default = { parseChapter: function (path) { $parseChapter } };",
        callTimeout = callTimeout,
        evalTimeout = evalTimeout,
    )

    protected fun plugin(
        code: String,
        storage: LnStorage = this.storage,
        pluginId: String = "inline",
        callTimeout: Duration = 60.seconds,
        evalTimeout: Duration = 30.seconds,
        gracePeriod: Duration = 2.seconds,
    ) = LnPluginRuntime(
        pluginId = pluginId,
        code = code,
        fetcher = { fetcher.fetch(it) },
        storage = storage,
        callTimeout = callTimeout,
        evalTimeout = evalTimeout,
        gracePeriod = gracePeriod,
    ).also { runtimes += it }
}
