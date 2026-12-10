package com.programmersbox.manga.pagetranslate.cache

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
data class TitleTranslation(val enabled: Boolean, val source: String?, val target: String?)

/** Per-title "remember translation" prefs in one JSON file. Blocking file IO; call from Dispatchers.IO. */
class TitlePrefs(private val file: String) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), TitleTranslation.serializer())
    private val lock = Mutex()

    private fun read(): Map<String, TitleTranslation> = runCatching {
        json.decodeFromString(serializer, readFileBytes(file)?.decodeToString() ?: return emptyMap())
    }.getOrDefault(emptyMap())

    suspend fun get(itemUrl: String): TitleTranslation? = lock.withLock { read()[itemUrl] }

    suspend fun set(itemUrl: String, value: TitleTranslation) = lock.withLock {
        writeFileAtomically(file, json.encodeToString(serializer, read() + (itemUrl to value)).encodeToByteArray())
    }
}
