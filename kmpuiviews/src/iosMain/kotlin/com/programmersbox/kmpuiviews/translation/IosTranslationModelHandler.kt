package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** iOS has no translator yet. */
class IosTranslationModelHandler : TranslationModelHandler {
    override val isAvailable: Boolean = false
    override val models: StateFlow<List<TranslationModel>> = MutableStateFlow(emptyList())

    override suspend fun refresh() = Unit

    override fun download(code: String) = Unit

    override fun cancelDownload(code: String) = Unit

    override suspend fun delete(codes: Set<String>) = Unit
}
