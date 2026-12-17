package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.translation.EngineKind
import com.programmersbox.kmpuiviews.translation.TranslationEngine
import com.programmersbox.kmpuiviews.translation.TranslationUnavailable
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.notifier.ProgressHandle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Offline translation. Downloads the library and models on first use, then translates through the direction chain.
 * Translations downloading at the same time share one progress banner, closed when the last of them ends.
 */
class BergamotEngine(
    private val downloads: BergamotDownloads,
    private val store: BergamotModelStore,
    private val runtime: BergamotRuntime,
    private val notifier: InAppNotifier,
) : TranslationEngine {
    override val kind = EngineKind.Bergamot

    private val bannerLock = Any()
    private var banner: ProgressHandle? = null
    private var bannerUsers = 0

    override suspend fun targets(): List<String> = try {
        store.targets()
    } catch (e: CancellationException) {
        throw e
    } catch (_: BergamotIndexUnavailable) {
        emptyList()
    }

    override suspend fun translate(text: String, source: String, target: String): String {
        if (!runtime.isSupported) {
            throw TranslationUnavailable(
                "The offline translator doesn't run on this computer. Pick Ollama or Custom in Settings → Translation.",
            )
        }
        if (source == target) return text
        val missing = downloads.missing(source, target)
        if (missing.isNotEmpty()) {
            val banner = openBanner()
            try {
                for (item in missing) {
                    banner.update(subtitle = "${item.label} · ${mb(0)} of ${mb(item.bytes)} MB")
                    downloads.download(item) { done, total ->
                        banner.update(
                            subtitle = "${item.label} · ${mb(done)} of ${mb(total)} MB",
                            fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null,
                        )
                    }
                }
            } finally {
                closeBanner()
            }
        }
        val chain = store.filesFor(source, target) ?: throw BergamotNoRoute(source, target)
        return chain.fold(text) { current, model -> runtime.translate(current, model) }
    }

    /** Counts the user only once the banner exists, so a throwing [InAppNotifier.progress] leaves the count alone. */
    private fun openBanner(): ProgressHandle = synchronized(bannerLock) {
        val handle = banner ?: notifier.progress("Downloading offline translator").also { banner = it }
        bannerUsers++
        handle
    }

    private fun closeBanner(): Unit = synchronized(bannerLock) {
        if (--bannerUsers > 0) return
        banner?.dismiss()
        banner = null
    }

    private fun mb(bytes: Long) = String.format(Locale.ROOT, "%.1f", bytes / 1_000_000.0)
}
