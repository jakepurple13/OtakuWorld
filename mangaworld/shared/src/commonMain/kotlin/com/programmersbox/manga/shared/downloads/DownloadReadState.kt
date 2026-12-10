package com.programmersbox.manga.shared.downloads

import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar

/** Read state of a downloaded chapter; [Untracked] when the download has no sidecar to match it by. */
internal enum class ChapterReadState { Read, Unread, Untracked }

internal enum class DownloadFilter { All, Unread, Read }

/** Read state per chapter folder: read when its sidecar's chapter url is in [readUrls]. */
internal fun readStates(sidecars: Map<String, DownloadSidecar?>, readUrls: Set<String>): Map<String, ChapterReadState> =
    sidecars.mapValues { (_, sidecar) ->
        when {
            sidecar == null -> ChapterReadState.Untracked
            sidecar.chapterUrl in readUrls -> ChapterReadState.Read
            else -> ChapterReadState.Unread
        }
    }

/** All keeps everything; Unread and Read keep only tracked chapters in that state. */
internal fun DownloadFilter.keeps(state: ChapterReadState?): Boolean = when (this) {
    DownloadFilter.All -> true
    DownloadFilter.Unread -> state == ChapterReadState.Unread
    DownloadFilter.Read -> state == ChapterReadState.Read
}

/** Drops chapters [filter] hides, then manga left with none. */
internal fun Map<String, Map<String, List<DownloadedChapters>>>.filteredBy(
    filter: DownloadFilter,
    states: Map<String, ChapterReadState>,
): Map<String, Map<String, List<DownloadedChapters>>> {
    if (filter == DownloadFilter.All) return this
    return mapValues { (_, chapters) -> chapters.filterKeys { filter.keeps(states[it]) } }
        .filterValues { it.isNotEmpty() }
}

/** The chapters of one manga [this] filter shows; manga-level selection must only take these. */
internal fun DownloadFilter.visibleFolders(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): List<String> =
    chapterFolders.filter { keeps(states[it]) }

/** A bulk mark: the chapter folders whose state would change, and how many picked chapters can't be tracked. */
internal data class BulkRead(val toChange: List<String>, val skipped: Int)

internal fun bulkRead(selected: Collection<String>, states: Map<String, ChapterReadState>, read: Boolean): BulkRead {
    val target = if (read) ChapterReadState.Read else ChapterReadState.Unread
    val tracked = selected.filter { states[it] == ChapterReadState.Read || states[it] == ChapterReadState.Unread }
    return BulkRead(toChange = tracked.filter { states[it] != target }, skipped = selected.size - tracked.size)
}

/** What a hand toggle did: wrote the change, or nothing because the chapter is untracked or its source incognito. */
internal enum class ReadToggle { Marked, Untracked, Incognito }

/**
 * Largest power-of-two downsample that still leaves the page at least twice the slot size, so a
 * thumbnail never decodes a full page.
 */
internal fun thumbnailSampleSize(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Int {
    var sample = 1
    while (width / (sample * 2) >= targetWidth * 2 && height / (sample * 2) >= targetHeight * 2) sample *= 2
    return sample
}

internal fun DownloadSidecar.toChapterWatched(): ChapterWatched =
    ChapterWatched(url = chapterUrl, name = chapterName, favoriteUrl = itemUrl)

internal fun unreadCount(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): Int =
    chapterFolders.count { states[it] == ChapterReadState.Unread }

internal fun hasUntracked(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): Boolean =
    chapterFolders.any { states[it] == ChapterReadState.Untracked }
