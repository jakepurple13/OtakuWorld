package com.programmersbox.animeworldtv.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.anime.shared.link.newLinkSecret
import com.programmersbox.datastore.encrypted.EncryptionDataStoreHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class LinkedPhone(
    val id: String,
    val name: String,
    val token: String,
    val secret: String,
    val linkedAt: Long,
    /** Linked by comparing a number. It may only play, control and type. False for one that was saved before this was known. */
    val isComputer: Boolean = false,
) {
    override fun toString() = "LinkedPhone(name=$name)"
}

/**
 * The phones that may control this TV, kept encrypted.
 *
 * @param store a `LinkStore`, opened at the first use, off the main thread: it asks the TV's key store, which can fail
 */
class LinkedPhones(store: () -> DataStore<Preferences>) {

    private val saved by lazy { EncryptionDataStoreHandler(stringPreferencesKey("phones"), "", store()) }
    private val savedId by lazy { EncryptionDataStoreHandler(stringPreferencesKey("id"), "", store()) }

    val phones: Flow<List<LinkedPhone>> = flow { emitAll(saved.asFlow()) }.distinctUntilChanged().map(::decode)

    /** Replaces the phone with the same ID. */
    suspend fun add(phone: LinkedPhone) = change { phones -> phones.filter { it.id != phone.id } + phone }

    suspend fun remove(id: String) = change { phones -> phones.filter { it.id != id } }

    /** Takes back an [add], and restores the phone that it replaced, if there was one. */
    suspend fun undo(added: LinkedPhone, before: LinkedPhone?) = change { phones ->
        if (added in phones) phones - added + listOfNotNull(before) else phones
    }

    suspend fun find(id: String): LinkedPhone? = phones.first().find { it.id == id }

    /** How phones recognize this TV, whatever its name and address. */
    suspend fun tvId(): String {
        savedId.update { it.ifEmpty(::newLinkSecret) }
        return savedId.get()
    }

    private suspend fun change(change: (List<LinkedPhone>) -> List<LinkedPhone>) =
        saved.update { Json.encodeToString(change(decode(it))) }

    private fun decode(text: String): List<LinkedPhone> =
        runCatching { json.decodeFromString<List<LinkedPhone>>(text) }.getOrDefault(emptyList())

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
