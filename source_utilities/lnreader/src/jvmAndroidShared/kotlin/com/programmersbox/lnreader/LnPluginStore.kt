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
 * [openChecks] counts the checks that started and never got a result, because the app was closed.
 */
@Serializable
data class InstalledLnPlugin(
    val repoKey: String,
    val entry: LnPluginEntry,
    val info: LnPluginInfo? = null,
    val loadError: String? = null,
    val openChecks: Int = 0,
)

/**
 * Downloads and records plugins under [root]. A plugin is identified by its repo key and id, so the same id from two
 * repos is two plugins that never see each other's storage.
 * Layout: `root/<sha256(repoKey) first 16 hex>/<id>/{index.js,storage.json}`, plus `root/installed.json`.
 *
 * @param client must not follow redirects from https to http
 */
class LnPluginStore internal constructor(
    private val root: File,
    private val client: OkHttpClient,
    private val writeFile: (file: File, text: String) -> Unit,
) {
    constructor(root: File, client: OkHttpClient) : this(root, client, File::writeAtomically)

    private val json = Json { ignoreUnknownKeys = true }
    private val indexFile = File(root, "installed.json")

    /** Held while [indexFile] or [storages] is read or changed. */
    private val lock = Any()

    /** By plugin folder. */
    private val pluginLocks = ConcurrentHashMap<File, Mutex>()

    /** By plugin folder. Only used under [lock]. */
    private val storages = mutableMapOf<File, LnFileStorage>()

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
            // Nothing below can be cancelled.
            currentCoroutineContext().ensureActive()
            val old = find(plugin)
            // If the app dies between these writes, the new code must not look like the old, checked version.
            if (old != null) record(old.copy(info = null, loadError = null))
            try {
                writeFile(File(dir, CODE_FILE), code)
            } catch (e: IOException) {
                if (old != null) record(old)
                throw e
            }
            plugin.also(::record)
        }
    }

    /** Records that a check of [plugin] starts. False if it was changed or uninstalled in the meantime. */
    suspend fun beginCheck(plugin: InstalledLnPlugin): Boolean = locked(dir(plugin)) {
        (find(plugin) == plugin).also { if (it) record(plugin.copy(openChecks = plugin.openChecks + 1)) }
    }

    /** Undoes [beginCheck] for a check that was stopped on purpose. [plugin] is what that got. */
    suspend fun cancelCheck(plugin: InstalledLnPlugin): Unit = locked(dir(plugin)) {
        if (find(plugin) == plugin.copy(openChecks = plugin.openChecks + 1)) record(plugin)
    }

    /**
     * Records the [result] of checking the code of [plugin] and returns what is installed now. Nothing is recorded if
     * another version was installed in the meantime, or none is.
     */
    suspend fun saveCheck(plugin: InstalledLnPlugin, result: Result<LnPluginInfo>): InstalledLnPlugin {
        val checked = plugin.copy(info = result.getOrNull(), loadError = result.exceptionOrNull()?.loadMessage(), openChecks = 0)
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

    /** The storage of a plugin that is not installed is empty and saves nothing, also when it is installed later. */
    fun storage(plugin: InstalledLnPlugin): LnStorage = synchronized(lock) {
        if (find(plugin) == null) NoStorage else fileStorage(dir(plugin))
    }

    private fun fileStorage(dir: File) = storages.getOrPut(dir) { LnFileStorage(File(dir, STORAGE_FILE)) }

    suspend fun uninstall(plugin: InstalledLnPlugin) {
        val dir = dir(plugin)
        locked(dir) {
            // The deleted storage stays in place until the end, so that nobody gets one that can write.
            synchronized(lock) { fileStorage(dir) }.delete()
            try {
                // The record goes last, so that a failed uninstall can be tried again.
                if (!dir.deleteRecursively()) throw IOException("Could not delete $dir")
                synchronized(lock) { write(read().filterNot { it.isSamePlugin(plugin) }) }
            } finally {
                synchronized(lock) { storages.remove(dir) }
            }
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

    private fun write(plugins: List<InstalledLnPlugin>) = writeFile(indexFile, json.encodeToString(plugins))

    private companion object {
        const val CODE_FILE = "index.js"
        const val STORAGE_FILE = "storage.json"
    }
}

private object NoStorage : LnStorage {
    override fun get(key: String): String? = null
    override fun set(key: String, value: String) = Unit
    override fun remove(key: String) = Unit
    override fun keys(): List<String> = emptyList()
}
