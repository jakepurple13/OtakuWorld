package com.programmersbox.manga.pagetranslate.models

import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.readers.READER_FILES_MISSING
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

sealed interface ModelDownload {
    data class Progress(val file: String, val fraction: Float) : ModelDownload
    data object Done : ModelDownload
    data class Failed(val file: String, val message: String) : ModelDownload
}

/** Downloads [ModelManifest] files into [dir]: stream to `<name>.part`, verify SHA-256, rename atomically. */
class ModelStore(
    private val client: HttpClient,
    private val dir: String,
    private val manifest: ModelManifestSpec = ModelManifest,
    private val baseUrl: String = ModelManifest.BASE,
) {
    fun path(file: ModelFile): String = "${dir.trimEnd('/', '\\')}/${file.name}"

    fun missing(script: SourceScript): List<ModelFile> =
        manifest.required(script).filter { fileLength(path(it)) != it.bytes }

    fun ensure(script: SourceScript): Flow<ModelDownload> = flow {
        for (file in missing(script)) if (!fetch(file)) return@flow
        emit(ModelDownload.Done)
    }

    /** Downloads one [file] unless it is already there: Progress, then Done or Failed. */
    fun download(file: ModelFile): Flow<ModelDownload> = flow {
        if (fileLength(path(file)) != file.bytes && !fetch(file)) return@flow
        emit(ModelDownload.Done)
    }

    fun groups(): List<ModelGroup> = manifest.groups()

    fun installed(group: ModelGroup): Boolean = group.files.all { fileLength(path(it)) == it.bytes }

    /** Downloads the files of [group] not already there, in order: Progress per file, then Done or Failed. */
    fun download(group: ModelGroup): Flow<ModelDownload> = flow {
        for (file in group.files) if (fileLength(path(file)) != file.bytes && !fetch(file)) return@flow
        emit(ModelDownload.Done)
    }

    /** Deletes [group]'s files. Release their stages first ([com.programmersbox.manga.pagetranslate.stage.StageFactory.release]). */
    fun delete(group: ModelGroup) = group.files.forEach { deleteFile(path(it)) }

    /** Streams [file] into place; false after emitting Failed. */
    private suspend fun FlowCollector<ModelDownload>.fetch(file: ModelFile): Boolean {
        // A user reader's files come from the user, never from [baseUrl].
        if (file.name.startsWith("readers/")) {
            emit(ModelDownload.Failed(file.name, READER_FILES_MISSING))
            return false
        }
        val target = path(file)
        val part = "$target.part"
        try {
            makeDirs(dir)
            emit(ModelDownload.Progress(file.name, 0f))
            download(file, part) { emit(ModelDownload.Progress(file.name, it)) }
            if (sha256Hex(part) != file.sha256) error("Checksum mismatch")
            moveAtomically(part, target)
            return true
        } catch (e: CancellationException) {
            deleteFile(part)
            throw e
        } catch (e: Throwable) {
            deleteFile(part)
            emit(ModelDownload.Failed(file.name, e.message ?: e::class.simpleName.orEmpty()))
            return false
        }
    }

    private suspend fun download(file: ModelFile, part: String, onProgress: suspend (Float) -> Unit) {
        client.prepareGet(baseUrl + file.name).execute { response ->
            if (!response.status.isSuccess()) error("HTTP ${response.status.value}")
            val channel = response.bodyAsChannel()
            val sink = openSink(part)
            try {
                val buf = ByteArray(64 * 1024)
                var read = 0L
                while (true) {
                    val n = channel.readAvailable(buf, 0, buf.size)
                    if (n < 0) break
                    sink.write(buf, 0, n)
                    read += n
                    onProgress((read.toFloat() / file.bytes).coerceAtMost(1f))
                }
            } finally {
                sink.close()
            }
        }
    }
}
