package com.programmersbox.uiviews

import com.programmersbox.datastore.DataStoreHandlerNullable
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.SourceRepository

/**
 * Adds the bundled example source for [sourceType], loads its bundled JS extension through
 * [registerJs], and selects it as the current service only when none is stored yet. Selection happens first and a
 * [registerJs] failure goes to [onRegisterFailure], not thrown.
 */
internal suspend fun setUpExampleSources(
    sourceType: String,
    sourceRepository: SourceRepository,
    currentService: DataStoreHandlerNullable<String>,
    onRegisterFailure: (Throwable) -> Unit = {},
    registerJs: suspend (sourceId: String) -> Unit,
) {
    val example = ExampleService.getSourceInformation(sourceType)
    sourceRepository.addSource(example)
    if (currentService.getOrNull() == null) {
        currentService.set(example.apiService.serviceName)
    }
    // The JS extension is optional; a failed load must not crash startup or undo the selection.
    runCatching { registerJs("example_$sourceType") }
        .onFailure(onRegisterFailure)
}
