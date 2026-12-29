package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.manga.pagetranslate.model.LetterStyle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * [source] null = the source's own language; [AUTO_DETECT] = detect it even when the source states one.
 * [style] is always saved for the title; [remember] says whether [source] and [target] are (the
 * reader's Remember switch). Old files without them read as the defaults.
 */
@Serializable
data class TitleTranslation(
    val enabled: Boolean,
    val source: String?,
    val target: String?,
    val style: LetterStyle = LetterStyle(),
    val remember: Boolean = true,
) {
    companion object {
        /** The user picked Auto-detect for this title. */
        const val AUTO_DETECT = com.programmersbox.kmpuiviews.translation.AUTO_DETECT
    }
}

/**
 * Per-title "remember translation" prefs in one JSON file, plus the last [MAX_RECENT] target
 * languages picked in the reader (all titles) in [recentFile]. Blocking file IO; call from Dispatchers.IO.
 */
class TitlePrefs(
    private val file: String,
    private val recentFile: String = file.removeSuffix(".json") + "-recent-targets.json",
) {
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
    }
}

/** App-wide page-translation prefs. Old files without newer fields read as the defaults. */
@Serializable
data class PageTranslateSettings(
    /** The first Translate chapter was confirmed, so a ready setup enqueues without the prompt. */
    val chapterPromptSeen: Boolean = false,
)

/** [PageTranslateSettings] in one JSON file, `<rootDir>/pagetranslate/prefs.json`. Blocking file IO; call from Dispatchers.IO. */
class PageTranslatePrefs(private val file: String) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Mutex()

    private fun read(): PageTranslateSettings = runCatching {
        json.decodeFromString(PageTranslateSettings.serializer(), readFileBytes(file)?.decodeToString() ?: return PageTranslateSettings())
    }.getOrDefault(PageTranslateSettings())

    suspend fun chapterPromptSeen(): Boolean = lock.withLock { read().chapterPromptSeen }

    suspend fun setChapterPromptSeen(seen: Boolean = true) = lock.withLock {
        writeFileAtomically(file, json.encodeToString(PageTranslateSettings.serializer(), read().copy(chapterPromptSeen = seen)).encodeToByteArray())
    }
}
