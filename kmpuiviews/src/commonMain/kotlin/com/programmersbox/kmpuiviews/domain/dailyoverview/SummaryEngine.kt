package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SummaryEngineId {
    Nano,

    /** A model file on this device. Cached summaries still store its old name. */
    @SerialName("Gemma")
    Local,
    Ollama,
    Template,
}

sealed interface EngineStatus {
    data object Ready : EngineStatus

    /** [downloading] means it gets ready by itself. */
    data class NeedsSetup(val reason: String, val downloading: Boolean = false) : EngineStatus
    data object Unavailable : EngineStatus
}

interface SummaryEngine {
    val id: SummaryEngineId

    /** Shown on the card, e.g. "Qwen3 · on device". */
    suspend fun label(): String

    /** Shown in settings rows, e.g. "Qwen3" or "Ollama · llama3.2". */
    suspend fun shortName(): String = label()

    /** True when nothing leaves the device. */
    val onDevice: Boolean

    /** Who receives the facts when [onDevice] is false, e.g. "Google". Null when nothing is sent. */
    suspend fun destination(): String? = null

    suspend fun status(): EngineStatus

    /** Awaited before the picked model is read, because it may move the pick. */
    suspend fun prepare() = Unit

    /** True when [model] is the one that would answer now. */
    suspend fun runs(model: AiModelId): Boolean = false

    suspend fun traits(): EngineTraits = EngineTraits()

    /** [EngineTraits.waitsForTap] as it changes. */
    val waiting: Flow<Boolean> get() = flow { emit(traits().waitsForTap) }

    /** The user started AI themselves, which ends [EngineTraits.waitsForTap]. */
    suspend fun userStarted() = Unit

    fun summarize(facts: DailyFacts): Flow<String>

    /** Runs a free-form prompt and emits the reply as streamed deltas. */
    fun generate(system: String, user: String): Flow<String>
}
