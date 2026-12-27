package com.programmersbox.animeworldtv.titles

import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.telemetry.events.OpenedFrom

/**
 * One title that is saved or listed somewhere.
 *
 * @param key unique on the whole page
 * @param description of the title itself. Empty when it isn't known.
 * @param sourceName the source's serviceName, which is known even when it isn't installed
 * @param source null when its extension isn't installed
 * @param headers for loading the cover
 * @param resume the episode to go on with. Only in Continue watching.
 * @param news what is new about it. Only in the row of updates.
 * @param openedFrom one of [OpenedFrom], for when its details open
 * @param episodeUrl the episode that has focus when its details open. Null for the usual first focus.
 */
data class TitleCard(
    val key: String,
    val title: String,
    val description: String,
    val url: String,
    val imageUrl: String,
    val sourceName: String,
    val source: KmpApiService?,
    val headers: Map<String, Any> = emptyMap(),
    val resume: ContinueWatching? = null,
    val news: String = "",
    val openedFrom: String = OpenedFrom.OTHER,
    val episodeUrl: String? = null,
)

/** The card of a title that a source just gave. */
fun KmpItemModel.toTitleCard(key: String = url, openedFrom: String = OpenedFrom.OTHER) = TitleCard(
    key = key,
    title = title,
    description = description,
    url = url,
    imageUrl = imageUrl,
    sourceName = source.serviceName,
    source = source,
    headers = extras,
    openedFrom = openedFrom,
)

/** "Part 3, 14 min left", or the source. Null for a source that isn't installed, because its saved name may be a number. */
internal val TitleCard.detail: String?
    get() {
        if (resume == null) return source?.displayName
        if (resume.durationMs <= 0) return resume.episodeName
        val minutes = (resume.durationMs - resume.positionMs + 59_999) / 60_000
        return "${resume.episodeName}, ${minutes.coerceAtLeast(1)} min left"
    }

/** How much of the episode was watched, from 0 to 1. Null while unknown. */
internal val TitleCard.progress: Float?
    get() = resume?.takeIf { it.durationMs > 0 }?.let { (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) }

/** The text of an update without the "<title> · " it begins with, for where the [title] is right above it. */
internal fun updateText(title: String, summary: String) = summary.removePrefix("$title · ")

internal fun titles(count: Int) = if (count == 1) "1 title" else "$count titles"

/** The titles of a list. It can have one twice, and keys must be unique. */
internal val CustomList.titles: List<CustomListInfo> get() = list.distinctBy { it.url }

/** The card of a title that is on a list. */
internal fun CustomListInfo.toTitleCard(key: String, source: KmpApiService?) = TitleCard(
    key = key,
    title = title,
    description = description,
    url = url,
    imageUrl = imageUrl,
    sourceName = this.source,
    source = source,
    openedFrom = OpenedFrom.LISTS,
)
