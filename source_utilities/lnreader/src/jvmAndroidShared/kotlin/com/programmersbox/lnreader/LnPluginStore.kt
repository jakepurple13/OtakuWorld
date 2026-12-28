package com.programmersbox.lnreader

import com.programmersbox.lnreader.repo.LnPluginEntry
import com.programmersbox.lnreader.repo.isSafePluginId
import com.programmersbox.lnreader.repo.sha256Hex
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private const val MAX_PLUGIN_BYTES = 5L * 1024 * 1024

/**
 * [info] describes the installed version and is null until its code was checked. [loadError] is why that check failed.
 */
@Serializable
data class InstalledLnPlugin(
    val repoKey: String,
    val entry: LnPluginEntry,
    val info: LnPluginInfo? = null,
    val loadError: String? = null,
)

/**
 * Downloads and records plugins under [root]. A plugin is identified by its repo key and id, so the same id from two
 * repos is two plugins that never see each other's storage.
 * Layout: `root/<sha256(repoKey) first 16 hex>/<id>/{index.js,storage.json}`, plus `root/installed.json`.
 *
 * @param client must not follow redirects from https to http
 */
class LnPluginStore(
    private val root: File,
    private val client: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val indexFile = File(root, "installed.json")

    /** Held while [indexFile] is read or written. */
    private val lock = Any()

    /** By plugin folder. */
    private val pluginLocks = ConcurrentHashMap<File, Mutex>()
    private val storages = ConcurrentHashMap<File, LnFileStorage>()

    fun installed(): List<InstalledLnPlugin> = synchronized(lock) { read() }

    /**
     * Downloads [entry] and runs [verify] on its code. If that fails, an update throws and keeps the old version, and a
     * first install is recorded with its [InstalledLnPlugin.loadError]. A null [verify] leaves the code unchecked.
     */
    suspend fun install(
        repoKey: String,
        entry: LnPluginEntry,
        verify: (suspend (code: String) -> LnPluginInfo)?,
    ): InstalledLnPlugin {
        val dir = dir(repoKey, entry.id)
        // Plugin code is executed, so a cleartext download (swappable in transit) is refused.
        require(entry.url.toHttpUrlOrNull()?.isHttps == true) { "Refusing non-https plugin url: ${entry.url}" }
        return locked(dir) {
            val code = download(entry)
            var plugin = InstalledLnPlugin(repoKey, entry)
            if (verify != null) {
                plugin = try {
                    plugin.copy(info = verify(code))
                } catch (e: Exception) {
                    // A check that ran out of time is cancelled as well, and that is a failed check.
                    currentCoroutineContext().ensureActive()
                    if (find(plugin) != null) throw e
                    plugin.copy(loadError = e.loadMessage())
                }
            }
            File(dir, CODE_FILE).writeAtomically(code)
            plugin.also(::record)
        }
    }

    /**
     * Records the [result] of checking the code of [plugin] and returns what is installed now. Nothing is recorded if
     * another version was installed in the meantime, or none is.
     */
    suspend fun saveCheck(plugin: InstalledLnPlugin, result: Result<LnPluginInfo>): InstalledLnPlugin {
        val checked = plugin.copy(info = result.getOrNull(), loadError = result.exceptionOrNull()?.loadMessage())
        return locked(dir(plugin)) {
            val installed = find(plugin)
            when (installed?.entry) {
                null -> checked
                plugin.entry -> checked.also(::record)
                else -> installed
            }
        }
    }

    fun code(plugin: InstalledLnPlugin): String = File(dir(plugin), CODE_FILE).readText()

    fun storage(plugin: InstalledLnPlugin): LnStorage = dir(plugin).let { dir ->
        storages.computeIfAbsent(dir) { LnFileStorage(File(dir, STORAGE_FILE)) }
    }

    suspend fun uninstall(plugin: InstalledLnPlugin) {
        val dir = dir(plugin)
        locked(dir) {
            storages.remove(dir)?.delete()
            // The record goes last, so that a failed uninstall can be tried again.
            if (!dir.deleteRecursively()) throw IOException("Could not delete $dir")
            synchronized(lock) { write(read().filterNot { it.isSamePlugin(plugin) }) }
        }
    }

    private suspend fun <T> locked(dir: File, block: suspend () -> T): T =
        withContext(Dispatchers.IO) { pluginLocks.computeIfAbsent(dir) { Mutex() }.withLock { block() } }

    private fun download(entry: LnPluginEntry): String =
        client.newCall(Request.Builder().url(entry.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Download failed: HTTP ${response.code}")
            if (generateSequence(response) { it.priorResponse }.any { !it.request.url.isHttps }) {
                throw IOException("Download failed: ${entry.url} leads to a link that is not https")
            }
            val source = response.body.source()
            if (source.request(MAX_PLUGIN_BYTES + 1)) throw IOException("Download failed: ${entry.name} is too large")
            source.buffer.readUtf8()
        }

    private fun dir(plugin: InstalledLnPlugin) = dir(plugin.repoKey, plugin.entry.id)

    private fun dir(repoKey: String, id: String): File {
        // A hostile repo must not be able to write outside root.
        require(isSafePluginId(id)) { "Unsafe plugin id: $id" }
        return File(File(root, repoKey.sha256Hex().take(16)), id)
    }

    private fun Throwable.loadMessage() = message?.takeIf { it.isNotBlank() } ?: toString()

    private fun InstalledLnPlugin.isSamePlugin(other: InstalledLnPlugin) =
        repoKey == other.repoKey && entry.id == other.entry.id

    private fun find(plugin: InstalledLnPlugin) = installed().firstOrNull { it.isSamePlugin(plugin) }

    private fun record(plugin: InstalledLnPlugin) = synchronized(lock) {
        write(read().filterNot { it.isSamePlugin(plugin) } + plugin)
    }

    private fun read(): List<InstalledLnPlugin> {
        if (!indexFile.exists()) return emptyList()
        return try {
            json.decodeFromString(indexFile.readText())
        } catch (e: Exception) {
            println("LnPluginStore: corrupt installed.json (${e.message})")
            indexFile.renameTo(File(root, "installed.json.corrupt-${System.currentTimeMillis()}"))
            emptyList()
        }
    }

    private fun write(plugins: List<InstalledLnPlugin>) = indexFile.writeAtomically(json.encodeToString(plugins))

    private companion object {
        const val CODE_FILE = "index.js"
        const val STORAGE_FILE = "storage.json"
    }
}
