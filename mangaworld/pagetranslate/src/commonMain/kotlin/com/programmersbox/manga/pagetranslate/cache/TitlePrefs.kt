package com.programmersbox.manga.pagetranslate.cache

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
data class TitleTranslation(val enabled: Boolean, val source: String?, val target: String?)

/** Per-title "remember translation" prefs in one JSON file. Blocking; call from Dispatchers.IO. */
class TitlePrefs(private val file: String) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), TitleTranslation.serializer())
    private val lock = Any()

    private fun read(): Map<String, TitleTranslation> = runCatching {
        json.decodeFromString(serializer, readFileBytes(file)?.decodeToString() ?: return emptyMap())
    }.getOrDefault(emptyMap())

    fun get(itemUrl: String): TitleTranslation? = synchronized(lock) { read()[itemUrl] }

    fun set(itemUrl: String, value: TitleTranslation) = synchronized(lock) {
        writeFileAtomically(file, json.encodeToString(serializer, read() + (itemUrl to value)).encodeToByteArray())
    }
}
