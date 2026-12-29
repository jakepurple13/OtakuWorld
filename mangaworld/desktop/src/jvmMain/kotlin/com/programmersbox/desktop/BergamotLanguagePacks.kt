package com.programmersbox.desktop

import com.programmersbox.kmpuiviews.translation.DesktopTranslationSettings
import com.programmersbox.kmpuiviews.translation.EngineKind
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotDownload
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotDownloadError
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotDownloads
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotInstallDeleted
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotNoRoute
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * The offline translator's library and models as page translation's pack step. Only while
 * Bergamot is the engine: Ollama and Custom have nothing to download. Not part of the reader's
 * To-list pack check ([missingOf] is empty).
 */
class BergamotLanguagePacks internal constructor(
    private val engineKind: suspend () -> EngineKind,
    private val list: suspend (source: String, target: String) -> List<BergamotDownload>,
    private val library: suspend () -> BergamotDownload?,
    private val fetch: suspend (item: BergamotDownload, onBytes: (done: Long, total: Long) -> Unit) -> Unit,
) : LanguagePacks {
    constructor(downloads: BergamotDownloads, settings: DesktopTranslationSettings) :
        this(settings::engineKind, downloads::missing, downloads::missingLibrary, downloads::download)

    /** What [missing] listed, by pack id, so [download] fetches the same item. */
    private val listed = ConcurrentHashMap<String, BergamotDownload>()

    override suspend fun missing(source: String, target: String): List<TranslatorPack> {
        if (engineKind() != EngineKind.Bergamot) return emptyList()
        val items = try {
            list(source, target)
        } catch (e: BergamotNoRoute) {
            throw TranslatorPackUnavailable(e.message.orEmpty(), retryable = false)
        } catch (e: IOException) {
            throw TranslatorPackUnavailable("Couldn't load the offline model list. Check your connection and retry.", retryable = true)
        }
        return items.map(::listedPack)
    }

    /** Auto-detect: the library while it's missing; the models for the language found follow on the first page. */
    override suspend fun missingForAnyLanguage(target: String): List<TranslatorPack>? {
        if (engineKind() != EngineKind.Bergamot) return null
        return listOfNotNull(library()?.let(::listedPack))
    }

    /** Remembers [item] so [download] fetches the same one. */
    private fun listedPack(item: BergamotDownload): TranslatorPack {
        val id = when (item) {
            is BergamotDownload.Library -> LIBRARY_ID
            is BergamotDownload.Direction -> item.pair.key
        }
        listed[id] = item
        return TranslatorPack(id, item.label, item.bytes)
    }

    override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
        val generic = "Couldn't download the ${pack.label}. Check your connection and retry."
        val item = listed[pack.id] ?: throw TranslatorPackUnavailable(generic, retryable = true)
        try {
            fetch(item) { done, _ -> onBytes(done) }
        } catch (e: BergamotInstallDeleted) {
            throw TranslatorPackUnavailable("The ${pack.label} was deleted in Settings. Retry to download it again.", retryable = true)
        } catch (e: BergamotDownloadError) {
            // Our own wording (an HTTP status, a damaged file): worth showing.
            val reason = e.message?.takeIf { it.isNotBlank() && it != generic }
            throw TranslatorPackUnavailable(reason?.let { "Couldn't download the ${pack.label}: $it" } ?: generic, retryable = true)
        } catch (e: IOException) {
            // Library errors (Ktor timeouts, sockets) have raw text: keep the generic message.
            throw TranslatorPackUnavailable(generic, retryable = true)
        }
    }

    override suspend fun missingOf(codes: List<String>): Set<String> = emptySet()

    private companion object {
        const val LIBRARY_ID = "library"
    }
}
