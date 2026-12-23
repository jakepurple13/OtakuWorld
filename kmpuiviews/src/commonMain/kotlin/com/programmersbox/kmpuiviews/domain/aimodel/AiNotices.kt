package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.datastore.DataStoreHandling
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A one-time message about a change to AI, kept until it has been shown. */
@Serializable
sealed interface AiNotice {
    @Serializable
    @SerialName("ProviderRemoved")
    data object ProviderRemoved : AiNotice

    /** The update deleted the Gemma files, and no other model was ready. */
    @Serializable
    @SerialName("GemmaRemoved")
    data object GemmaRemoved : AiNotice

    /** Closed the app in fast mode during its first check. */
    @Serializable
    @SerialName("CheckCrashed")
    data class CheckCrashed(val id: AiModelId) : AiNotice

    /** Closed the app in fast mode, so it runs in slower mode from now on. */
    @Serializable
    @SerialName("NowSlower")
    data class NowSlower(val id: AiModelId) : AiNotice

    /** Closed the app in slower mode. [switchedTo] is the model that took over, if any. */
    @Serializable
    @SerialName("TurnedOff")
    data class TurnedOff(val id: AiModelId, val switchedTo: AiModelId?) : AiNotice

    @Serializable
    @SerialName("OwnFileCrashed")
    data object OwnFileCrashed : AiNotice

    /** The phone ran out of memory twice while using AI. */
    @Serializable
    @SerialName("TryLight")
    data object TryLight : AiNotice
}

/** Stored as a string set, which the settings backup leaves out, so a restore can't bring old messages back. */
class AiNotices(private val dataStore: DataStoreHandling) {
    val pending: Flow<List<AiNotice>> = dataStore.aiNotices.asFlow()
        .map { stored -> stored.mapNotNull { runCatching { Json.decodeFromString<AiNotice>(it) }.getOrNull() } }
        .distinctUntilChanged()

    suspend fun add(n: AiNotice) = dataStore.aiNotices.update { it + encode(n) }

    suspend fun shown(n: AiNotice) = dataStore.aiNotices.update { it - encode(n) }

    private fun encode(n: AiNotice) = Json.encodeToString<AiNotice>(n)
}
