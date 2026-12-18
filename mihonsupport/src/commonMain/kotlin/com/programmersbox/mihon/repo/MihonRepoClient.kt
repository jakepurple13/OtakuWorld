package com.programmersbox.mihon.repo

import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSources
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.mihon.MihonLib
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.concurrent.Volatile

@OptIn(ExperimentalSerializationApi::class)
class MihonRepoClient(private val httpClient: HttpClient) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Lenient decoder for proto3-JSON index_v2 payloads (quoted int64, enum names, unknown enum values). */
    private val v2Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val mutex = Mutex()

    /** Repo base URL -> signing key fingerprint. Guarded by [mutex]. */
    private var keysByRepo: Map<String, String> = emptyMap()

    /** Immutable copy of [keysByRepo], readable without suspending. */
    @Volatile
    private var keysByRepoSnapshot: Map<String, String> = emptyMap()

    /** Immutable copy of the fingerprints in [keysByRepo], readable without suspending. */
    @Volatile
    private var keySnapshot: Set<String> = emptySet()

    /** Repo base URL -> signing key fingerprint, as of the most recent [fetch]. Persist it for [restoreSigningKeys]. */
    val signingKeysByRepo: Map<String, String> get() = keysByRepoSnapshot

    /**
     * Seeds keys persisted by an earlier run, so a repo that cannot be reached on this start keeps its key in the
     * next [fetch] instead of its extensions loading as untrusted. Ignored once keys are known; [fetch] still drops
     * repos that are no longer configured.
     */
    suspend fun restoreSigningKeys(keys: Map<String, String>) {
        mutex.withLock {
            if (keysByRepo.isNotEmpty()) return
            keysByRepo = keys
            keysByRepoSnapshot = keys
            keySnapshot = keys.values.toSet()
        }
    }

    /**
     * Signing key fingerprints for the repos in the most recent [fetch] call. A repo that failed
     * in that call keeps its previously cached key; repos not in that call are dropped.
     */
    val signingKeys: Set<String> get() = keySnapshot

    suspend fun fetch(urls: List<String>): List<KmpRemoteSources> {
        val bases = urls.map(::normalize).filter { it.isNotEmpty() }.distinct().filter {
            // Plain http would let a network attacker inject a signing key that marks extensions trusted.
            it.startsWith("https://", ignoreCase = true).also { ok -> if (!ok) println("Ignoring non-https Mihon repo: $it") }
        }
        val results = coroutineScope {
            bases.map { base -> async { fetchRepo(base) } }.awaitAll()
        }
        mutex.withLock {
            val updated = mutableMapOf<String, String>()
            bases.forEachIndexed { index, base ->
                val key = results[index]?.fingerprint ?: keysByRepo[base]
                if (key != null) updated[base] = key
            }
            keysByRepo = updated
            keysByRepoSnapshot = updated.toMap()
            keySnapshot = updated.values.toSet()
        }
        return results.filterNotNull().flatMap { it.sources }
    }

    /**
     * [rawCount] is the index size before the supported-version filter; [fingerprint] is null when the repo has none.
     * [name] is the index's own name (index_v2 only).
     */
    private data class RepoFetch(
        val fingerprint: String?,
        val rawCount: Int,
        val sources: List<KmpRemoteSources>,
        val name: String = "",
    )

    /** Returns null when the repo could not be fetched or parsed. Cancellation is rethrown. */
    private suspend fun fetchRepo(base: String): RepoFetch? = try {
        val read = if (isIndexLink(base)) {
            fetchIndexV2(base, repoKey = null)
        } else {
            readIndex(base, json.decodeFromString<MihonRepo>(getText("$base/repo.json")))
        }
        read.also { requireNotNull(it.fingerprint) { "$base has no signing key" } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    private suspend fun readIndex(base: String, repo: MihonRepo): RepoFetch {
        val indexV2 = repo.indexV2
        return if (indexV2 != null) fetchIndexV2(indexV2, repo.meta.signingKeyFingerprint) else fetchLegacy(base, repo)
    }

    /**
     * Classifies a single repo link without touching signing-key state. Cloudstream (`pluginLists`), non-object
     * `repo.json`, undecodable indexes, and Aniyomi (unsupported extension versions only) repos come back as
     * [RepoCheck.NotThisFormat]. A repo with no signing key is [RepoCheck.Failed], since [fetch] drops it.
     */
    suspend fun check(url: String): RepoCheck {
        val base = normalize(url)
        if (!base.startsWith("https://", ignoreCase = true)) return RepoCheck.Failed("Only https links are supported")
        return try {
            if (isIndexLink(base)) {
                val read = fetchIndexV2(base, repoKey = null)
                return when {
                    read.rawCount > 0 && read.sources.isEmpty() -> RepoCheck.NotThisFormat
                    read.fingerprint == null -> RepoCheck.Failed("Repo has no signing key")
                    else -> RepoCheck.Found(read.name.ifBlank { base }, read.sources)
                }
            }
            val text = getText("$base/repo.json")
            val root = json.parseToJsonElement(text) as? JsonObject ?: return RepoCheck.NotThisFormat
            if ("pluginLists" in root || "meta" !in root) return RepoCheck.NotThisFormat
            val repo = json.decodeFromString<MihonRepo>(text)
            val read = readIndex(base, repo)
            when {
                read.rawCount > 0 && read.sources.isEmpty() -> RepoCheck.NotThisFormat
                // fetch drops unsigned repos, so the sheet must not report them as working.
                read.fingerprint == null -> RepoCheck.Failed("Repo has no signing key")
                else -> RepoCheck.Found(repo.meta.name, read.sources)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IndexFormatException) {
            RepoCheck.NotThisFormat
        } catch (e: Exception) {
            RepoCheck.Failed(e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName ?: "Could not read repo")
        }
    }

    private suspend fun fetchLegacy(base: String, repo: MihonRepo): RepoFetch {
        val index = getText("$base/index.min.json").let { decodeIndex { json.decodeFromString<List<MihonIndexEntry>>(it) } }
        return RepoFetch(
            fingerprint = repo.meta.signingKeyFingerprint,
            rawCount = index.size,
            sources = index
                .filter { MihonLib.isSupported(MihonLib.libVersion(it.version)) }
                .map { it.toRemote(base) },
        )
    }

    /** index_v2: protobuf or proto3-JSON, optionally gzipped; the extension list is inline or behind a URL. */
    private suspend fun fetchIndexV2(indexV2: String, repoKey: String?): RepoFetch {
        val indexBytes = getBytes(requireHttps(indexV2))
        val index = decodeIndex {
            if (isJson(indexBytes)) {
                v2Json.decodeFromString<V2IndexJson>(indexBytes.decodeToString()).toIndex()
            } else {
                ProtoBuf.decodeFromByteArray<V2Index>(indexBytes)
            }
        }
        val extensions = when (val ext = index.extensions) {
            is V2InlineList -> ext.extensionList
            is V2ListUrl -> {
                val listBytes = getBytes(requireHttps(ext.extensionListUrl))
                decodeIndex {
                    if (isJson(listBytes)) {
                        v2Json.decodeFromString<V2ExtensionList>(listBytes.decodeToString())
                    } else {
                        ProtoBuf.decodeFromByteArray<V2ExtensionList>(listBytes)
                    }
                }
            }
            null -> V2ExtensionList()
        }
        val fingerprint = repoKey?.takeIf { it.isNotBlank() }
            ?: index.signingKey.takeIf { it.isNotBlank() }
        return RepoFetch(
            fingerprint = fingerprint,
            rawCount = extensions.extensions.size,
            sources = extensions.extensions
                .filter { MihonLib.isSupported(it.extensionLib.toDoubleOrNull()) }
                .map { it.toRemote() },
            name = index.name,
        )
    }

    /**
     * True when the link names an index file (e.g. Keiyoushi's `.../repo/index.json`) rather than a repo folder with a
     * `repo.json`. [normalize] has already stripped `repo.json` and `index.min.json`, so any remaining file name counts.
     */
    private fun isIndexLink(base: String): Boolean =
        base.substringAfter("://").substringAfterLast('/', "").contains('.')

    /** Thrown when an index downloaded fine but is not in a shape this client can decode. */
    private class IndexFormatException(cause: Throwable) : Exception(cause.message, cause)

    /** kotlinx decoders report malformed input as [IllegalArgumentException] (incl. `SerializationException`). */
    private inline fun <T> decodeIndex(block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw IndexFormatException(e)
    }

    private fun requireHttps(url: String): String = url.trim().also {
        // Same rule as repo URLs: a plain-http index could inject a signing key or APK links.
        require(it.startsWith("https://", ignoreCase = true)) { "Ignoring non-https Mihon index: $it" }
    }

    /** A proto3-JSON payload starts with `{`; a protobuf `Index`/`ExtensionList` never does (0x7b is not a valid tag here). */
    private fun isJson(bytes: ByteArray): Boolean =
        bytes.firstOrNull { it.toInt().toChar() !in " \t\r\n" } == '{'.code.toByte()

    private suspend fun getText(url: String): String {
        val response = httpClient.get(url)
        check(response.status.isSuccess()) { "GET $url -> ${response.status}" }
        return response.bodyAsText()
    }

    /** Fetches [url], gunzipping the body when it carries the gzip magic. */
    private suspend fun getBytes(url: String): ByteArray {
        val response = httpClient.get(url)
        check(response.status.isSuccess()) { "GET $url -> ${response.status}" }
        val bytes = response.readRawBytes()
        return if (isGzip(bytes)) gunzip(bytes) else bytes
    }

    private fun MihonIndexEntry.toRemote(base: String) = KmpRemoteSources(
        name = name.removePrefix("Tachiyomi: "),
        packageName = pkg,
        version = version,
        iconUrl = "$base/icon/$pkg.png",
        downloadLink = "$base/apk/$apk",
        sources = sources.map { KmpSources(name = it.name, baseUrl = it.baseUrl, version = version) },
        lang = lang,
        nsfw = nsfw == 1,
    )

    private fun V2Extension.toRemote() = KmpRemoteSources(
        name = name,
        packageName = packageName,
        version = versionName,
        iconUrl = resources?.iconUrl.orEmpty(),
        downloadLink = resources?.apkUrl.orEmpty(),
        sources = sources.map { KmpSources(name = it.name, baseUrl = it.homeUrl, version = versionName) },
        lang = sources.map { it.language }.filter { it.isNotBlank() }.distinct().let {
            when (it.size) {
                0 -> ""
                1 -> it.single()
                else -> "all"
            }
        },
        nsfw = contentWarning == V2ContentWarning.CONTENT_WARNING_NSFW,
    )

    companion object {
        fun normalize(url: String): String = url.trim()
            .removeSuffix("/index.min.json")
            .removeSuffix("/repo.json")
            .trimEnd('/')
    }
}
