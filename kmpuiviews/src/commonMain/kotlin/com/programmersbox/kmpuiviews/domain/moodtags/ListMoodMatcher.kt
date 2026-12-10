package com.programmersbox.kmpuiviews.domain.moodtags

/** A mood and how many of a list's titles carry it. */
data class MoodCount(val mood: String, val count: Int)

/** The moods of one custom list: the user's pinned ones plus the most common among its titles. */
data class ListMoods(
    val uuid: String,
    val pinned: List<String>,
    val fromTitles: List<MoodCount>,
    val locked: Boolean,
    val updatedAt: Long,
) {
    val all: List<String> get() = pinned + fromTitles.map { it.mood }
}

/** A list that fits a title, with the moods they share (in the title's order). */
data class ListSuggestion(val uuid: String, val shared: List<String>)

/** Counts moods across titles (case-insensitive, first spelling wins), drops pinned, keeps the top [take]. */
fun moodsFromTitles(titleMoods: List<List<String>>, pinned: List<String>, take: Int = 3): List<MoodCount> {
    val pinnedKeys = pinned.map { it.lowercase() }.toSet()
    val names = linkedMapOf<String, String>()
    val counts = mutableMapOf<String, Int>()
    titleMoods.forEach { moods ->
        moods.distinctBy { it.lowercase() }.forEach { mood ->
            val key = mood.lowercase()
            if (key in pinnedKeys) return@forEach
            names.getOrPut(key) { mood }
            counts[key] = (counts[key] ?: 0) + 1
        }
    }
    return counts
        .map { (key, count) -> MoodCount(names.getValue(key), count) }
        .sortedWith(compareByDescending<MoodCount> { it.count }.thenBy { it.mood.lowercase() })
        .take(take)
}

/** Picks up to [max] unlocked lists, not in [exclude], that share at least one mood with the title. */
fun suggestLists(
    titleMoods: List<String>,
    lists: List<ListMoods>,
    exclude: Set<String>,
    max: Int = 2,
): List<ListSuggestion> {
    class Candidate(val list: ListMoods, val shared: List<String>, val pinnedMatch: Boolean)

    return lists
        .asSequence()
        .filter { !it.locked && it.uuid !in exclude }
        .mapNotNull { list ->
            val all = list.all.map { it.lowercase() }.toSet()
            val pinned = list.pinned.map { it.lowercase() }.toSet()
            val shared = titleMoods.filter { it.lowercase() in all }
            if (shared.isEmpty()) null
            else Candidate(list, shared, shared.any { it.lowercase() in pinned })
        }
        .sortedWith(
            compareByDescending<Candidate> { it.shared.size }
                .thenByDescending { it.pinnedMatch }
                .thenByDescending { it.list.updatedAt }
        )
        .take(max)
        .map { ListSuggestion(it.list.uuid, it.shared) }
        .toList()
}

/** Moods held by at least half of the non-empty per-title lists, in order of first appearance. */
fun sharedTitleMoods(perUrl: List<List<String>>): List<String> {
    val nonEmpty = perUrl.filter { it.isNotEmpty() }
    val counts = mutableMapOf<String, Int>()
    val names = linkedMapOf<String, String>()
    nonEmpty.forEach { moods ->
        moods.distinctBy { it.lowercase() }.forEach {
            val key = it.lowercase()
            names.getOrPut(key) { it }
            counts[key] = (counts[key] ?: 0) + 1
        }
    }
    return names.filter { (key, _) -> counts.getValue(key) * 2 >= nonEmpty.size }.values.toList()
}
