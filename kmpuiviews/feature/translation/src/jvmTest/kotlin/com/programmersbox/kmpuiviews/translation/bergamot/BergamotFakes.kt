package com.programmersbox.kmpuiviews.translation.bergamot

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

internal const val TEST_RECORDS_URL = "https://settings.test/records"
internal const val TEST_ATTACHMENT_BASE = "https://cdn.test/"

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** A fake attachment: [bytes] served at `TEST_ATTACHMENT_BASE + location`; [hash] defaults to the real sha256. */
internal class FakeFile(
    val from: String,
    val to: String,
    val type: String,
    val bytes: ByteArray,
    val version: String = "1.0",
    val hash: String = sha256Hex(bytes),
    val filter: String = "",
) {
    val location = "loc/$from$to-$version-$type.bin"
}

/** Three files (model, lex, vocab) for one pair, [size] bytes each. */
internal fun fakePair(from: String, to: String, size: Int): List<FakeFile> =
    listOf("model", "lex", "vocab").map { type -> FakeFile(from, to, type, ByteArray(size) { (it + type.length).toByte() }) }

internal fun recordsJson(files: List<FakeFile>): String = files.joinToString(",", prefix = "{\"data\":[", postfix = "]}") {
    """{"fromLang":"${it.from}","toLang":"${it.to}","version":"${it.version}","fileType":"${it.type}","filter_expression":"${it.filter}",""" +
            """"attachment":{"hash":"${it.hash}","size":${it.bytes.size},"location":"${it.location}","filename":"x","mimetype":"application/octet-stream"}}"""
}

/**
 * Serves [files] and their index. [failures] maps a location to how many requests fail with 500 before it succeeds.
 * A location in [gates] sends half its body, then waits for the gate before sending the rest.
 */
internal class FakeServer(
    var files: List<FakeFile>,
    val failures: MutableMap<String, Int> = mutableMapOf(),
    var indexBody: () -> String = { recordsJson(files) },
) {
    val requests = mutableListOf<String>()
    val gates = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val writers = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun close() = writers.cancel()

    val client = HttpClient(MockEngine { request ->
        val url = request.url.toString()
        synchronized(requests) { requests += url }
        if (url == TEST_RECORDS_URL) return@MockEngine respond(indexBody())
        val file = files.firstOrNull { TEST_ATTACHMENT_BASE + it.location == url }
            ?: return@MockEngine respond("", HttpStatusCode.NotFound)
        val left = synchronized(failures) { failures[file.location] ?: 0 }
        if (left > 0) {
            synchronized(failures) { failures[file.location] = left - 1 }
            return@MockEngine respond("boom", HttpStatusCode.InternalServerError)
        }
        val gate = gates[file.location] ?: return@MockEngine respond(ByteReadChannel(file.bytes), HttpStatusCode.OK)
        // writer {} ties the job to the body: once the client cancels the body, the failed write ends the job and
        // cancels the channel, like a server whose client hung up, instead of escaping as an uncaught exception.
        val body = writers.writer(autoFlush = true) {
            val half = file.bytes.size / 2
            channel.writeFully(file.bytes, 0, half)
            gate.await()
            channel.writeFully(file.bytes, half, file.bytes.size)
        }.channel
        respond(body, HttpStatusCode.OK)
    }) { installBergamotTimeouts() }

    fun index(cacheFile: java.io.File? = null) =
        BergamotIndex(client, cacheFile = cacheFile, recordsUrl = TEST_RECORDS_URL, attachmentBase = TEST_ATTACHMENT_BASE)
}

internal class FakeRuntime(
    override val isSupported: Boolean = true,
    installed: Boolean = false,
) : BergamotRuntime {
    /** Tests set it to model a library installed or removed outside the code under test. */
    override val installed = MutableStateFlow(installed)
    var installs = 0
    var uninstalls = 0
    var translates = 0

    /** True after a successful load in this run; tests set it to model a library that was used. */
    override var isLoaded: Boolean = false
    override val libraryBytes: Long? = if (isSupported) 7_000_000L else null
    override suspend fun isInstalled() = installed.value
    override suspend fun install(onBytes: (done: Long, total: Long) -> Unit) {
        installs++
        onBytes(libraryBytes!!, libraryBytes)
        installed.value = true
    }

    override suspend fun uninstall() {
        uninstalls++
        installed.value = false
    }

    override suspend fun translate(text: String, model: BergamotModelFiles): String {
        translates++
        isLoaded = true
        return "[$text|${model.key}]"
    }
    override suspend fun release(directionKey: String) {}
}
