package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.kmpuiviews.translation.files.currentTimeMillis
import com.programmersbox.kmpuiviews.translation.files.deleteRecursively
import com.programmersbox.kmpuiviews.translation.files.listDirNames
import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.dictionaryFile
import com.programmersbox.manga.pagetranslate.models.fileLength
import com.programmersbox.manga.pagetranslate.models.makeDirs
import com.programmersbox.manga.pagetranslate.models.modelFile
import com.programmersbox.manga.pagetranslate.models.moveAtomically
import com.programmersbox.manga.pagetranslate.models.sha256Hex
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Adds user readers: looks up links, downloads or copies a model and dictionary into a staging
 * folder (`<modelsDir>/readers/<id>.tmp/`), checks them, then saves them as a reader in
 * `readers/<id>/`. The network is only used by [lookUp], [download] and [checkForUpdate].
 *
 * [release] lets go of open sessions on a reader's files, then runs its block (which moves or
 * deletes them); bind it to [com.programmersbox.manga.pagetranslate.stage.StageFactory.release].
 */
class UserReaderInstaller(
    private val store: UserReaderStore,
    private val client: HttpClient,
    private val check: ReaderCheck,
    private val modelsDir: String,
    private val release: (files: List<ModelFile>, then: () -> Unit) -> Unit = { _, then -> then() },
    private val clock: () -> Long = { currentTimeMillis() },
    /** Where file IO runs (blocking); tests pass their scheduler's dispatcher. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Staging (`*.tmp`) and replaced (`*.old`) folders an earlier run left behind (the app quit
     * mid-add or mid-replace), deleted once on first use, before this installer stages anything.
     */
    private val sweepOnce: Unit by lazy {
        listDirNames("$modelsDir/readers")
            .filter { it.endsWith(".tmp") || it.endsWith(".old") }
            .forEach { deleteRecursively("$modelsDir/readers/$it") }
    }

    /** What [url] holds: a Hugging Face folder's files, one `.onnx` model, or why it can't be used. */
    suspend fun lookUp(url: String): LinkLookup {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://")) return LinkLookup.Failed("Use an https link.")
        val hf = parseHfLink(trimmed)
        if (hf == null || !hf.isFolder) {
            val fileUrl = hf?.resolveUrl(hf.path) ?: trimmed
            val name = fileName(hf?.path ?: fileUrl.substringBefore('#').substringBefore('?'))
            return if (name.endsWith(".onnx", ignoreCase = true)) {
                LinkLookup.SingleModel(RemoteFile(name, fileUrl, null))
            } else {
                LinkLookup.Failed(NOT_A_READER_LINK)
            }
        }
        return try {
            val response = client.get(hf.treeUrl)
            if (!response.status.isSuccess()) return LinkLookup.Failed("Couldn't list that folder (HTTP ${response.status.value}).")
            val files = json.decodeFromString(ListSerializer(TreeEntry.serializer()), response.bodyAsText())
                .filter { it.type == "file" }
                .map { RemoteFile(fileName(it.path), hf.resolveUrl(it.path), it.lfs?.size ?: it.size) }
            val models = files.filter { it.name.endsWith(".onnx", ignoreCase = true) }
            val dictionaries = files.filter { it.name.isDictionaryName() }
            if (models.isEmpty()) LinkLookup.Failed("No .onnx model in that folder.")
            else LinkLookup.Folder(models, dictionaries, suggestDictionary(models.first(), dictionaries))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LinkLookup.Failed("Couldn't list that folder: ${e.message ?: e::class.simpleName}")
        }
    }

    /** Downloads [model] and [dictionary] into a new staging folder: Bytes per file, then Staged or Failed. */
    fun download(model: RemoteFile, dictionary: RemoteFile): Flow<InstallProgress> = stage(model.name, dictionary.name) { dir ->
        if ((dictionary.bytes ?: 0) > MAX_DICTIONARY_BYTES) error(tooBig(dictionary.name, MAX_DICTIONARY_BYTES))
        val (modelName, fetched) = fetch(model, dir, MAX_READER_FILE_BYTES)
        val (dictionaryName, _) = fetch(dictionary, dir, MAX_DICTIONARY_BYTES)
        StagedReader(
            dir = dir,
            model = modelName,
            dictionary = dictionaryName,
            source = ReaderSource.Link(model.url, dictionary.url, fetched.etag, fetched.lastModified, fetched.bytes),
            guessedLanguages = guessLanguages(model.name, dictionary.name, model.url.substringAfter("://").substringAfter('/')),
        )
    }

    /**
     * Downloads [model] and copies a picked [dictionary] into a new staging folder, like [download].
     * The reader's link has no dictionary URL (empty): an update downloads the model only.
     */
    fun download(model: RemoteFile, dictionary: PlatformFile): Flow<InstallProgress> = stage(model.name, dictionary.name) { dir ->
        val dictionaryName = copy(dictionary, dir, MAX_DICTIONARY_BYTES)
        val (modelName, fetched) = fetch(model, dir, MAX_READER_FILE_BYTES)
        StagedReader(
            dir = dir,
            model = modelName,
            dictionary = dictionaryName,
            source = ReaderSource.Link(model.url, dictionaryUrl = "", fetched.etag, fetched.lastModified, fetched.bytes),
            guessedLanguages = guessLanguages(model.name, dictionary.name, model.url.substringAfter("://").substringAfter('/')),
        )
    }

    /** Copies picked files into a new staging folder (the originals are untouched), like [download]. */
    fun import(model: PlatformFile, dictionary: PlatformFile): Flow<InstallProgress> = stage(model.name, dictionary.name) { dir ->
        val modelName = copy(model, dir, MAX_READER_FILE_BYTES)
        val dictionaryName = copy(dictionary, dir, MAX_DICTIONARY_BYTES)
        StagedReader(dir, modelName, dictionaryName, ReaderSource.Files, guessLanguages(model.name, dictionary.name))
    }

    /** Streams [file] into [dir] under a safe name, at most [max] bytes; returns the name and the response validators. */
    private suspend fun FlowCollector<InstallProgress>.fetch(file: RemoteFile, dir: String, max: Long): Pair<String, Fetched> {
        if ((file.bytes ?: 0) > max) error(tooBig(file.name, max))
        val name = safeName(file.name)
        val fetched = client.fetchTo(file.url, file.name, "$dir/$name", max) { done, total ->
            emit(InstallProgress.Bytes(file.name, done, total ?: file.bytes))
        }
        return name to fetched
    }

    /** Copies a picked [file] into [dir] under a safe name, at most [max] bytes; returns the name. */
    private suspend fun FlowCollector<InstallProgress>.copy(file: PlatformFile, dir: String, max: Long): String {
        val name = safeName(file.name)
        file.copyTo(file.name, "$dir/$name", file.size(), max) { done, total ->
            emit(InstallProgress.Bytes(file.name, done, total))
        }
        return name
    }

    /**
     * A dictionary link (`.txt` or `.json`, https only; Hugging Face file pages resolve to the
     * file) with its size from a HEAD request when the server gives one. Null for other links.
     */
    suspend fun remoteFile(url: String): RemoteFile? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://")) return null
        val hf = parseHfLink(trimmed)
        if (hf != null && hf.isFolder) return null
        val fileUrl = hf?.resolveUrl(hf.path) ?: trimmed
        val name = fileName(hf?.path ?: trimmed.substringBefore('#').substringBefore('?'))
        if (!name.isDictionaryName()) return null
        val bytes = try {
            client.head(fileUrl).takeIf { it.status.isSuccess() }?.contentLength()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return RemoteFile(name, fileUrl, bytes)
    }

    /**
     * Deletes [reader]: its sessions are released first, then its metadata and files removed
     * under the same lock.
     */
    suspend fun delete(reader: UserReader) = withContext(io) {
        sweepOnce
        release(listOf(reader.modelFile, reader.dictionaryFile)) { store.delete(reader.id) }
    }

    /** Runs the [ReaderCheck]s on [staged]'s files. */
    suspend fun check(staged: StagedReader): List<CheckResult> {
        val dictionary = withContext(io) { readDictionary(staged) }
        return check.run("${staged.dir}/${staged.model}", dictionary)
    }

    /**
     * Saves [staged] as a reader: its files move to `readers/<id>/`. With [replacing], they take
     * the place of that reader's files (its sessions released first) and it keeps its id and
     * [UserReader.addedAt].
     */
    suspend fun commit(staged: StagedReader, name: String, languages: List<String>, replacing: String? = null): UserReader =
        withContext(io) {
            sweepOnce
            val old = replacing?.let { id -> store.readers.value.first { it.id == id } }
            val id = old?.id ?: staged.dir.substringAfterLast('/').removeSuffix(".tmp")
            val now = clock()
            val reader = UserReader(
                id = id,
                name = name,
                languages = languages,
                model = "readers/$id/${staged.model}",
                dictionary = "readers/$id/${staged.dictionary}",
                modelBytes = fileLength("${staged.dir}/${staged.model}"),
                dictionaryBytes = fileLength("${staged.dir}/${staged.dictionary}"),
                modelSha256 = sha256Hex("${staged.dir}/${staged.model}"),
                source = staged.source,
                addedAt = old?.addedAt ?: now,
                updatedAt = now,
            )
            val target = store.readerDir(id)
            if (old == null) {
                moveAtomically(staged.dir, target)
                store.save(reader)
            } else {
                val previous = "$target.old"
                release(listOf(old.modelFile, old.dictionaryFile)) {
                    deleteRecursively(previous)
                    val hadFiles = id in listDirNames("$modelsDir/readers")
                    if (hadFiles) moveAtomically(target, previous)
                    try {
                        moveAtomically(staged.dir, target)
                    } catch (e: Throwable) {
                        if (hadFiles) moveAtomically(previous, target)
                        throw e
                    }
                    // With the files, while the sessions are released: nothing reads new files with old metadata.
                    store.save(reader)
                }
            }
            if (old != null) deleteRecursively("$target.old")
            reader
        }

    /** Deletes [staged]'s files. */
    fun discard(staged: StagedReader) = deleteRecursively(staged.dir)

    /**
     * Asks a link reader's model URL (HEAD) whether it changed since it was saved: the ETag,
     * Last-Modified or size differs (a weak `W/` ETag compares as its strong form). The new model, or null when unchanged or not a link reader.
     * Throws on network and HTTP errors.
     */
    suspend fun checkForUpdate(reader: UserReader): RemoteFile? {
        val source = reader.source as? ReaderSource.Link ?: return null
        val response = client.head(source.modelUrl)
        if (!response.status.isSuccess()) error("Update check failed (HTTP ${response.status.value}).")
        val length = response.contentLength()
        val changed = differs(source.etag?.removePrefix("W/"), response.headers[HttpHeaders.ETag]?.removePrefix("W/")) ||
            differs(source.lastModified, response.headers[HttpHeaders.LastModified]) ||
            differs(source.modelBytes, length)
        return if (changed) RemoteFile(fileName(source.modelUrl.substringBefore('?')), source.modelUrl, length) else null
    }

    private fun differs(saved: Any?, now: Any?) = saved != null && now != null && saved != now

    /**
     * Runs [fill] in a new staging folder, then checks the staged dictionary parses. On failure or
     * cancellation before Staged is emitted, the folder is deleted (and Failed emitted on failure).
     */
    private fun stage(
        modelName: String,
        dictionaryName: String,
        fill: suspend FlowCollector<InstallProgress>.(dir: String) -> StagedReader,
    ): Flow<InstallProgress> = flow {
        sweepOnce
        val dir = "$modelsDir/readers/${store.newId()}.tmp"
        val reader = try {
            if (!modelName.endsWith(".onnx", ignoreCase = true)) error("Pick an .onnx model.")
            if (!dictionaryName.isDictionaryName()) error("Pick a .txt or .json dictionary.")
            makeDirs(dir)
            fill(dir).also { staged ->
                if (runCatching { readDictionary(staged) }.getOrNull().isNullOrEmpty()) {
                    error("$dictionaryName isn't a reader dictionary.")
                }
            }
        } catch (e: Throwable) {
            deleteRecursively(dir)
            if (e !is Exception || e is CancellationException) throw e
            emit(InstallProgress.Failed(e.message ?: e::class.simpleName.orEmpty()))
            return@flow
        }
        emit(InstallProgress.Staged(reader))
    }.flowOn(io)

    private fun readDictionary(staged: StagedReader): List<String> =
        parseReaderDictionary(staged.dictionary, readFileBytes("${staged.dir}/${staged.dictionary}")?.decodeToString().orEmpty())

    @Serializable
    private data class TreeEntry(val type: String, val path: String, val size: Long = 0, val lfs: Lfs? = null)

    @Serializable
    private data class Lfs(val size: Long)

    private companion object {
        const val NOT_A_READER_LINK = "Paste a Hugging Face folder link or a link to an .onnx file."

        /** Name parts that say what a file is, not which reader it belongs to. */
        val genericTokens = setOf("rec", "dict", "dictionary", "keys", "key", "model", "onnx", "inference", "infer")

        fun fileName(path: String) = path.trimEnd('/').substringAfterLast('/')

        /** [name] safe to use as a file name: unusual characters become `_`. */
        fun safeName(name: String) = fileName(name).map { if (it.isLetterOrDigit() || it in "._-") it else '_' }.joinToString("")

        fun String.isDictionaryName() = endsWith(".txt", ignoreCase = true) || endsWith(".json", ignoreCase = true)

        fun tokens(name: String) = name.lowercase().substringBeforeLast('.').split('_', '-', '.', ' ')
            .filter { it.length >= 2 && it !in genericTokens }.toSet()

        /**
         * The dictionary sharing the most name parts with [model]; else the only dictionary; else the
         * only one named like a dictionary (`dict`/`keys`). Null when it can't tell.
         */
        fun suggestDictionary(model: RemoteFile, dictionaries: List<RemoteFile>): RemoteFile? {
            val stem = tokens(model.name)
            val best = dictionaries.maxByOrNull { (tokens(it.name) intersect stem).size }
            return when {
                best != null && (tokens(best.name) intersect stem).isNotEmpty() -> best
                dictionaries.size == 1 -> dictionaries.single()
                else -> dictionaries.filter { "dict" in it.name.lowercase() || "keys" in it.name.lowercase() }.singleOrNull()
            }
        }
    }
}
