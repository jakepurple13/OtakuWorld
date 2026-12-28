package com.programmersbox.lnreader.runtime

import app.cash.zipline.EngineApi
import app.cash.zipline.QuickJs
import app.cash.zipline.QuickJsException
import com.programmersbox.jsextensionloader.JsEvalDeadline
import com.programmersbox.jsextensionloader.closeQuickJsDispatcher
import com.programmersbox.jsextensionloader.singleThreadQuickJsDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Caps one plugin's QuickJs heap. */
private const val JS_MEMORY_LIMIT = 128L * 1024 * 1024

/** Longest a single evaluate() may run before QuickJs interrupts it. */
private val JS_EVAL_TIMEOUT = 30.seconds

/**
 * Runs one LNReader plugin in its own QuickJs context and thread, both made on the first call.
 *
 * Zipline can only evaluate text, so the bundled script queues [LnEvent]s for what it needs from Kotlin. After each
 * evaluation the events are read and the work is done in the scope of the plugin call that asked for it.
 */
@OptIn(EngineApi::class)
class LnPluginRuntime(
    private val pluginId: String,
    private val code: String,
    private val fetcher: LnFetcher,
    private val storage: LnStorage,
    private val callTimeout: Duration = 60.seconds,
) {
    private class Call(val scope: CoroutineScope, val result: CompletableDeferred<JsonElement>)

    private val json = Json { ignoreUnknownKeys = true }
    private val dispatcher = lazy { singleThreadQuickJsDispatcher("lnreader-$pluginId") }
    private val deadline = JsEvalDeadline(JS_EVAL_TIMEOUT)
    private val closed = AtomicBoolean(false)

    // Only touched on the dispatcher's thread.
    private var quickJs: QuickJs? = null
    private val calls = mutableMapOf<Int, Call>()
    private val work = mutableMapOf<Int, Job>()
    private var nextCallId = 1

    suspend fun info(): LnPluginInfo {
        val info = call("info").jsonObject + ("hasLatest" to JsonPrimitive("showLatestNovels" in code))
        return json.decodeFromJsonElement(JsonObject(info))
    }

    suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> =
        json.decodeFromJsonElement(call("popularNovels", JsonPrimitive(page), JsonPrimitive(latest)))

    suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> =
        json.decodeFromJsonElement(call("searchNovels", JsonPrimitive(term), JsonPrimitive(page)))

    suspend fun parseNovel(path: String): LnNovel =
        json.decodeFromJsonElement(call("parseNovel", JsonPrimitive(path)))

    suspend fun parsePage(path: String, page: String): List<LnChapter> =
        json.decodeFromJsonElement(call("parsePage", JsonPrimitive(path), JsonPrimitive(page)))

    suspend fun parseChapter(path: String): String =
        json.decodeFromJsonElement(call("parseChapter", JsonPrimitive(path)))

    /** Fails the running calls and frees the context. The runtime cannot be used again. */
    suspend fun close() {
        if (closed.getAndSet(true) || !dispatcher.isInitialized()) return
        withContext(NonCancellable + dispatcher.value) {
            calls.values.toList().forEach {
                it.result.completeExceptionally(closedError())
                it.scope.coroutineContext.job.join()
            }
            quickJs?.close()
            quickJs = null
        }
        closeQuickJsDispatcher(dispatcher.value)
    }

    private suspend fun call(method: String, vararg args: JsonElement): JsonElement {
        if (closed.get()) throw closedError()
        // The time limit starts on the plugin's thread, so it uses real time whatever the caller's dispatcher is.
        return try {
            withContext(dispatcher.value) {
                withTimeoutOrNull(callTimeout) { callOnThread(method, JsonArray(args.toList())) }
                    ?: throw LnPluginException("$pluginId took longer than $callTimeout")
            }
        } catch (e: CancellationException) {
            // A dispatcher closed just before the call cancels it, which the caller would not notice.
            currentCoroutineContext().ensureActive()
            throw if (closed.get()) closedError() else e
        }
    }

    private suspend fun callOnThread(method: String, args: JsonArray): JsonElement = coroutineScope {
        if (closed.get()) throw closedError()
        val quickJs = quickJs ?: createContext().also { quickJs = it }
        val id = nextCallId++
        val call = Call(this, CompletableDeferred())
        calls[id] = call
        try {
            quickJs.run("__ln.start($id, ${quote(method)}, ${quote(args.toString())})")
            call.result.await()
        } finally {
            calls -= id
            coroutineContext.cancelChildren()
            quickJs.run("__ln.endCall($id)")
        }
    }

    private fun createContext(): QuickJs {
        val quickJs = QuickJs.create()
        try {
            quickJs.memoryLimit = JS_MEMORY_LIMIT
            quickJs.interruptHandler = deadline
            quickJs.eval(LnRuntimeScript.source, LnRuntimeScript.FILE_NAME)
            val stored = buildJsonObject { storage.keys().forEach { put(it, storage.get(it)) } }
            // LNReader builds this function with `Function(…)`, which Zipline's QuickJs does not support.
            val plugin = "function (require, module) { const exports = module.exports = {};\n$code;\nreturn exports.default; }"
            quickJs.eval("__ln.load($plugin, ${quote(stored.toString())})")
            return quickJs
        } catch (t: Throwable) {
            quickJs.close()
            throw t
        }
    }

    private fun QuickJs.eval(script: String, fileName: String = pluginId): Any? = try {
        deadline.guard { evaluate(script, fileName) }
    } catch (e: QuickJsException) {
        throw LnPluginException(e.message ?: "The plugin failed").initCause(e)
    }

    /** Evaluates [script], lets the plugin run until it waits for something, and starts the work it asked for. */
    private fun QuickJs.run(script: String) {
        val events = eval("$script; __ln.takeEvents()") as String
        json.decodeFromString<List<LnEvent>>(events).forEach { handle(it) }
    }

    private fun QuickJs.handle(event: LnEvent) {
        when (event) {
            is LnEvent.Request -> start(event) { fetch(event) }
            is LnEvent.Timer -> start(event) {
                delay(event.delay)
                "{}"
            }

            is LnEvent.Abort -> work.remove(event.id)?.cancel()
            is LnEvent.Store -> if (event.value == null) storage.remove(event.key) else storage.set(event.key, event.value)
            is LnEvent.Log -> println("LNReader $pluginId ${event.level}: ${event.message}")
            is LnEvent.Settled -> calls[event.call]?.result?.run {
                if (event.error == null) complete(event.value)
                else completeExceptionally(LnPluginException(event.error.message, event.error.code))
            }
        }
    }

    private fun QuickJs.start(event: LnEvent.Work, resultJson: suspend () -> String) {
        val call = calls[event.call] ?: return
        work[event.id] = call.scope.launch {
            try {
                val result = resultJson()
                run("__ln.settle(${event.id}, ${quote(result)})")
            } finally {
                work -= event.id
            }
        }
    }

    private suspend fun fetch(request: LnEvent.Request): String = withContext(Dispatchers.IO) {
        try {
            val body = request.body?.let { if (request.base64) Base64.decode(it) else it.encodeToByteArray() }
            val response = fetcher.fetch(LnRequest(request.url, request.method, request.headers, body))
            json.encodeToString(response.toResult())
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            buildJsonObject { put("error", e.message ?: e.toString()) }.toString()
        }
    }

    /** The body crosses as text when that loses nothing, and as base64 otherwise. */
    private fun LnResponse.toResult(): LnFetchResult {
        val text = runCatching { body.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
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

    private fun closedError() = LnPluginException("$pluginId was closed")
}
