package com.programmersbox.jsextensionloader

import com.programmersbox.extensioninterfaces.ExtensionManifest
import io.ktor.http.decodeURLPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException

data class JsLoadFailure(val fileName: String, val message: String)

/** A script that passed validation and isn't saved yet. */
class PendingJsImport internal constructor(
    val manifest: ExtensionManifest,
    /** The installed extensions that this one takes the place of, the one with its id first. */
    val replaces: List<ExtensionManifest>,
    internal val source: DiscoveredExtensionSource,
)

sealed interface JsImportResult {
    data class Ready(val pending: PendingJsImport) : JsImportResult
    data class Invalid(val message: String) : JsImportResult
}

/** Saved and bundled scripts can share a file name, so each failure remembers which one it was. */
private data class TrackedFailure(val saved: Boolean, val failure: JsLoadFailure)

private const val NEEDS_NAME_AND_VERSION = "The script needs a name and a version"

/**
 * Loads the user's saved scripts and the bundled ones into [repository], and imports and removes
 * the user's own. A saved script wins over a bundled one with the same id.
 */
class JsExtensionImporter(
    private val discovery: ExtensionDiscovery,
    private val loader: JSExtensionLoader,
    private val repository: JsExtensionRepository,
) {
    private val mutex = Mutex()

    /** The saved files for each imported id. The first is the one that's loaded. */
    private val savedFiles = mutableMapOf<String, List<String>>()

    private var trackedFailures = emptyList<TrackedFailure>()

    private val _failures = MutableStateFlow<List<JsLoadFailure>>(emptyList())
    val failures: StateFlow<List<JsLoadFailure>> = _failures.asStateFlow()

    private val _importedIds = MutableStateFlow<Set<String>>(emptySet())

    /** The ids saved by the user, which are the removable ones. */
    val importedIds: StateFlow<Set<String>> = _importedIds.asStateFlow()

    private val _hasLoadedInstalled = MutableStateFlow(false)

    /** False until [loadInstalled] has finished once, successfully or not. */
    val hasLoadedInstalled: StateFlow<Boolean> = _hasLoadedInstalled.asStateFlow()

    /** Can be called again: what was loaded before and no longer loads is unloaded. */
    suspend fun loadInstalled() = try {
        locked { loadSaved() }
    } finally {
        _hasLoadedInstalled.value = true
    }

    private suspend fun loadSaved() {
        val loaded = mutableMapOf<String, List<String>>()
        // Sorted, so the same file wins every time when two resolve to the same id.
        val sources = discovery.scanLocalDirectory().sortedBy { it.fileName }
        val fileNames = sources.map { it.fileName }.toSet()
        dropFailures { it.saved && it.failure.fileName !in fileNames }
        sources.forEach { source ->
            reportingFailure(source, saved = true) {
                val extension = load(source)
                val id = extension.manifest.id
                val earlier = loaded[id]
                if (earlier == null) repository.register(extension) else extension.close()
                loaded[id] = earlier.orEmpty() + source.fileName
            }
        }
        (savedFiles.keys - loaded.keys).forEach(repository::unload)
        savedFiles.clear()
        savedFiles.putAll(loaded)
        publishImportedIds()
    }

    /** Loads the bundled scripts, or only the one named [sourceId]. */
    suspend fun loadBundled(sourceId: String? = null) = locked {
        discovery.scanBundledResources()
            .filter { sourceId == null || it.sourceId == sourceId }
            .forEach { source ->
                reportingFailure(source, saved = false) {
                    val extension = load(source)
                    if (extension.manifest.id in savedFiles) extension.close() else repository.register(extension)
                }
            }
    }

    /** Validates a script picked by the user. Nothing is saved or registered until [install]. */
    suspend fun checkFile(fileName: String, scriptText: String, companionManifestJson: String?): JsImportResult {
        val safeName = safeExtensionFileName(fileName)
            ?: return JsImportResult.Invalid("The file name can't be used. Rename the file and try again")
        val extension = safeName.substringAfterLast('.', "").lowercase()
        if (extension != "js" && extension != "ts") {
            return JsImportResult.Invalid("Only .js and .ts files can be imported")
        }
        val baseName = safeName.substringBeforeLast('.')
        val source = DiscoveredExtensionSource(baseName, "$baseName.$extension", scriptText, companionManifestJson)
        return invalidOnFailure {
            val loaded = load(source)
            loaded.close()
            loaded.awaitClosed()
            locked { JsImportResult.Ready(PendingJsImport(loaded.manifest, replacedBy(loaded.manifest, source), source)) }
        }
    }

    suspend fun checkUrl(url: String): JsImportResult = invalidOnFailure {
        val source = withContext(Dispatchers.IO) { discovery.fetchRemote(url) }
        checkFile(url, source.scriptText, source.companionManifestJson)
    }

    suspend fun install(pending: PendingJsImport) = locked {
        val source = pending.source
        val extension = load(source)
        val id = extension.manifest.id
        // Other files under this id, other ids whose file the new one writes over, and the ones it was said to replace.
        val replacedIds = savedFiles.keys.filter { other ->
            other != id && (savedFiles.getValue(other).any(source::sharesBaseName) || pending.replaces.any { it.id == other })
        }
        val oldFiles = (replacedIds + id).flatMap { savedFiles[it].orEmpty() } - source.fileName
        // Names differing only in case are one file on some disks, so those go before the save.
        val (sameFile, otherFiles) = oldFiles.partition { it.equals(source.fileName, ignoreCase = true) }
        try {
            sameFile.forEach { discovery.deleteLocal(it) }
            discovery.saveLocal(source)
            otherFiles.forEach { discovery.deleteLocal(it) }
        } catch (t: Throwable) {
            extension.close()
            throw t
        }
        replacedIds.forEach {
            savedFiles.remove(it)
            repository.unload(it)
        }
        savedFiles[id] = listOf(source.fileName)
        repository.register(extension)
        clearSavedFailures(oldFiles + source.fileName)
        publishImportedIds()
    }

    /** Deletes an imported extension. Returns false when [id] wasn't imported. */
    suspend fun remove(id: String): Boolean = locked {
        val files = savedFiles[id] ?: return@locked false
        files.forEach { discovery.deleteLocal(it) }
        savedFiles.remove(id)
        repository.unload(id)
        clearSavedFailures(files)
        publishImportedIds()
        true
    }

    /**
     * Removes a row of [failures], deleting the file if it was a saved script. Does nothing for a file that
     * isn't listed.
     */
    suspend fun removeFailed(fileName: String) = locked {
        val listed = trackedFailures.filter { it.failure.fileName == fileName }
        if (listed.any { it.saved }) {
            discovery.deleteLocal(fileName)
            clearSavedFailures(listOf(fileName))
        } else {
            dropFailures { it.failure.fileName == fileName }
        }
    }

    private suspend fun <T> locked(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private suspend fun load(source: DiscoveredExtensionSource): JsExtension {
        source.readError?.let { error(it) }
        return loader.load(source.scriptText, source.fileName, source.companionManifestJson)
    }

    /**
     * The extension with the id of [manifest], those whose saved file [source] would write over, and the imported
     * ones with its name, because the app tells sources apart by name.
     */
    private fun replacedBy(manifest: ExtensionManifest, source: DiscoveredExtensionSource): List<ExtensionManifest> {
        val (sameId, others) = repository.extensions.value.map { it.manifest }.partition { it.id == manifest.id }
        return sameId + others.filter { other ->
            savedFiles[other.id]?.let { other.name == manifest.name || it.any(source::sharesBaseName) } == true
        }
    }

    /** One script that fails is listed in [failures] and doesn't stop the others. */
    private suspend fun reportingFailure(source: DiscoveredExtensionSource, saved: Boolean, block: suspend () -> Unit) {
        val sameScript = { it: TrackedFailure -> it.saved == saved && it.failure.fileName == source.fileName }
        try {
            block()
            dropFailures(sameScript)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failed = TrackedFailure(saved, JsLoadFailure(source.fileName, messageFor(e)))
            publishFailures(trackedFailures.filterNot(sameScript) + failed)
        }
    }

    private suspend fun invalidOnFailure(block: suspend () -> JsImportResult): JsImportResult =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            JsImportResult.Invalid(messageFor(e))
        }

    // A header without the fields throws NoSuchElementException, and a manifest file MissingFieldException.
    @OptIn(ExperimentalSerializationApi::class)
    private fun messageFor(e: Exception): String = when (e) {
        is NoSuchElementException, is MissingFieldException -> NEEDS_NAME_AND_VERSION
        else -> e.message ?: "The script couldn't be loaded"
    }

    private fun clearSavedFailures(fileNames: List<String>) =
        dropFailures { it.saved && it.failure.fileName in fileNames }

    private fun dropFailures(predicate: (TrackedFailure) -> Boolean) =
        publishFailures(trackedFailures.filterNot(predicate))

    private fun publishFailures(failures: List<TrackedFailure>) {
        trackedFailures = failures
        _failures.value = failures.map { it.failure }
    }

    private fun publishImportedIds() {
        _importedIds.value = savedFiles.keys.toSet()
    }
}

/**
 * What an app runs when it starts: [loadBundled] first, then the saved scripts, so those win. A step that
 * fails goes to [onFailure] and doesn't stop the other.
 */
suspend fun JsExtensionImporter.loadAtStartup(
    onFailure: (Exception) -> Unit,
    loadBundled: suspend JsExtensionImporter.() -> Unit,
) {
    val steps = listOf(loadBundled, { loadInstalled() })
    steps.forEach { step ->
        try {
            step()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(e)
        }
    }
}

// A .js and a .ts with one base name share a manifest file.
private fun DiscoveredExtensionSource.sharesBaseName(fileName: String): Boolean =
    fileName.substringBeforeLast('.').equals(sourceId, ignoreCase = true)

private val unsafeFileNameCharacters = Regex("[^A-Za-z0-9._-]")

/** A file name that stays inside the extensions folder, or null when nothing usable is left of [raw]. */
internal fun safeExtensionFileName(raw: String): String? {
    val path = raw.substringBefore('?').substringBefore('#')
    val decoded = runCatching { path.decodeURLPart() }.getOrDefault(path)
    return decoded.substringAfterLast('/')
        .replace(unsafeFileNameCharacters, "")
        .takeIf { it.isNotEmpty() && !it.startsWith('.') }
}
