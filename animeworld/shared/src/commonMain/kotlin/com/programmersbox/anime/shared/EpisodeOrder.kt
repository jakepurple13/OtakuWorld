package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel

/** Sources list the newest episode first. */
fun KmpInfoModel.episodesOldestFirst(): List<KmpChapterModel> = chapters.reversed()

/** 1-based ranges, oldest first. One range when [count] <= [size]. */
fun episodeRanges(count: Int, size: Int = 24): List<IntRange> =
    (1..count step size).map { it..minOf(it + size - 1, count) }

data class ResumeTarget(val index: Int, val episode: KmpChapterModel, val positionMs: Long)

/** [oldestFirst] with the watched URLs and saved positions. Null only when there are no episodes. */
fun resumeTarget(oldestFirst: List<KmpChapterModel>, watched: Set<String>, position: (String) -> Long): ResumeTarget? {
    if (oldestFirst.isEmpty()) return null
    // The furthest episode decides, because people skip episodes they have seen elsewhere
    val furthest = oldestFirst.indexOfLast { it.url in watched || position(it.url) > 0 }
    val started = furthest >= 0 && oldestFirst[furthest].url !in watched
    val index = if (started) furthest else (furthest + 1) % oldestFirst.size
    val episode = oldestFirst[index]
    return ResumeTarget(index, episode, if (started) position(episode.url) else 0)
}
