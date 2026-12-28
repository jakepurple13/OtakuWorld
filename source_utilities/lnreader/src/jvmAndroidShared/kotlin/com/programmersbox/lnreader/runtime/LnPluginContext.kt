package com.programmersbox.lnreader.runtime

import app.cash.zipline.EngineApi
import app.cash.zipline.InterruptHandler
import app.cash.zipline.QuickJs
import app.cash.zipline.QuickJsException
import com.programmersbox.jsextensionloader.JsEvalDeadline
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import java.nio.charset.Charset
import java.util.TimeZone
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Requests of one plugin that run at once, as many as a browser sends to one site. */
internal const val MAX_PARALLEL_REQUESTS = 6

/** Caps one plugin's QuickJs heap. */
private const val JS_MEMORY_LIMIT = 128L * 1024 * 1024

/** A script is stopped here, because QuickJs can crash the process when a script carries on with a full heap. */
private const val JS_MEMORY_STOP = 96L * 1024 * 1024

/** Added to the heap of a script that is being stopped. */
private const val JS_STOP_HEADROOM = 8L * 1024 * 1024

/**
 * One QuickJs context with the plugin loaded in it. Only used on the plugin's thread.
 *
 * Zipline can only evaluate text, so the bundled script queues [LnEvent]s for what it needs from Kotlin. After each
 * evaluation the events are read and the work is done in the scope of the plugin call that asked for it.
 *
 * Each evaluation runs in [watch], which fails when nobody waits for its result any more.
 *
 * Errors of the plugin itself settle the call. An evaluation only fails when it was stopped or the script broke, so
 * the context is closed then.
 */
@OptIn(EngineApi::class)
internal class LnPluginContext(
    private val pluginId: String,
    code: String,
    private val fetcher: LnFetcher,
    private val storage: LnStorage,
    private val evalTimeout: Duration,
    private val json: Json,
    private val watch: (evaluate: () -> Any?) -> Any?,
) {
    /** [work] holds the running requests and timers by their event id. */
    private class Call(val scope: CoroutineScope, val result: CompletableDeferred<JsonElement>) {
        val work = mutableMapOf<Int, Job>()
    }

    private val quickJs = QuickJs.create()
    private val calls = mutableMapOf<Int, Call>()
    private val requests = Semaphore(MAX_PARALLEL_REQUESTS)
    private var nextCallId = 1

    private val deadline = JsEvalDeadline(evalTimeout)
    private var stopReason: String? = null
    private var nextMemoryCheck = TimeSource.Monotonic.markNow()

    var isOpen = true
        private set

    init {
        try {
            quickJs.memoryLimit = JS_MEMORY_LIMIT
            quickJs.interruptHandler = InterruptHandler(::shouldStop)
            eval(LnRuntimeScript.source, LnRuntimeScript.FILE_NAME)
            val stored = buildJsonObject { storage.keys().forEach { put(it, storage.get(it)) } }
            // LNReader builds this function with `Function(…)`, which Zipline's QuickJs does not support.
            val plugin = "function (require, module) { const exports = module.exports = {};\n$code;\nreturn exports.default; }"
            eval("__ln.load($plugin, ${quote(stored.toString())}, ${quote(TimeZone.getDefault().id)})")
        } catch (t: Throwable) {
            close(LnPluginException("$pluginId could not be loaded"))
            throw t
        }
    }

    suspend fun call(method: String, args: JsonArray): JsonElement = coroutineScope {
        val id = nextCallId++
        val call = Call(this, CompletableDeferred())
        calls[id] = call
        try {
            run("__ln.start($id, ${quote(method)}, ${quote(args.toString())})")
            call.result.await()
        } finally {
            calls -= id
            coroutineContext.cancelChildren()
            endCall(id)
        }
    }

    /** Frees the context and fails the running calls with [error]. */
    fun close(error: LnPluginException) {
        if (!isOpen) return
        isOpen = false
        calls.values.forEach { it.result.completeExceptionally(error) }
        quickJs.close()
    }

    /** Waits until calls that [close] failed have cleaned up. */
    suspend fun joinCalls() = calls.values.map { it.scope.coroutineContext.job }.joinAll()

    /** Runs in a `finally`, so it must not throw and replace the outcome of the call. */
    private fun endCall(id: Int) {
        try {
            run("__ln.endCall($id)")
        } catch (e: LnPluginException) {
            log("could not end a call: ${e.message}")
        }
    }

    private fun eval(script: String, fileName: String = pluginId): Any? = try {
        watch { deadline.guard { quickJs.evaluate(script, fileName) } }
    } catch (e: QuickJsException) {
        val error = LnPluginException(stopReason ?: e.message?.ifBlank { null } ?: "$pluginId failed")
        error.initCause(e)
        close(error)
        throw error
    } catch (e: LnPluginException) {
        close(e)
        throw e
    }

    /** QuickJs asks this every few thousand steps. */
    private fun shouldStop(): Boolean {
        val reason = stopReason ?: when {
            deadline.poll() -> "$pluginId was stopped because it ran for more than $evalTimeout"
            isMemoryLow() -> "$pluginId was stopped because it used too much memory"
            else -> return false
        }
        stopReason = reason
        // The error that stops a script needs memory. Without it QuickJs throws null, which the script can catch.
        quickJs.memoryLimit = JS_MEMORY_LIMIT + JS_STOP_HEADROOM
        return true
    }

    /** Measuring walks the whole heap, so it takes at most a fifth of the time. */
    private fun isMemoryLow(): Boolean {
        if (nextMemoryCheck.hasNotPassedNow()) return false
        val start = TimeSource.Monotonic.markNow()
        val used = quickJs.memoryUsage.memoryAllocatedSize
        nextMemoryCheck = TimeSource.Monotonic.markNow() + maxOf(10.milliseconds, start.elapsedNow() * 4)
        return used > JS_MEMORY_STOP
    }

    /** Evaluates [script], lets the plugin run until it waits for something, and starts the work it asked for. */
    private fun run(script: String) {
        if (!isOpen) return
        val events = eval("$script; __ln.takeEvents()")
        val batch = try {
            json.parseToJsonElement(events as? String ?: "").jsonArray
        } catch (e: IllegalArgumentException) {
            throw unreadableOutput(pluginId, e)
        }
        // One bad event must not lose the others, which can belong to other calls.
        batch.forEach { event ->
            try {
                handle(json.decodeFromJsonElement(event))
            } catch (e: IllegalArgumentException) {
                log("dropped an event: ${e.message}")
                val call = ((event as? JsonObject)?.get("call") as? JsonPrimitive)?.intOrNull
                calls[call]?.result?.completeExceptionally(unreadableOutput(pluginId, e))
            }
        }
    }

    private fun handle(event: LnEvent) {
        when (event) {
            is LnEvent.Request -> start(event) { fetch(event) }
            is LnEvent.Timer -> start(event) {
                delay(event.delay)
                "{}"
            }

            is LnEvent.Abort -> calls.values.forEach { it.work.remove(event.id)?.cancel() }
            is LnEvent.Store -> try {
                if (event.value == null) storage.remove(event.key) else storage.set(event.key, event.value)
            } catch (e: Exception) {
                log("could not save ${event.key}: $e")
            }

            is LnEvent.Log -> log("${event.level}: ${event.message}")
            is LnEvent.Settled -> calls[event.call]?.result?.run {
                if (event.error == null) complete(event.value)
                else completeExceptionally(LnPluginException(event.error.message, event.error.code))
            }
        }
    }

    private fun start(event: LnEvent.Work, resultJson: suspend () -> String) {
        val call = calls[event.call] ?: return
        call.work[event.id] = call.scope.launch {
            val result = resultJson()
            call.work -= event.id
            run("__ln.settle(${event.id}, ${quote(result)})")
        }
    }

    private suspend fun fetch(request: LnEvent.Request): String = requests.withPermit {
        withContext(Dispatchers.IO) {
            try {
                val charset = request.charset?.let { Charset.forName(it) }
                val body = request.body?.let { if (request.base64) Base64.decode(it) else it.encodeToByteArray() }
                val response = fetcher.fetch(LnRequest(request.url, request.method, request.headers, body))
                json.encodeToString(response.toResult(charset))
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                buildJsonObject { put("error", e.message ?: e.toString()) }.toString()
            }
        }
    }

    /** The body crosses as text when [charset] is known or that loses nothing, and as base64 otherwise. */
    private fun LnResponse.toResult(charset: Charset?): LnFetchResult {
        val text = if (charset != null) String(body, charset)
        else runCatching { body.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
        return LnFetchResult(
            status = status,
            statusText = statusText,
            url = url,
            headers = headers.map { (name, value) -> listOf(name, value) },
            body = text ?: Base64.encode(body),
            base64 = text == null,
        )
    }

    private fun quote(text: String): String = json.encodeToString(text)

    private fun log(message: String) = println("LNReader $pluginId $message")
}

internal fun unreadableOutput(pluginId: String, cause: Throwable) =
    LnPluginException("$pluginId returned something that could not be read").apply { initCause(cause) }
