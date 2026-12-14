package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.translation.TranslationUnavailable

private fun name(code: String) = TranslationLanguages.byCode(code)?.englishName ?: code

/** One download the offline translator needs before it can translate a language pair. */
sealed interface BergamotDownload {
    val bytes: Long
    val label: String

    data class Library(override val bytes: Long) : BergamotDownload {
        override val label: String get() = "Offline translator"
    }

    data class Direction(val pair: BergamotPair) : BergamotDownload {
        override val bytes: Long get() = pair.sizeBytes
        override val label: String get() = "${name(pair.from)} → ${name(pair.to)} model"
    }
}

/** No chain of Bergamot models covers the pair. Retrying won't help. */
class BergamotNoRoute(source: String, target: String) : TranslationUnavailable(
    "No offline model for ${name(source)} → ${name(target)}. Pick Ollama or Custom in Settings → Translation.",
)

class BergamotDownloads(
    private val runtime: BergamotRuntime,
    private val store: BergamotModelStore,
) {
    /** Library first (if not installed), then missing directions in route order. Throws [BergamotNoRoute] / [BergamotIndexUnavailable]. */
    suspend fun missing(source: String, target: String): List<BergamotDownload> {
        val directions = store.missing(source, target) ?: throw BergamotNoRoute(source, target)
        return listOfNotNull(missingLibrary()) + directions.map { BergamotDownload.Direction(it) }
    }

    /** The library, if it isn't installed: what every pair needs. Reads no index. */
    suspend fun missingLibrary(): BergamotDownload.Library? =
        if (runtime.isInstalled()) null else BergamotDownload.Library(runtime.libraryBytes ?: 0L)

    /** [onBytes] gets bytes fetched so far and the item's total. */
    suspend fun download(item: BergamotDownload, onBytes: (done: Long, total: Long) -> Unit) {
        when (item) {
            is BergamotDownload.Library -> runtime.install(onBytes)
            is BergamotDownload.Direction -> {
                var done = 0L
                store.install(item.pair) { delta ->
                    done += delta
                    onBytes(done, item.bytes)
                }
            }
        }
    }
}
