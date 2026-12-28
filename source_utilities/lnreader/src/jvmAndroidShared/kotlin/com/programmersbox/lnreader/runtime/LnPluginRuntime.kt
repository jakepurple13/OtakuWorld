package com.programmersbox.lnreader.runtime

import com.programmersbox.jsextensionloader.closeQuickJsDispatcher
import com.programmersbox.jsextensionloader.singleThreadQuickJsDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Runs one LNReader plugin in its own QuickJs context and thread, both made on the first call. A context that broke
 * is replaced on the next call.
 *
 * @param evalTimeout longest a single evaluate() may run before QuickJs interrupts it
 */
class LnPluginRuntime(
    private val pluginId: String,
    private val code: String,
    private val fetcher: LnFetcher,
    private val storage: LnStorage,
    private val callTimeout: Duration = 60.seconds,
    private val evalTimeout: Duration = 30.seconds,
) {
    private val json = Json { ignoreUnknownKeys = true }

    // Both only change under the lock, so that close() cannot miss a thread that a call is making.
    private val lock = Any()
    private var dispatcher: CoroutineDispatcher? = null
    @Volatile
    private var closed = false

    // Only touched on the dispatcher's thread.
    private var context: LnPluginContext? = null

    suspend fun info(): LnPluginInfo = call("info", JsonPrimitive("showLatestNovels" in code))

    suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> =
        call("popularNovels", JsonPrimitive(page), JsonPrimitive(latest))

    suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> =
        call("searchNovels", JsonPrimitive(term), JsonPrimitive(page))

    suspend fun parseNovel(path: String): LnNovel = call("parseNovel", JsonPrimitive(path))

    suspend fun parsePage(path: String, page: String): List<LnChapter> =
        call("parsePage", JsonPrimitive(path), JsonPrimitive(page))

    suspend fun parseChapter(path: String): String = call("parseChapter", JsonPrimitive(path))

    /** Fails the running calls and frees the context. The runtime cannot be used again. */
    suspend fun close() {
        val dispatcher = synchronized(lock) {
            if (closed) return
            closed = true
            dispatcher
        } ?: return
        try {
            withContext(NonCancellable + dispatcher) {
                context?.close(closedError())
                context?.joinCalls()
            }
        } finally {
            closeQuickJsDispatcher(dispatcher)
        }
    }

    private suspend inline fun <reified T> call(method: String, vararg args: JsonElement): T {
        val result = callForJson(method, JsonArray(args.toList()))
        return try {
            json.decodeFromJsonElement(result)
        } catch (e: IllegalArgumentException) { // SerializationException is one
            throw unreadableOutput(pluginId, e)
        }
    }

    private suspend fun callForJson(method: String, args: JsonArray): JsonElement {
        val dispatcher = openDispatcher()
        // The time limit starts on the plugin's thread, so it uses real time whatever the caller's dispatcher is.
        return try {
            withContext(dispatcher) {
                withTimeoutOrNull(callTimeout) { openContext().call(method, args) }
                    ?: throw LnPluginException("$pluginId took longer than $callTimeout")
            }
        } catch (e: CancellationException) {
            // A dispatcher closed just before the call cancels it, which the caller would not notice.
            currentCoroutineContext().ensureActive()
            throw if (closed) closedError() else e
        }
    }

    private fun openDispatcher(): CoroutineDispatcher = synchronized(lock) {
        if (closed) throw closedError()
        dispatcher ?: singleThreadQuickJsDispatcher("lnreader-$pluginId").also { dispatcher = it }
    }

    private fun openContext(): LnPluginContext {
        if (closed) throw closedError()
        return context?.takeIf { it.isOpen }
            ?: LnPluginContext(pluginId, code, fetcher, storage, evalTimeout, json).also { context = it }
    }

    private fun closedError() = LnPluginException("$pluginId was closed")
}
