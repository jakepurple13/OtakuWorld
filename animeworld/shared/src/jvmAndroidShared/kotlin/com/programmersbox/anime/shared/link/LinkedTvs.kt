package com.programmersbox.anime.shared.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.encrypted.EncryptionDataStoreHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class LinkedTv(val deviceId: String, val name: String, val token: String, val secret: String) {
    override fun toString() = "LinkedTv(name=$name)"
}

/**
 * The TVs that this phone may control, kept encrypted.
 *
 * @param store a [LinkStore], opened at the first use, off the main thread: it asks the phone's key store, which can fail
 * @param hasFile false if nothing was ever saved there. Then it isn't opened before there is something to save, because most
 * phones never link a TV and need no key.
 */
class LinkedTvs(store: () -> DataStore<Preferences>, private val hasFile: () -> Boolean = { true }) {

    private val saved by lazy { EncryptionDataStoreHandler(stringPreferencesKey("tvs"), "", store()) }
    private val savedId by lazy { EncryptionDataStoreHandler(stringPreferencesKey("id"), "", store()) }

    /** Whether there is a file since this object was made. */
    private val isSaved = MutableStateFlow(false)

    /** The one that was linked or used last comes first. */
    val tvs: Flow<List<LinkedTv>> = flow {
        if (!isSaved.value && !hasFile()) {
            emit("")
            isSaved.first { it }
        }
        emitAll(saved.asFlow())
    }.distinctUntilChanged().map(::decode)

    /** Replaces the TV with the same ID. */
    suspend fun add(tv: LinkedTv) = change { tvs -> listOf(tv) + tvs.filter { it.deviceId != tv.deviceId } }

    suspend fun remove(deviceId: String) = change { tvs -> tvs.filter { it.deviceId != deviceId } }

    /** Moves [tv] to the front, under the [name] it has now. Does nothing if it was removed or linked again. */
    suspend fun used(tv: LinkedTv, name: String) = change { tvs ->
        if (tvs.none { it.deviceId == tv.deviceId && it.token == tv.token }) tvs
        else listOf(tv.copy(name = name)) + tvs.filter { it.deviceId != tv.deviceId }
    }

    /** How TVs recognize this phone. */
    suspend fun phoneId(): String {
        savedId.update { it.ifEmpty(::newLinkSecret) }
        return savedId.get()
    }

    private suspend fun change(change: (List<LinkedTv>) -> List<LinkedTv>) {
        saved.update { Json.encodeToString(change(decode(it))) }
        isSaved.value = true
    }

    private fun decode(text: String): List<LinkedTv> =
        runCatching { json.decodeFromString<List<LinkedTv>>(text) }.getOrDefault(emptyList())

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
