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

internal fun DownloadSidecar.toChapterWatched(): ChapterWatched =
    ChapterWatched(url = chapterUrl, name = chapterName, favoriteUrl = itemUrl)

internal fun unreadCount(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): Int =
    chapterFolders.count { states[it] == ChapterReadState.Unread }

internal fun hasUntracked(chapterFolders: Collection<String>, states: Map<String, ChapterReadState>): Boolean =
    chapterFolders.any { states[it] == ChapterReadState.Untracked }
