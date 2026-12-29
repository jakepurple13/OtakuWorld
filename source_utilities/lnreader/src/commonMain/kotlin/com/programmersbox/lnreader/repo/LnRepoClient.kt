package com.programmersbox.lnreader.repo

import com.programmersbox.jsextensionloader.SemVerCompare
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSources
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.lnreader.LnLanguages
import com.programmersbox.lnreader.LnUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.Url
import io.ktor.http.isSecure
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.io.readString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.concurrent.Volatile

private const val MAX_INDEX_BYTES = 10L * 1024 * 1024

class LnRepoClient(private val httpClient: HttpClient) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    /** downloadLink -> (repo key, plugin). Replaced wholesale by each [fetch]. */
    @Volatile
    private var pluginsByLink: Map<String, Pair<String, LnPluginEntry>> = emptyMap()

    /**
     * Fetches every https repo in [urls] and returns its plugins, each one once per repo key with its newest version.
     * A repo that fails or has another format is skipped without affecting the others. Cancellation is rethrown.
     */
    suspend fun fetch(urls: List<String>): List<KmpRemoteSources> {
        val repoUrls = urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val repos = coroutineScope {
            repoUrls.map { url -> async { lnRepoKey(url) to fetchRepo(url) } }.awaitAll()
        }
        val links = mutableMapOf<String, Pair<String, LnPluginEntry>>()
        val remotes = repos.groupBy({ it.first }, { it.second }).flatMap { (key, entries) ->
            entries.flatten().newest()
                .distinctBy { it.url }
                .filter { it.url !in links }
                .onEach { links[it.url] = key to it }
                .map { it.toRemote(key) }
        }
        pluginsByLink = links
        return remotes
    }

    /**
     * Looks up a plugin from the last [fetch] by its `downloadLink`. The first element is the [lnRepoKey] of the repo
     * that lists it.
     */
    fun pluginFor(downloadLink: String): Pair<String, LnPluginEntry>? = pluginsByLink[downloadLink]

    /** Classifies a single repo link without touching [pluginFor] state. */
    suspend fun check(url: String): RepoCheck {
        val link = url.trim()
        return try {
            val entries = loadIndex(link) ?: return RepoCheck.NotThisFormat
            val name = githubRepo(link)?.let { "${it.owner}/${it.name}" } ?: Url(link).host
            RepoCheck.Found(name, entries.newest().map { it.toRemote(lnRepoKey(link)) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RepoCheck.Failed(e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName ?: "Could not read repo")
        }
    }

    private suspend fun fetchRepo(url: String): List<LnPluginEntry> = try {
        loadIndex(url).orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        println("LnRepoClient: $url: ${e.message}")
        emptyList()
    }

    /** The usable plugins at [url], or null if it is not an LNReader index. Throws if it cannot be read. */
    private suspend fun loadIndex(url: String): List<LnPluginEntry>? {
        // Plugins are downloaded from these entries and executed, so plain http is refused.
        require(url.isHttps()) { "Only https links are supported" }
        val plugins = (json.parseToJsonElement(getText(url)) as? JsonArray)?.filter { it.isPlugin() }
        if (plugins.isNullOrEmpty()) return null
        return plugins.mapNotNull { it.toEntry() }.filter { it.url.isHttps() && isSafePluginId(it.id) }
    }

    private fun JsonElement.isPlugin() = this is JsonObject && keys.containsAll(PLUGIN_KEYS)

    private fun JsonElement.toEntry(): LnPluginEntry? = try {
        json.decodeFromJsonElement<LnPluginEntry>(this)
    } catch (e: SerializationException) {
        println("LnRepoClient: dropped a plugin: ${e.message}")
        null
    }

    private suspend fun getText(url: String): String = httpClient.prepareGet(url).execute { response ->
        check(response.status.isSuccess()) { "GET $url -> ${response.status}" }
        check(response.request.url.protocol.isSecure()) { "$url leads to a link that is not https" }
        val body = response.bodyAsChannel().readBuffer(MAX_INDEX_BYTES + 1)
        check(body.size <= MAX_INDEX_BYTES) { "The repo is too large" }
        body.readString()
    }

    /** Two links of one repo, such as two releases, can list the same plugin. */
    private fun List<LnPluginEntry>.newest(): List<LnPluginEntry> = groupBy { it.id }.values.map { versions ->
        versions.reduce { newest, next -> if (SemVerCompare.isNewer(newest.version, next.version)) next else newest }
    }

    private fun LnPluginEntry.toRemote(repoKey: String) = KmpRemoteSources(
        name = name,
        packageName = lnPackageName(repoKey, id),
        version = version,
        iconUrl = iconUrl.takeIf(LnUrl::isWebAddress).orEmpty(),
        downloadLink = url,
        sources = listOf(KmpSources(name, site, version)),
        lang = LnLanguages.codeFor(lang).orEmpty(),
    )

    private fun String.isHttps() = startsWith("https://", ignoreCase = true)

    private companion object {
        val PLUGIN_KEYS = setOf("id", "site", "version", "url")
    }
}
