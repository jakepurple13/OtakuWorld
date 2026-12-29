package com.programmersbox.lnreader.runtime

import com.programmersbox.jsextensionloader.closeQuickJsDispatcher
import com.programmersbox.jsextensionloader.singleThreadQuickJsDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * @param gracePeriod how much longer callers wait for an evaluation that could not be interrupted
 */
class LnPluginRuntime(
    private val pluginId: String,
    private val code: String,
    private val fetcher: LnFetcher,
    private val storage: LnStorage,
    private val callTimeout: Duration = 60.seconds,
    private val evalTimeout: Duration = 30.seconds,
    private val gracePeriod: Duration = 2.seconds,
) : LnRuntime {
    private val json = Json { ignoreUnknownKeys = true }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // All of these change only under the lock.
    private val lock = Any()
    private var dispatcher: CoroutineDispatcher? = null
    private val waiting = mutableSetOf<CompletableDeferred<JsonElement>>()
    /** Identifies the evaluation that holds the thread. */
    private var running: Any? = null
    /** Whether [running] outlasted its limit. */
    private var stuck = false
    @Volatile
    private var closed = false

    // Only touched on the dispatcher's thread.
    private var context: LnPluginContext? = null

    override suspend fun info(): LnPluginInfo = call("info", JsonPrimitive("showLatestNovels" in code))

    override suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> =
        call("popularNovels", JsonPrimitive(page), JsonPrimitive(latest))

    override suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> =
        call("searchNovels", JsonPrimitive(term), JsonPrimitive(page))

    override suspend fun parseNovel(path: String): LnNovel = call("parseNovel", JsonPrimitive(path))

    override suspend fun parsePage(path: String, page: String): List<LnChapter> =
        call("parsePage", JsonPrimitive(path), JsonPrimitive(page))

    override suspend fun parseChapter(path: String): String = call("parseChapter", JsonPrimitive(path))

    /**
     * Fails the running calls and frees the context. The runtime cannot be used again. If native work holds the thread,
     * this returns after [gracePeriod], and the context and thread are freed when the work ends.
     */
    override suspend fun close() {
        val failed: List<CompletableDeferred<JsonElement>>
        val cleanUp = synchronized(lock) {
            if (closed) return
            closed = true
            val dispatcher = dispatcher ?: return
            failed = waiting.toList()
            scope.launch(dispatcher) {
                context?.close(closedError())
                context?.joinCalls()
            }.also { it.invokeOnCompletion { closeQuickJsDispatcher(dispatcher) } }
        }
        failed.forEach { it.completeExceptionally(closedError()) }
        // On a real dispatcher, so that the grace period is real time whatever the caller's dispatcher is.
        withContext(Dispatchers.Default) { withTimeoutOrNull(gracePeriod) { cleanUp.join() } }
    }

    private suspend inline fun <reified T> call(method: String, vararg args: JsonElement): T {
        val result = callForJson(method, JsonArray(args.toList()))
        return try {
            json.decodeFromJsonElement(result)
        } catch (e: IllegalArgumentException) { // SerializationException is one
            throw unreadableOutput(pluginId, e)
        }
    }

    /** The call runs in [scope], because its caller must not wait for a thread that native work holds. */
    private suspend fun callForJson(method: String, args: JsonArray): JsonElement {
        val result = CompletableDeferred<JsonElement>()
        val job = synchronized(lock) {
            if (closed) throw closedError()
            if (stuck) throw stuckError()
            val dispatcher = dispatcher ?: singleThreadQuickJsDispatcher("lnreader-$pluginId").also { dispatcher = it }
            waiting += result
            scope.launch(dispatcher) {
                try {
                    result.complete(callOnThread(method, args))
                } catch (e: CancellationException) {
                    result.completeExceptionally(e)
                } catch (e: LnPluginException) {
                    result.completeExceptionally(e)
                } catch (t: Throwable) {
                    val error = pluginError("$pluginId failed: $t", t)
                    context?.close(error)
                    result.completeExceptionally(error)
                }
            }
        }
        try {
            return result.await()
        } finally {
            synchronized(lock) { waiting -= result }
            job.cancel()
        }
    }

    // The time limit starts on the plugin's thread, so it uses real time whatever the caller's dispatcher is.
    private suspend fun callOnThread(method: String, args: JsonArray): JsonElement =
        withTimeoutOrNull(callTimeout) { openContext().call(method, args) }
            ?: throw LnPluginException("$pluginId took longer than $callTimeout")

    private fun openContext(): LnPluginContext {
        if (closed) throw closedError()
        return context?.takeIf { it.isOpen }
            ?: LnPluginContext(pluginId, code, fetcher, storage, evalTimeout, json, ::watch).also { context = it }
    }

    /**
     * Runs one evaluation and what follows from it. QuickJs cannot interrupt native work such as a regular expression,
     * so when [work] outlasts the limit, everyone who waits is let go. Fails when it ends too late for them; [work]
     * gets a function that checks this in between.
     */
    private fun watch(work: (checkWanted: () -> Unit) -> Unit) {
        val evaluation = Any()
        synchronized(lock) { running = evaluation }
        val watchdog = scope.launch {
            delay(evalTimeout + gracePeriod)
            giveUp(evaluation)
        }
        var late: LnPluginException? = null
        try {
            work { synchronized(lock) { lateError() }?.let { throw it } }
        } finally {
            watchdog.cancel()
            synchronized(lock) {
                running = null
                late = lateError()
                // A new call can only start when this thread is free, and the context is closed before that.
                stuck = false
            }
        }
        late?.let { throw it }
    }

    private fun lateError() = if (closed) closedError() else if (stuck) stuckError() else null

    private fun giveUp(evaluation: Any) {
        val failed = synchronized(lock) {
            if (running !== evaluation) return
            stuck = true
            waiting.toList()
        }
        failed.forEach { it.completeExceptionally(stuckError()) }
    }

    private fun stuckError() = LnPluginException("$pluginId stopped responding")

    private fun closedError() = LnPluginException("$pluginId was closed")
}
