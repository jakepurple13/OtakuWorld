package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.kmpuiviews.downloads.DownloadCompanion
import com.programmersbox.kmpuiviews.translation.files.fileExists
import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.kmpuiviews.translation.files.writeFileAtomically
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A downloaded chapter's translation, `<folder>/.translated/chapter.json`. [source] null = the
 * page language was detected. [skipped] are the page indices that weren't translated. Old files
 * without newer fields read as the defaults.
 */
@Serializable
data class ChapterTranslationInfo(
    val version: Int = 1,
    val chapterUrl: String,
    val itemUrl: String,
    val source: String?,
    val target: String,
    val pages: Int,
    val complete: Boolean = false,
    val skipped: List<Int> = emptyList(),
)

/**
 * A downloaded chapter's translated pages, kept beside its page files in `<folder>/.translated/`
 * (with a `.nomedia`, so galleries skip it). Pages are keyed by their file name without the
 * extension (`000.png` -> `.translated/000/`). Blocking file IO; call from Dispatchers.IO.
 */
class ChapterStore(val folder: String) {
    private val dir = "$folder/$DIR"
    private val infoPath = "$dir/$INFO"

    val cache: PageCache = PageCache(dir, keyOf = { pageUrl -> (filePathOf(pageUrl) ?: pageUrl).substringAfterLast('/').substringBeforeLast('.') })

    fun info(): ChapterTranslationInfo? = runCatching {
        json.decodeFromString(ChapterTranslationInfo.serializer(), readFileBytes(infoPath)?.decodeToString() ?: return null)
    }.getOrNull()

    /** Starts (or restarts) the chapter's translation: [info] is saved as not complete. */
    fun begin(info: ChapterTranslationInfo) {
        writeFileAtomically("$dir/.nomedia", ByteArray(0))
        write(info.copy(complete = false))
    }

    /** Marks the chapter complete; [skipped] are the pages that weren't translated. No-op before [begin]. */
    fun finish(skipped: List<Int>) {
        write(info()?.copy(complete = true, skipped = skipped) ?: return)
    }

    private fun write(info: ChapterTranslationInfo) =
        writeFileAtomically(infoPath, json.encodeToString(ChapterTranslationInfo.serializer(), info).encodeToByteArray())

    companion object {
        const val DIR = ".translated"
        const val INFO = "chapter.json"

        /** Registered with the download sweep, so a deleted chapter's store goes with it. */
        val COMPANION = DownloadCompanion(DIR, INFO)

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        /** The store for a downloaded page URL (`file://<folder>/<name>`), when `<folder>/.translated/chapter.json` exists. */
        fun forPage(pageUrl: String): ChapterStore? {
            val folder = filePathOf(pageUrl)?.substringBeforeLast('/', "")?.ifEmpty { null } ?: return null
            return ChapterStore(folder).takeIf { fileExists(it.infoPath) }
        }
    }
}

/** The local path of a `file:` page URL (downloaded chapters, spaces as `%20`); null for any other URL. */
internal fun filePathOf(url: String): String? =
    if (url.startsWith("file:")) url.removePrefix("file://").removePrefix("file:").replace("%20", " ") else null
