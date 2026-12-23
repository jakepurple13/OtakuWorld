package com.programmersbox.kmpuiviews.domain.aitext.modelimport

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow

/** [ModelImports] on Android: FileKit files into [importer], the current file from [models]. */
class PlatformModelImports(
    private val importer: ModelImporter,
    private val models: LocalModels,
    /** App-level, so a removal that waits for an answer goes on after the page is closed. */
    private val scope: CoroutineScope,
) : ModelImports {
    override val state: StateFlow<ImportState> = importer.state

    override fun import(file: PlatformFile) = importer.import(file.name, file.size(), { file.source() })

    override fun cancel() = importer.cancel()
    override fun dismissError() = importer.dismissError()
    override suspend fun remove(fileName: String) = scope.async {
        // The one in use first: the own file and a download can have the same name.
        (listOfNotNull(models.active()?.id) + AiModelId.entries)
            .firstOrNull { models.fileOf(it)?.name == fileName }
            ?.let { models.remove(it) }
        Unit
    }.await()

    // A turned-off own file can't answer, but the user can still replace or remove it.
    override suspend fun current(): ImportedModel? =
        (models.active()?.file ?: models.fileOf(AiModelId.Own))?.let { ImportedModel(it.name, it.length()) }
}
