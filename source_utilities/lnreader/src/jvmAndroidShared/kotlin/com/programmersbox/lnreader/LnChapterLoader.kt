package com.programmersbox.lnreader

import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnPluginCalls
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val PAGE_PARALLELISM = 4
private const val MAX_PAGES = 10_000

/**
 * Gets the chapters that a plugin lists on pages of their own. Pages from an earlier load are used again, as long as
 * the first and the last of them show that nothing moved.
 */
internal class LnChapterLoader(private val calls: LnPluginCalls, private val cache: LnChapterCache) {

    /** Oldest first. [path] is the path that [novel] was asked for with. */
    suspend fun load(path: String, novel: LnNovel, hasParsePage: Boolean): List<LnChapter> {
        val given = novel.chapters
        val total = novel.totalPages
        val chapters = if (total == null || !hasParsePage || (total <= 1 && given.isNotEmpty())) {
            given
        } else {
            check(total <= MAX_PAGES) { "${novel.name} has too many chapter pages: $total" }
            val pages = pages(path, given, total)
            (1..total).flatMap { pages[it].orEmpty() }
        }
        return chapters.distinctBy { it.path }
    }

    private suspend fun pages(path: String, given: List<LnChapter>, total: Int): Map<Int, List<LnChapter>> {
        val saved = cache.load(path).mapKeys { it.key.toIntOrNull() ?: 0 }
        val last = saved.keys.maxOrNull()
        val first = if (given.isEmpty()) emptyMap() else mapOf(1 to given)
        val toCheck = setOfNotNull(1, last).filter { it in saved && it <= total && it !in first }
        val checked = first + fetch(path, toCheck)

        val isUnchanged = last == null || last <= total &&
            saved[1]?.let { it.known() == checked[1]?.known() } != false &&
            checked[last].orEmpty().known().containsAll(saved.getValue(last).known())
        if (!isUnchanged) cache.clear(path)
        // New pages are fetched after this. If they were saved first and the load was cut off, the page that used to be
        // the last one would look complete the next time.
        checked.forEach { (page, chapters) -> save(path, page, chapters) }

        val known = if (isUnchanged) saved + checked else checked
        return known + fetch(path, (1..total) - known.keys) { page, chapters -> save(path, page, chapters) }
    }

    private suspend fun fetch(
        path: String,
        pages: List<Int>,
        onPage: suspend (page: Int, chapters: List<LnChapter>) -> Unit = { _, _ -> },
    ): Map<Int, List<LnChapter>> = coroutineScope {
        val limit = Semaphore(PAGE_PARALLELISM)
        pages.map { page ->
            async { limit.withPermit { page to calls.parsePage(path, page.toString()).also { onPage(page, it) } } }
        }.awaitAll().toMap()
    }

    /** An empty page is not saved, so that it is asked for again. */
    private suspend fun save(path: String, page: Int, chapters: List<LnChapter>) {
        if (chapters.isNotEmpty()) cache.save(path, page.toString(), chapters)
    }

    /** What makes a chapter the same one. Release times such as "2 hours ago" differ on each load. */
    private fun List<LnChapter>.known() = map { Triple(it.path, it.name, it.chapterNumber) }
}
