package com.programmersbox.manga.shared.downloads

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.isRunning
import com.programmersbox.kmpuiviews.presentation.components.SelectionTranslateMode
import com.programmersbox.kmpuiviews.presentation.components.code
import com.programmersbox.manga.shared.translate.ChapterGroup
import com.programmersbox.manga.shared.translate.ChapterTranslateRequests

/** The source of a downloaded chapter: its pages are already on disk, so it never loads anything. */
internal object DownloadedChapterSource : KmpApiService {
    override val baseUrl = ""
}

/** A Downloads translate request: [groups] by title, and the chapters left out for having no sidecar. */
internal data class DownloadTranslatePlan(val groups: List<ChapterGroup>, val skippedNoSource: Int)

/**
 * Pure: the selected chapter folders as translate groups, one per title folder and item url, in
 * the order of [downloaded]. A chapter without a sidecar can't be found again, so it's skipped.
 */
internal fun planTranslate(
    selection: Set<String>,
    downloaded: Map<String, Map<String, List<DownloadedChapters>>>,
    sidecars: Map<String, DownloadSidecar?>,
): DownloadTranslatePlan {
    val groups = LinkedHashMap<Pair<String, String>, MutableList<KmpChapterModel>>()
    var skipped = 0
    downloaded.values.forEach { chapters ->
        chapters.forEach { (folder, pages) ->
            if (folder !in selection) return@forEach
            val sidecar = sidecars[folder]
            if (sidecar == null) {
                skipped++
                return@forEach
            }
            val title = pages.firstOrNull()?.folderName.orEmpty()
            groups.getOrPut(title to sidecar.itemUrl) { mutableListOf() } +=
                KmpChapterModel(sidecar.chapterName, sidecar.chapterUrl, "", sidecar.itemUrl, DownloadedChapterSource)
        }
    }
    return DownloadTranslatePlan(
        groups = groups.map { (key, chapters) -> ChapterGroup(chapters, mangaTitle = key.first, itemUrl = key.second) },
        skippedNoSource = skipped,
    )
}

/**
 * Pure: the selection bar's translate button. Cancel when every selected chapter with a sidecar
 * is queued, translating or waiting for Wi-Fi; Hidden when this build can't translate.
 */
internal fun selectionTranslateMode(
    selection: Set<String>,
    sidecars: Map<String, DownloadSidecar?>,
    states: Map<String, ChapterTranslationUiState>,
    available: Boolean,
): SelectionTranslateMode {
    if (!available) return SelectionTranslateMode.Hidden
    val tracked = selection.filter { sidecars[it] != null }
    return if (tracked.isNotEmpty() && tracked.all { states[it]?.isRunning == true }) SelectionTranslateMode.Cancel
    else SelectionTranslateMode.Translate
}

/**
 * Stops the translation of each chapter in [chapters] that has a sidecar, waiting until it's out
 * of the queue, then deletes every page, so a running translation never writes into a deleted folder.
 */
internal suspend fun cancelThenDelete(
    chapters: List<List<DownloadedChapters>>,
    sidecars: Map<String, DownloadSidecar?>,
    translation: ChapterTranslateRequests?,
    delete: (DownloadedChapters) -> Unit,
) {
    if (translation != null) {
        chapters
            .flatMap { pages -> pages.map { it.chapterFolder } }
            .distinct()
            .mapNotNull { sidecars[it]?.chapterUrl }
            .distinct()
            .forEach { translation.cancelNow(it) }
    }
    chapters.forEach { pages -> pages.forEach(delete) }
}

/**
 * Pure: the manga header's translation tail, " · N in EN" for the chapters translated into the most
 * common language, else " · N translating" while any is queued, translating or waiting for Wi-Fi.
 */
internal fun translationHeaderSuffix(
    folders: Collection<String>,
    states: Map<String, ChapterTranslationUiState>,
): String {
    val translated = folders.mapNotNull { states[it] as? ChapterTranslationUiState.Translated }
    if (translated.isNotEmpty()) {
        val (code, count) = translated.groupingBy { it.code() }.eachCount().maxBy { it.value }
        return " · $count in $code"
    }
    val running = folders.count { states[it]?.isRunning == true }
    return if (running > 0) " · $running translating" else ""
}
