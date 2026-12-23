package com.programmersbox.kmpuiviews.domain.aitext

import kotlinx.coroutines.flow.StateFlow

data class OllamaChoice(val name: String, val sizeBytes: Long)

sealed interface OllamaModelsState {
    data object Loading : OllamaModelsState
    data class NotRunning(val url: String) : OllamaModelsState

    /** [selected] is the installed model AI uses, or null when none is picked or it was deleted. */
    data class Running(val url: String, val models: List<OllamaChoice>, val selected: String?) : OllamaModelsState
}

/** The models the local Ollama server has, and the one AI uses. Bound on desktop only. */
interface OllamaModels {
    val state: StateFlow<OllamaModelsState>
    suspend fun refresh()
    suspend fun select(name: String)
}
