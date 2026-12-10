package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.scriptFor
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * detect -> read -> translate -> clean -> letter -> cache, as one cancellable [Flow].
 * Only extracted text reaches [translator]; the page image never leaves the device.
 */
class PagePipeline(
    private val stages: StageFactory,
    private val translator: TranslationHandler,
    private val cache: PageCache,
) {
    fun run(
        pageUrl: String,
        image: PixelImage,
        source: String?,
        target: String,
        sizeFraction: Float = 0.9f,
    ): Flow<PageStage> = flow {
        val targetLang = target.normalizeLang()
        val requested = source?.normalizeLang()?.takeUnless { it.isEmpty() || it == "all" }?.primaryLang()

        cache.get(pageUrl, targetLang)?.let { emit(it); return@flow }

        emit(PageStage.Finding)
        val found = guarded {
            val detected = stages.detector().detect(image)
            if (detected.isEmpty()) return@guarded emptyList()
            currentCoroutineContext().ensureActive()
            stages.reader(scriptFor(requested ?: "ja")).read(image, detected)
        }.getOrElse { emit(it.failed()); return@flow }
        if (found.isEmpty()) {
            emit(PageStage.NoText)
            return@flow
        }

        var bubbles = found
        var sourceLang = requested
        if (sourceLang == null) {
            val joined = bubbles.mapNotNull { it.normalizedText("") }.joinToString(" ")
            if (joined.isEmpty()) {
                emit(PageStage.NoText)
                return@flow
            }
            val detected = guarded { translator.detectLanguage(joined) }
                .getOrElse { emit(it.failed()); return@flow }
                ?.normalizeLang()?.primaryLang()
            if (detected.isNullOrEmpty()) {
                emit(PageStage.Failed("Couldn't tell the page language"))
                return@flow
            }
            sourceLang = detected
            if (scriptFor(detected) != scriptFor("ja")) {
                bubbles = guarded { stages.reader(scriptFor(detected)).read(image, bubbles) }
                    .getOrElse { emit(it.failed()); return@flow }
            }
        }

        emit(PageStage.Found(bubbles, image.width, image.height))
        if (bubbles.none { it.normalizedText(sourceLang) != null }) {
            emit(PageStage.NoText)
            return@flow
        }
        if (sourceLang == targetLang.primaryLang()) {
            emit(PageStage.SameLanguage)
            return@flow
        }

        val translated = guarded {
            bubbles.map { bubble ->
                currentCoroutineContext().ensureActive()
                val text = bubble.normalizedText(sourceLang) ?: return@map bubble
                bubble.copy(translation = translator.translate(text, sourceLang, targetLang))
            }
        }.getOrElse { emit(it.failed()); return@flow }

        emit(PageStage.Lettering)
        val done = guarded {
            currentCoroutineContext().ensureActive()
            val cleaned = stages.cleaner().clean(image, translated)
            currentCoroutineContext().ensureActive()
            val rendered = stages.letterer().letter(cleaned, translated, sizeFraction)
            currentCoroutineContext().ensureActive()
            cache.put(
                PageResult(pageUrl, image.width, image.height, sourceLang, targetLang, translated),
                rendered,
                cleaned,
            )
        }.getOrElse { emit(it.failed()); return@flow }
        emit(done)
    }.flowOn(Dispatchers.Default)
}

/** Runs [block], turning every exception except cancellation into a failed [Result]. */
private inline fun <T> guarded(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

private fun Throwable.failed() = PageStage.Failed(message ?: "Translation failed")

/** Lowercase BCP-47 with `-` separators, e.g. " JA_jp " -> "ja-jp". */
internal fun String.normalizeLang() = trim().lowercase().replace('_', '-')

internal fun String.primaryLang() = substringBefore('-')

/**
 * OCR joins lines with `\n`. CJK text has no spaces between lines, other scripts do.
 * Returns null for a blank bubble so it is skipped. [lang] is a primary subtag.
 */
private fun Bubble.normalizedText(lang: String?): String? {
    val separator = if (lang == "ja" || lang == "zh") "" else " "
    return source.lines().map { it.trim() }.filter { it.isNotEmpty() }
        .joinToString(separator).replace(Regex("\\s+"), " ").trim()
        .ifEmpty { null }
}
