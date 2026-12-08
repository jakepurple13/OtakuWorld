package com.programmersbox.manga.shared.downloads

import androidx.compose.ui.state.ToggleableState

/** Selected chapters on the Downloads screen, keyed by chapter folder; a manga is selected when all its chapters are. */
internal typealias DownloadSelection = Set<String>

internal fun DownloadSelection.mangaState(chapterFolders: Collection<String>): ToggleableState {
    val picked = chapterFolders.count { it in this }
    return when {
        picked == 0 -> ToggleableState.Off
        picked == chapterFolders.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
}

/** Selects every chapter of the manga, or clears them when all were already selected. */
internal fun DownloadSelection.toggleManga(chapterFolders: Collection<String>): DownloadSelection =
    if (mangaState(chapterFolders) == ToggleableState.On) this - chapterFolders.toSet() else this + chapterFolders

internal fun DownloadSelection.toggleChapter(chapterFolder: String): DownloadSelection =
    if (chapterFolder in this) this - chapterFolder else this + chapterFolder

/** Drops chapters that are no longer downloaded. */
internal fun DownloadSelection.keepOnly(downloaded: Map<String, Map<String, List<DownloadedChapters>>>): DownloadSelection {
    val all = downloaded.values.flatMapTo(mutableSetOf()) { it.keys }
    return filterTo(mutableSetOf()) { it in all }
}

/** How many manga have at least one selected chapter. */
internal fun DownloadSelection.mangaCount(downloaded: Map<String, Map<String, List<DownloadedChapters>>>): Int =
    downloaded.values.count { chapters -> chapters.keys.any { it in this } }
