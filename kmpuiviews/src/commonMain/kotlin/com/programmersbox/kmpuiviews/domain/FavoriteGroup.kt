package com.programmersbox.kmpuiviews.domain

import androidx.compose.runtime.Immutable
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpuiviews.repository.FavoriteSearchHit

/** Every favorite saved under the same title, one entry per source. */
@Immutable
data class FavoriteGroup(
    val title: String,
    val items: List<DbModel>,
    val hit: FavoriteSearchHit? = null,
) {
    val maxChapters: Int get() = items.maxOf { it.numChapters }
    val latestCreatedAt: Long get() = items.maxOf { it.createdAt }
    val updatesOff: Boolean get() = items.none { it.shouldCheckForUpdate }
    val sources: List<String> get() = items.map { it.source }.distinct()
}

fun groupFavorites(items: List<DbModel>): List<FavoriteGroup> =
    items.groupBy { it.title }.map { (title, list) -> FavoriteGroup(title, list) }

/** Every mood on any of the group's favorites (a title saved from several sources shares one card). */
fun FavoriteGroup.moods(moodsByUrl: Map<String, List<String>>): List<String> =
    items.flatMap { moodsByUrl[it.url].orEmpty() }.distinctBy { it.lowercase() }
