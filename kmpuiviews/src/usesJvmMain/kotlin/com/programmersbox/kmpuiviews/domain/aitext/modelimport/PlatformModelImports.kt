package com.programmersbox.kmpuiviews.domain.aitext.modelimport

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.source
import kotlinx.coroutines.flow.StateFlow

/** [ModelImports] on Android: FileKit files into [importer]. */
class PlatformModelImports(private val importer: ModelImporter) : ModelImports {
    override val state: StateFlow<ImportState> = importer.state

    override fun import(file: PlatformFile) = importer.import(file.name, file.size(), { file.source() })

    override fun cancel() = importer.cancel()
    override fun dismissError() = importer.dismissError()
}
