package com.programmersbox.manga.pagetranslate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.SourceScript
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
        chapterLang: String? = null,
    ): Flow<PageStage> = flow {
        val targetLang = target.normalizeLang()
        val requested = source?.normalizeLang()?.takeUnless { it.isAutoDetect() }?.primaryLang()
        val remembered = chapterLang?.normalizeLang()?.takeUnless { it.isAutoDetect() }?.primaryLang()
        // Unknown language: Paddle reads Latin, Cyrillic, Chinese and kana well enough to detect on.
        val firstScript = (requested ?: remembered)?.let(::scriptFor) ?: SourceScript.PaddleBuiltIn

        cache.get(pageUrl, targetLang)?.let { emit(it); return@flow }

        // Webtoon strips need slicing first; detection on the whole strip is useless and can run out of memory.
        val longSide = maxOf(image.width, image.height).toLong()
        val shortSide = minOf(image.width, image.height).toLong()
        if (longSide > MAX_ASPECT * shortSide) {
            emit(PageStage.Failed("Long-strip pages aren't supported yet", retryable = false))
            return@flow
        }

        emit(PageStage.Finding)
        val found = guarded {
            val detected = stages.detector().detect(image)
            if (detected.isEmpty()) return@guarded emptyList()
            currentCoroutineContext().ensureActive()
            stages.reader(firstScript).read(image, detected)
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
                ?.normalizeLang()?.primaryLang()?.ifEmpty { null }
            // Kana only appears in Japanese; the detector can call short kanji-heavy text zh.
            sourceLang = (if (joined.any { it.isKana() }) "ja" else detected) ?: remembered
            if (sourceLang == null) {
                emit(PageStage.Failed("Couldn't tell the page language", retryable = false))
                return@flow
            }
            // Paddle mangles vertical Japanese: re-read with the reader for the language found.
            if (scriptFor(sourceLang) != firstScript) {
                bubbles = guarded { stages.reader(scriptFor(sourceLang)).read(image, bubbles) }
                    .getOrElse { emit(it.failed()); return@flow }
            }
        }

        emit(PageStage.Found(bubbles, image.width, image.height, sourceLang))
        if (bubbles.none { it.normalizedText(sourceLang) != null }) {
            emit(PageStage.NoText)
            return@flow
        }
        if (sourceLang == targetLang.primaryLang()) {
            emit(PageStage.SameLanguage)
            return@flow
        }

        // One bubble at a time, in order; blank bubbles count as done straight away.
        val total = bubbles.size
        emit(PageStage.Translating(bubbles, image.width, image.height, done = 0, total = total))
        val translated = ArrayList<Bubble>(total)
        for (bubble in bubbles) {
            currentCoroutineContext().ensureActive()
            val text = bubble.normalizedText(sourceLang)
            translated += if (text == null) {
                bubble
            } else {
                val translation = guarded { translator.translate(text, sourceLang, targetLang) }
                    .getOrElse { emit(it.failed()); return@flow }
                bubble.copy(translation = translation)
            }
            emit(PageStage.Translating(bubbles, image.width, image.height, done = translated.size, total = total))
        }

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

    private companion object {
        /** Pages longer than this many times their width (or wider than tall) are long strips. */
        const val MAX_ASPECT = 3
    }
}

/**
 * Runs [block], turning every exception except cancellation into a failed [Result]. An
 * [OutOfMemoryError] (a huge page) fails the page too; other errors still propagate.
 */
private inline fun <T> guarded(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    } catch (e: OutOfMemoryError) {
        Result.failure(e)
    }

private fun Throwable.failed() = when (this) {
    is OutOfMemoryError -> PageStage.Failed("Page too large to translate")
    is PageTranslationUnsupported -> PageStage.Failed(message ?: "Page translation isn't supported", retryable = false)
    else -> PageStage.Failed(message ?: "Translation failed")
}

/** Mihon's languages for multi-language sources, and blank: the page language is detected instead. */
internal fun String.isAutoDetect() = isEmpty() || this == "all" || this == "other" || this == "multi"

private fun Char.isKana() = this in '\u3040'..'\u30FF'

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
