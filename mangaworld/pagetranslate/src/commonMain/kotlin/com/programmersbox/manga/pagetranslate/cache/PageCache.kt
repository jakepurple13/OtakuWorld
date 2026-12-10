package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.decodePng
import com.programmersbox.manga.pagetranslate.model.encodePng
import kotlinx.serialization.json.Json

/**
 * On-disk cache of translated pages: `<dir>/<sha1(pageUrl)>/{page.json, clean.png, <target>.png}`.
 *
 * `page.json` always describes the latest [put]. [get] only hits when its target equals the
 * target stored in `page.json` and `<target>.png` exists, so a page cached for another target
 * misses and gets re-translated (which then replaces the cache for that page).
 */
class PageCache(private val dir: String) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun pageDir(pageUrl: String) = "$dir/${sha1Hex(pageUrl)}"
    private fun renderedName(target: String) = target.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".png"

    fun get(pageUrl: String, target: String): PageStage.Done? {
        val base = pageDir(pageUrl)
        val result = runCatching {
            json.decodeFromString(PageResult.serializer(), readFileBytes("$base/page.json")?.decodeToString() ?: return null)
        }.getOrNull() ?: return null
        if (result.targetLang != target) return null
        val rendered = "$base/${renderedName(target)}"
        val cleaned = "$base/clean.png"
        if (!fileExists(rendered) || !fileExists(cleaned)) return null
        return PageStage.Done(result, rendered, cleaned)
    }

    /**
     * The page's last reading (bubbles with their source text, any target) and its cleaned image,
     * so it can be lettered for another target without reading it again. Null when not cached.
     */
    fun reading(pageUrl: String): Pair<PageResult, PixelImage>? {
        val base = pageDir(pageUrl)
        val result = runCatching {
            json.decodeFromString(PageResult.serializer(), readFileBytes("$base/page.json")?.decodeToString() ?: return null)
        }.getOrNull() ?: return null
        val cleaned = runCatching { readFileBytes("$base/clean.png")?.let(::decodePng) }.getOrNull() ?: return null
        return result to cleaned
    }

    fun put(result: PageResult, rendered: PixelImage, cleaned: PixelImage): PageStage.Done {
        val base = pageDir(result.pageUrl)
        val renderedPath = "$base/${renderedName(result.targetLang)}"
        val cleanedPath = "$base/clean.png"
        // page.json last: a get never sees a result whose images are missing.
        writeFileAtomically(renderedPath, rendered.encodePng())
        writeFileAtomically(cleanedPath, cleaned.encodePng())
        writeFileAtomically("$base/page.json", json.encodeToString(PageResult.serializer(), result).encodeToByteArray())
        return PageStage.Done(result, renderedPath, cleanedPath)
    }

    fun clearAll() = deleteRecursively(dir)
}
