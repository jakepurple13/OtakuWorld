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
}

/** Stored as a string set, which the settings backup leaves out, so a restore can't bring old messages back. */
class AiNotices(private val dataStore: DataStoreHandling) {
    val pending: Flow<List<AiNotice>> = dataStore.aiNotices.asFlow()
        .map { stored -> stored.mapNotNull { runCatching { Json.decodeFromString<AiNotice>(it) }.getOrNull() } }
        .distinctUntilChanged()

    suspend fun add(n: AiNotice) = dataStore.aiNotices.set(dataStore.aiNotices.get() + encode(n))

    suspend fun shown(n: AiNotice) = dataStore.aiNotices.set(dataStore.aiNotices.get() - encode(n))

    private fun encode(n: AiNotice) = Json.encodeToString<AiNotice>(n)
}
