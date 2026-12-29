package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.kmpuiviews.translation.files.currentTimeMillis
import com.programmersbox.kmpuiviews.translation.files.deleteRecursively
import com.programmersbox.kmpuiviews.translation.files.fileExists
import com.programmersbox.kmpuiviews.translation.files.lastModified
import com.programmersbox.kmpuiviews.translation.files.listDirNames
import com.programmersbox.kmpuiviews.translation.files.listFileNames
import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.kmpuiviews.translation.files.sha1Hex
import com.programmersbox.kmpuiviews.translation.files.totalBytes
import com.programmersbox.kmpuiviews.translation.files.touch
import com.programmersbox.kmpuiviews.translation.files.usableSpace
import com.programmersbox.kmpuiviews.translation.files.writeFileAtomically
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.PageResult
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.model.decodePng
import com.programmersbox.manga.pagetranslate.model.encodePng
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.minutes

/**
 * On-disk cache of translated pages: `<dir>/<keyOf(pageUrl)>/{page.json, clean.png, <target>.png}`.
 * Every [put] after the first bumps [PageResult.revision], and the rendered file is then
 * `<target>.<revision>.png`: each render gets a new name, so an image loader that caches by URL
 * never serves an older lettering. [put] keeps the rendered file the previous `page.json` pointed
 * at (it may still be on screen) and deletes older ones.
 *
 * `page.json` always describes the latest [put]. [get] only hits when its target equals the
 * target stored in `page.json` and `<target>.png` exists, so a page cached for another target
 * misses and gets re-translated (which then replaces the cache for that page).
 *
 * `page.json`'s mtime is the page's last use ([put] and every [get] hit set it from [now]);
 * [trim] drops the least recently used pages first.
 */
class PageCache(
    private val dir: String,
    private val keyOf: (String) -> String = ::sha1Hex,
    private val now: () -> Long = { currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun pageDir(pageUrl: String) = "$dir/${keyOf(pageUrl)}"
    private fun renderedName(target: String, revision: Int) =
        target.replace(Regex("[^A-Za-z0-9_-]"), "_") + (if (revision == 0) "" else ".$revision") + ".png"

    private fun readResult(base: String): PageResult? = runCatching {
        json.decodeFromString(PageResult.serializer(), readFileBytes("$base/page.json")?.decodeToString() ?: return null)
    }.getOrNull()

    /** The page's stored result (any target), without its images; null when not cached. */
    internal fun storedResult(pageUrl: String): PageResult? = readResult(pageDir(pageUrl))

    /** When the page was last put or hit by [get]; 0 when not cached. */
    internal fun lastUsed(pageUrl: String): Long = lastModified("${pageDir(pageUrl)}/page.json")

    fun get(pageUrl: String, target: String): PageStage.Done? {
        val base = pageDir(pageUrl)
        val result = readResult(base) ?: return null
        if (result.targetLang != target) return null
        val rendered = "$base/${renderedName(target, result.revision)}"
        val cleaned = "$base/clean.png"
        if (!fileExists(rendered) || !fileExists(cleaned)) return null
        touch("$base/page.json", now())
        return PageStage.Done(result, rendered, cleaned)
    }

    /**
     * The page's last reading (bubbles with their source text, any target) and its cleaned image,
     * so it can be lettered for another target without reading it again. Null when not cached.
     */
    fun reading(pageUrl: String): Pair<PageResult, PixelImage>? {
        val base = pageDir(pageUrl)
        val result = readResult(base) ?: return null
        val cleaned = runCatching { readFileBytes("$base/clean.png")?.let(::decodePng) }.getOrNull() ?: return null
        return result to cleaned
    }

    /**
     * [cleaned] null keeps the cleaned image already cached (a bubble re-lettered on the same page).
     * [result]'s revision is ignored: it becomes the stored revision + 1 (0 for a new page).
     */
    fun put(result: PageResult, rendered: PixelImage, cleaned: PixelImage?): PageStage.Done {
        val base = pageDir(result.pageUrl)
        val stored = readResult(base)
        val revised = result.copy(revision = stored?.let { it.revision + 1 } ?: 0)
        val renderedPath = "$base/${renderedName(revised.targetLang, revised.revision)}"
        val cleanedPath = "$base/clean.png"
        val previous = stored?.let { renderedName(it.targetLang, it.revision) }
        // page.json last: a get never sees a result whose images are missing.
        writeFileAtomically(renderedPath, rendered.encodePng())
        if (cleaned != null) writeFileAtomically(cleanedPath, cleaned.encodePng())
        writeFileAtomically("$base/page.json", json.encodeToString(PageResult.serializer(), revised).encodeToByteArray())
        touch("$base/page.json", now())
        // The previous lettering may still be on screen (held while the new one wipes in): it goes on the next put.
        val keep = setOf(renderedName(revised.targetLang, revised.revision), previous, "clean.png")
        listFileNames(base).filter { it.endsWith(".png") && it !in keep }.forEach { deleteRecursively("$base/$it") }
        return PageStage.Done(revised, renderedPath, cleanedPath)
    }

    fun remove(pageUrl: String) = deleteRecursively(pageDir(pageUrl))

    fun sizeBytes(): Long = totalBytes(dir)

    /** Deletes least-recently-used page dirs until the total is <= [targetBytes]; skips dirs used after [protectAfter]. */
    fun trim(targetBytes: Long, protectAfter: Long) {
        // A dir without page.json (a put in flight, or one cut short) is dated by the dir itself,
        // so protectAfter covers a put still writing its images.
        val pages = listDirNames(dir).map { "$dir/$it" }.map { path ->
            val usedAt = lastModified("$path/page.json").takeIf { it > 0 } ?: lastModified(path)
            Triple(path, usedAt, totalBytes(path))
        }
        var total = pages.sumOf { it.third }
        for ((path, usedAt, bytes) in pages.sortedBy { it.second }) {
            if (total <= targetBytes) return
            if (usedAt > protectAfter) continue
            deleteRecursively(path)
            total -= bytes
        }
    }

    /**
     * Keeps the cache bounded: over [capBytes] it trims to 80 % of it, and with less than
     * [LOW_SPACE] free it trims to half of it. A page used in the last [PROTECT] stays.
     */
    fun trimIfNeeded(capBytes: Long = CAP_BYTES, freeSpace: () -> Long = { usableSpace(dir) }) {
        val size = sizeBytes()
        val target = when {
            freeSpace() < LOW_SPACE -> capBytes / 2
            size > capBytes -> capBytes * 8 / 10
            else -> return
        }
        if (size > target) trim(target, protectAfter = now() - PROTECT.inWholeMilliseconds)
    }

    fun clearAll() = deleteRecursively(dir)

    /** Deletes every page except those used in the last [PROTECT] (on screen in a reader, or still being written). */
    fun clearUnused() = trim(0, protectAfter = now() - PROTECT.inWholeMilliseconds)

    companion object {
        const val CAP_BYTES = 300L shl 20
        const val LOW_SPACE = 1L shl 30
        val PROTECT = 5.minutes
    }
}
