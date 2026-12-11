package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.manga.pagetranslate.cache.currentTimeMillis
import com.programmersbox.manga.pagetranslate.cache.deleteRecursively
import com.programmersbox.manga.pagetranslate.cache.listDirNames
import com.programmersbox.manga.pagetranslate.cache.readFileBytes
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
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** What [url] holds: a Hugging Face folder's files, one `.onnx` model, or why it can't be used. */
    suspend fun lookUp(url: String): LinkLookup {
        val hf = parseHfLink(url)
        if (hf == null || !hf.isFolder) {
            val fileUrl = hf?.resolveUrl(hf.path) ?: url.trim()
            val name = fileName(hf?.path ?: fileUrl.substringBefore('#').substringBefore('?'))
            val isWebLink = fileUrl.startsWith("https://") || fileUrl.startsWith("http://")
            return if (isWebLink && name.endsWith(".onnx", ignoreCase = true)) {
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
        for (file in listOf(model, dictionary)) {
            if ((file.bytes ?: 0) > MAX_READER_FILE_BYTES) error(tooBig(file.name))
        }
        val modelName = safeName(model.name)
        val fetched = client.fetchTo(model.url, model.name, "$dir/$modelName") { done, total ->
            emit(InstallProgress.Bytes(model.name, done, total ?: model.bytes))
        }
        val dictionaryName = safeName(dictionary.name)
        client.fetchTo(dictionary.url, dictionary.name, "$dir/$dictionaryName") { done, total ->
            emit(InstallProgress.Bytes(dictionary.name, done, total ?: dictionary.bytes))
        }
        StagedReader(
            dir = dir,
            model = modelName,
            dictionary = dictionaryName,
            source = ReaderSource.Link(model.url, dictionary.url, fetched.etag, fetched.lastModified, fetched.bytes),
            guessedLanguages = guessLanguages(model.name, dictionary.name, model.url.substringAfter("://").substringAfter('/')),
        )
    }

    /** Copies picked files into a new staging folder (the originals are untouched), like [download]. */
    fun import(model: PlatformFile, dictionary: PlatformFile): Flow<InstallProgress> = stage(model.name, dictionary.name) { dir ->
        val modelName = safeName(model.name)
        model.copyTo(model.name, "$dir/$modelName", model.size()) { done, total ->
            emit(InstallProgress.Bytes(model.name, done, total))
        }
        val dictionaryName = safeName(dictionary.name)
        dictionary.copyTo(dictionary.name, "$dir/$dictionaryName", dictionary.size()) { done, total ->
            emit(InstallProgress.Bytes(dictionary.name, done, total))
        }
        StagedReader(dir, modelName, dictionaryName, ReaderSource.Files, guessLanguages(model.name, dictionary.name))
    }

    /** Runs the [ReaderCheck]s on [staged]'s files. */
    suspend fun check(staged: StagedReader): List<CheckResult> {
        val dictionary = withContext(Dispatchers.IO) { readDictionary(staged) }
        return check.run("${staged.dir}/${staged.model}", dictionary)
    }

    /**
     * Saves [staged] as a reader: its files move to `readers/<id>/`. With [replacing], they take
     * the place of that reader's files (its sessions released first) and it keeps its id and
     * [UserReader.addedAt].
     */
    suspend fun commit(staged: StagedReader, name: String, languages: List<String>, replacing: String? = null): UserReader =
        withContext(Dispatchers.IO) {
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
                }
                deleteRecursively(previous)
            }
            store.save(reader)
            reader
        }

    /** Deletes [staged]'s files. */
    fun discard(staged: StagedReader) = deleteRecursively(staged.dir)

    /**
     * Asks a link reader's model URL (HEAD) whether it changed since it was saved: the ETag,
     * Last-Modified or size differs. The new model, or null when unchanged or not a link reader.
     * Throws on network and HTTP errors.
     */
    suspend fun checkForUpdate(reader: UserReader): RemoteFile? {
        val source = reader.source as? ReaderSource.Link ?: return null
        val response = client.head(source.modelUrl)
        if (!response.status.isSuccess()) error("Update check failed (HTTP ${response.status.value}).")
        val length = response.contentLength()
        val changed = differs(source.etag, response.headers[HttpHeaders.ETag]) ||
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
    }.flowOn(Dispatchers.IO)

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
