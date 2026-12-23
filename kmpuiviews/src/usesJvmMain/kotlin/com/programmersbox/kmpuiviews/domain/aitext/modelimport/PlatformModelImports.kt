package com.programmersbox.kmpuiviews.domain.aitext.modelimport

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow

/** [ModelImports] on Android: FileKit files into [importer], the current file from [localModel]. */
class PlatformModelImports(
    private val importer: ModelImporter,
    private val localModel: LocalModel,
    /** App-level, so a removal that waits for an answer goes on after the page is closed. */
    private val scope: CoroutineScope,
) : ModelImports {
    override val state: StateFlow<ImportState> = importer.state

    override fun import(file: PlatformFile, replacing: String?) =
        importer.import(file.name, file.size(), { file.source() }, replacing)

    override fun cancel() = importer.cancel()
    override fun dismissError() = importer.dismissError()
    override suspend fun remove(fileName: String) = scope.async { localModel.remove(fileName) }.await()

    override suspend fun current(): ImportedModel? =
        localModel.currentFile()?.let { ImportedModel(it.name, it.length()) }
}
