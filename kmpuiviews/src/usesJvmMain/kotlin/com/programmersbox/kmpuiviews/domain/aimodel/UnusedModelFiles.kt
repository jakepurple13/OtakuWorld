package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Model files and weight caches directly in [dirs] that nothing runs. Subfolders are never touched. */
class UnusedModelFiles(
    private val dirs: List<File>,
    /** Names of the model files to keep, along with their weight caches. */
    private val inUse: suspend () -> Set<String>,
    /** Emits when model files were added or deleted elsewhere. */
    private val changes: Flow<*> = flowOf(Unit),
) : UnusedModels {
    private val removals = MutableStateFlow(0)

    override val bytes: Flow<Long> = combine(removals, changes) { _, _ -> }.map { list().sumOf { it.length() } }

    suspend fun list(): List<File> = withContext(Dispatchers.IO) {
        // Listed before asking what is in use, or a file imported in between would look unused.
        val files = dirs.flatMap { it.regularFiles() }
        val keep = inUse()
        files.filter { file -> modelNameOf(file.name).let { it != null && it !in keep } }.sortedBy { it.name }
    }

    /** Deletes what [list] returns now, even if the page closes. A file that can't be deleted stays in the list. */
    override suspend fun removeAll() = withContext(NonCancellable + Dispatchers.IO) {
        list().forEach {
            try {
                Files.deleteIfExists(it.toPath())
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
        removals.update { it + 1 }
    }
}

/** Regular files directly in this folder. Links are left out. */
internal fun File.regularFiles(): List<File> =
    listFiles().orEmpty().filter { Files.isRegularFile(it.toPath(), LinkOption.NOFOLLOW_LINKS) }

internal fun File.modelFiles(): List<File> =
    regularFiles().filter { it.name.endsWith(ModelImporter.EXTENSION, ignoreCase = true) }

/** The model that [fileName] belongs to: a weight cache or partial file is named after its model. */
internal fun modelNameOf(fileName: String): String? =
    fileName.lastIndexOf(ModelImporter.EXTENSION, ignoreCase = true).takeIf { it > 0 }?.let { fileName.take(it + ModelImporter.EXTENSION.length) }
