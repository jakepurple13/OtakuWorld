package com.programmersbox.anime.shared

import com.programmersbox.kmpmodels.CHAPTER_GROUP
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel

/** Sources list the newest episode first. */
fun KmpInfoModel.episodesOldestFirst(): List<KmpChapterModel> = chapters.reversed()

/** Null when [url] is the newest episode of its group, such as the dubbed ones, or isn't in the show. */
fun KmpInfoModel.nextEpisode(url: String): KmpChapterModel? {
    val episodes = episodesOldestFirst()
    // Some sources list an episode twice, so this is the one after both
    val index = episodes.indexOfLast { it.url == url }
    return episodes.neighbor(index, 1)
}

/** Null when [url] is the oldest episode of its group or isn't in the show. */
fun KmpInfoModel.previousEpisode(url: String): KmpChapterModel? {
    val episodes = episodesOldestFirst()
    return episodes.neighbor(episodes.indexOfFirst { it.url == url }, -1)
}

private fun List<KmpChapterModel>.neighbor(index: Int, step: Int): KmpChapterModel? {
    val episode = getOrNull(index) ?: return null
    return getOrNull(index + step)?.takeIf { it.extras[CHAPTER_GROUP] == episode.extras[CHAPTER_GROUP] }
}

/** 1-based ranges, oldest first. One range when [count] <= [size]. */
fun episodeRanges(count: Int, size: Int = 24): List<IntRange> =
    (1..count step size).map { it..minOf(it + size - 1, count) }

data class ResumeTarget(val index: Int, val episode: KmpChapterModel, val positionMs: Long)

/**
 * [oldestFirst] with the watched URLs and saved positions. After the newest episode of a group, such as the dubbed ones,
 * that group starts over. Null only when there are no episodes.
 */
fun resumeTarget(oldestFirst: List<KmpChapterModel>, watched: Set<String>, position: (String) -> Long): ResumeTarget? {
    if (oldestFirst.isEmpty()) return null
    // The furthest episode decides, because people skip episodes they have seen elsewhere
    val furthest = oldestFirst.indexOfLast { it.url in watched || position(it.url) > 0 }
    val started = furthest >= 0 && oldestFirst[furthest].url !in watched
    val index = when {
        started -> furthest
        oldestFirst.neighbor(furthest, 1) != null -> furthest + 1
        else -> {
            val group = oldestFirst[furthest.coerceAtLeast(0)].extras[CHAPTER_GROUP]
            oldestFirst.indexOfFirst { it.extras[CHAPTER_GROUP] == group }
        }
    }
    val episode = oldestFirst[index]
    return ResumeTarget(index, episode, if (started) position(episode.url) else 0)
}
