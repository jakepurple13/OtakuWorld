package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.translation.planChain
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/** The model list couldn't be fetched and nothing was cached. The message is shown to the user. */
class BergamotIndexUnavailable(message: String) : IOException(message)

/**
 * A download failure whose message the app wrote (an HTTP status, a damaged file), so it can be shown to the user.
 * Library errors such as Ktor timeouts stay plain [IOException]s with their own text.
 */
class BergamotDownloadError(message: String) : IOException(message)

/** [BergamotModelStore.delete] removed the direction while it was installing. Not a cancellation of the caller. */
class BergamotInstallDeleted(pairKey: String) : IOException("$pairKey was deleted while it was downloading")

/**
 * Bergamot model files on disk under [dir]. A direction (`ja-en`) is one unit: `<dir>/<from>-<to>/` holds its files
 * plus `pair.json`, written last, so a direction is installed only once every file passed its sha256. `index.json`
 * in [dir] is the model list cache (hand [BergamotIndex] `File(dir, "index.json")`).
 *
 * Disk state is read on first use and the model list on the first [route]/[missing]/[targets]; the constructor does
 * neither. [release] is told to unload a direction's model before [delete] removes its files.
 */
class BergamotModelStore(
    private val index: BergamotIndex,
    private val dir: File,
    private val client: HttpClient,
    private val release: suspend (directionKey: String) -> Unit = {},
) {
    private val installedByKey by lazy { MutableStateFlow(readDisk()) }
    private val _installed by lazy { MutableStateFlow(installedByKey.value.values.toList()) }
    private val _installedBytes by lazy { MutableStateFlow(installedByKey.value.values.sumOf { it.sizeBytes }) }

    /** Directions on disk, read lazily. */
    val installed: StateFlow<List<BergamotPair>> get() = _installed.asStateFlow()

    /** Bytes on disk, each file once. */
    val installedBytes: StateFlow<Long> get() = _installedBytes.asStateFlow()

    private val locks = ConcurrentHashMap<String, Mutex>()
    private val running = ConcurrentHashMap<String, Job>()
    private val deleting = ConcurrentHashMap.newKeySet<String>()
    private val publishLock = Any()
    private val indexLock = Mutex()
    private var indexPairs: List<BergamotPair>? = null

    private fun lockFor(key: String) = locks.getOrPut(key) { Mutex() }

    private suspend fun indexOrThrow(): List<BergamotPair> = indexLock.withLock {
        indexPairs ?: try {
            index.pairs().also { indexPairs = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw BergamotIndexUnavailable("Couldn't load the offline model list. Check your connection and retry.").apply { initCause(e) }
        }
    }

    /** Directions for [source] → [target], installed ones first, else from the model list. Null = no route. */
    suspend fun route(source: String, target: String): List<BergamotPair>? {
        val have = installedByKey.value
        planChain(source, target, have.values.toList())?.let { return it }
        val fromIndex = indexOrThrow().filter { it.key !in have }
        return planChain(source, target, have.values + fromIndex)
    }

    /** The directions of [route] not on disk. Empty when all are present. Null = no route. */
    suspend fun missing(source: String, target: String): List<BergamotPair>? {
        val have = installedByKey.value
        return route(source, target)?.filter { it.key !in have }
    }

    /** Fetches every file of [pair], checks sha256, writes the manifest last. Concurrent calls for one direction fetch once. */
    suspend fun install(pair: BergamotPair, onBytes: (Long) -> Unit) {
        lockFor(pair.key).withLock {
            if (pair.key in deleting) throw BergamotInstallDeleted(pair.key)
            if (pair.key in installedByKey.value) return
            coroutineScope {
                val job = launch(Dispatchers.IO, start = CoroutineStart.LAZY) { installPair(pair, onBytes) }
                running[pair.key] = job
                try {
                    job.start()
                    job.join()
                } finally {
                    running.remove(pair.key, job)
                }
                // join() rethrows when the caller itself is cancelled, so reaching here cancelled means delete() did it.
                if (job.isCancelled) throw BergamotInstallDeleted(pair.key)
            }
        }
    }

    /** Cancels an in-flight install of [pairKey], has the runtime release it, then removes its files. */
    suspend fun delete(pairKey: String) {
        deleting += pairKey
        try {
            running[pairKey]?.cancelAndJoin()
            release(pairKey)
            withContext(Dispatchers.IO) {
                lockFor(pairKey).withLock {
                    publish { it - pairKey }
                    File(dir, pairKey).deleteRecursively()
                }
            }
        } finally {
            deleting -= pairKey
        }
    }

    /** Model files for each step of [source] → [target], installed directions only. Null if any is missing. */
    fun filesFor(source: String, target: String): List<BergamotModelFiles>? {
        val chain = planChain(source, target, installedByKey.value.values.toList()) ?: return null
        return chain.map { modelFiles(it) ?: return null }
    }

    /** Codes that some other language can be translated into, over the model list and what is installed. */
    suspend fun targets(): List<String> {
        val have = installedByKey.value
        val pairs = have.values + indexOrThrow().filter { it.key !in have }
        val langs = pairs.flatMap { listOf(it.from, it.to) }.toSet()
        return langs.filter { t -> langs.any { s -> s != t && planChain(s, t, pairs) != null } }.sorted()
    }

    /** Read-modify-write of the installed map plus the flows derived from it, as one step across directions. */
    private fun publish(change: (Map<String, BergamotPair>) -> Map<String, BergamotPair>) = synchronized(publishLock) {
        val map = change(installedByKey.value)
        installedByKey.value = map
        _installed.value = map.values.toList()
        _installedBytes.value = map.values.sumOf { it.sizeBytes }
    }

    /** The sha256 in the name pins the content; Marian picks the vocab loader by extension, so vocabs keep `.spm`. */
    private fun fileFor(file: BergamotFile): File {
        val extension = if (file.type.endsWith("vocab")) "spm" else "bin"
        return File(File(dir, file.pair), "${file.type}-${file.sha256.take(16)}.$extension")
    }

    private fun modelFiles(pair: BergamotPair): BergamotModelFiles? {
        val byType = pair.files.associateBy { it.type }
        val model = byType["model"] ?: return null
        val src = byType["srcvocab"] ?: byType["vocab"] ?: return null
        val trg = byType["trgvocab"] ?: byType["vocab"] ?: return null
        return BergamotModelFiles(
            key = pair.key,
            model = fileFor(model),
            lex = byType["lex"]?.let(::fileFor),
            srcVocab = fileFor(src),
            trgVocab = fileFor(trg),
        )
    }

    /** Fetches each missing file of [pair] to `.part`, checks its sha256, renames it, then writes the manifest. */
    private suspend fun installPair(pair: BergamotPair, onBytes: (Long) -> Unit) {
        File(dir, pair.key).mkdirs()
        for (file in pair.files) {
            val dest = fileFor(file)
            if (dest.isFile) { // finished by an earlier, interrupted attempt; the name pins its sha256
                onBytes(file.sizeBytes)
                continue
            }
            val part = File(dest.path + ".part")
            try {
                val sha256 = fetch(file.url, part, onBytes)
                if (sha256 != file.sha256) throw BergamotDownloadError("The downloaded ${file.type} file is damaged. Try again.")
                if (!part.renameTo(dest)) throw BergamotDownloadError("Couldn't save ${dest.name}")
            } finally {
                part.delete()
            }
        }
        File(File(dir, pair.key), MANIFEST).writeText(json.encodeToString(BergamotPair.serializer(), pair))
        publish { it + (pair.key to pair) }
    }

    /** Streams [url] into [part]; returns its sha256 as lowercase hex. */
    private suspend fun fetch(url: String, part: File, onBytes: (Long) -> Unit): String =
        client.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) throw BergamotDownloadError("Download failed (HTTP ${response.status.value})")
            val channel = response.bodyAsChannel()
            val digest = MessageDigest.getInstance("SHA-256")
            part.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = channel.readAvailable(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    onBytes(read.toLong())
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }

    private fun readDisk(): Map<String, BergamotPair> = dir.listFiles().orEmpty()
        .mapNotNull { pairDir ->
            val manifest = File(pairDir, MANIFEST).takeIf { it.isFile } ?: return@mapNotNull null
            runCatching { json.decodeFromString(BergamotPair.serializer(), manifest.readText()) }.getOrNull()
                ?.takeIf { pair -> pair.files.all { fileFor(it).isFile } }
        }
        .associateBy { it.key }

    private companion object {
        const val MANIFEST = "pair.json"
        val json = Json { ignoreUnknownKeys = true }
    }
}
