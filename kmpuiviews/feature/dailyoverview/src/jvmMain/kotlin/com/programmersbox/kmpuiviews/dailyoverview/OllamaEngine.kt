package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryPrompt
import com.programmersbox.kmpuiviews.ollama.OllamaClient
import com.programmersbox.kmpuiviews.ollama.OllamaStatus
import com.programmersbox.kmpuiviews.ollama.installedName
import com.programmersbox.kmpuiviews.ollama.ollamaModelChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.do_label_ollama
import otakuworld.kmpuiviews.generated.resources.do_setup_ollama_not_running
import otakuworld.kmpuiviews.generated.resources.do_setup_pick_ollama_model

/** Desktop engine: the model picked on the AI page, run by the local Ollama server. */
class OllamaEngine(
    private val client: OllamaClient,
    private val dataStore: DataStoreHandling,
) : SummaryEngine {
    override val id = SummaryEngineId.Ollama
    override val onDevice = true

    override suspend fun label(): String = getString(Res.string.do_label_ollama, dataStore.ollamaModelChoice())

    // NeedsSetup rather than Unavailable when the server is down: Unavailable carries no reason to show.
    override suspend fun status(): EngineStatus = when (val status = client.status()) {
        is OllamaStatus.Unreachable -> EngineStatus.NeedsSetup(getString(Res.string.do_setup_ollama_not_running))
        is OllamaStatus.Connected ->
            if (status.models.map { it.name }.installedName(dataStore.ollamaModelChoice()) != null) EngineStatus.Ready
            else EngineStatus.NeedsSetup(getString(Res.string.do_setup_pick_ollama_model))
    }

    override fun summarize(facts: DailyFacts): Flow<String> =
        generate(SummaryPrompt.system(facts.unit), SummaryPrompt.user(facts))

    override fun generate(system: String, user: String): Flow<String> = flow {
        emitAll(client.chatStream(dataStore.ollamaModelChoice(), system, user))
    }
}
