package com.programmersbox.uiviews

import com.programmersbox.datastore.DataStoreHandlerNullable
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.SourceRepository

/**
 * Adds the bundled example source for [sourceType], loads its bundled JS extension through
 * [registerJs], and selects it as the current service only when none is stored yet.
 */
internal suspend fun setUpExampleSources(
    sourceType: String,
    sourceRepository: SourceRepository,
    currentService: DataStoreHandlerNullable<String>,
    registerJs: suspend (sourceId: String) -> Unit,
) {
    val example = ExampleService.getSourceInformation(sourceType)
    sourceRepository.addSource(example)
    registerJs("example_$sourceType")
    if (currentService.getOrNull() == null) {
        currentService.set(example.apiService.serviceName)
    }
}
