package com.programmersbox.kmpuiviews.ollama

import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.OllamaChoice
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModels
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModelsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val OLD_COMPANY_KEY = "koogCompany"
private const val OLD_MODEL_KEY = "koogModel"

/** The model picked for AI, or "". An Ollama model picked in the old AI Helper is carried over first. */
suspend fun DataStoreHandling.ollamaModelChoice(): String {
    val picked = aiOllamaModel.get()
    if (picked.isNotBlank()) return picked
    if (DataStoreHandler(stringPreferencesKey(OLD_COMPANY_KEY), "").get() != "Ollama") return ""
    val old = DataStoreHandler(stringPreferencesKey(OLD_MODEL_KEY), "").get()
    if (old.isNotBlank()) aiOllamaModel.set(old)
    return old
}

/** The entry of this installed list that [picked] means, or null. Ollama treats "name" as "name:latest". */
fun List<String>.installedName(picked: String): String? =
    firstOrNull { it == picked } ?: firstOrNull { ":" !in picked && it == "$picked:latest" }

class DefaultOllamaModels(
    private val client: OllamaClient,
    private val dataStore: DataStoreHandling,
) : OllamaModels {
    private val _state = MutableStateFlow<OllamaModelsState>(OllamaModelsState.Loading)
    override val state: StateFlow<OllamaModelsState> = _state.asStateFlow()

    override suspend fun refresh() {
        val picked = dataStore.ollamaModelChoice()
        _state.value = when (val status = client.status()) {
            is OllamaStatus.Unreachable -> OllamaModelsState.NotRunning(status.url)
            is OllamaStatus.Connected -> OllamaModelsState.Running(
                url = client.baseUrl(),
                models = status.models.map { OllamaChoice(it.name, it.sizeBytes) },
                selected = status.models.map { it.name }.installedName(picked),
            )
        }
    }

    override suspend fun select(name: String) {
        dataStore.aiOllamaModel.set(name)
        _state.update { if (it is OllamaModelsState.Running) it.copy(selected = name) else it }
    }
}
