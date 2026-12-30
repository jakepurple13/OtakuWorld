package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.kmpuiviews.translation.files.writeFileAtomically
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * One value per title (keyed by item URL) in one JSON file, plus the last [MAX_RECENT] target
 * languages picked in the reader (all titles) in [recentFile]. Blocking file IO; call from Dispatchers.IO.
 */
class TitleMapFile<T>(
    private val file: String,
    serializer: KSerializer<T>,
    private val recentFile: String = defaultRecentFile(file),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), serializer)
    private val lock = Mutex()

    private fun read(): Map<String, T> = runCatching {
        json.decodeFromString(serializer, readFileBytes(file)?.decodeToString() ?: return emptyMap())
    }.getOrDefault(emptyMap())

    suspend fun get(itemUrl: String): T? = lock.withLock { read()[itemUrl] }

    suspend fun set(itemUrl: String, value: T) = lock.withLock {
        writeFileAtomically(file, json.encodeToString(serializer, read() + (itemUrl to value)).encodeToByteArray())
    }

    /** Target languages picked in the reader, most recent first. */
    suspend fun recentTargets(): List<String> = lock.withLock { readRecent() }

    suspend fun addRecentTarget(code: String) = lock.withLock {
        val recent = (listOf(code) + readRecent().filter { it != code }).take(MAX_RECENT)
        writeFileAtomically(recentFile, json.encodeToString(recentSerializer, recent).encodeToByteArray())
    }

    private val recentSerializer = ListSerializer(String.serializer())

    private fun readRecent(): List<String> = runCatching {
        json.decodeFromString(recentSerializer, readFileBytes(recentFile)?.decodeToString() ?: return emptyList())
    }.getOrDefault(emptyList())

    companion object {
        const val MAX_RECENT = 5

        /** Where the recent languages live when no other file is given: beside [file]. */
        fun defaultRecentFile(file: String): String = file.removeSuffix(".json") + "-recent-targets.json"
    }
}
