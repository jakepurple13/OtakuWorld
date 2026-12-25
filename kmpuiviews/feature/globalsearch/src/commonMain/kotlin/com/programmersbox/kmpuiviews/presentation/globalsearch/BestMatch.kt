package com.programmersbox.kmpuiviews.presentation.globalsearch

import com.programmersbox.kmpmodels.KmpItemModel

/** Kept besides letters and digits: marks, and numbers such as Ⅱ or ½ that tell one series from another. */
private val keptCategories = setOf(
    CharCategory.NON_SPACING_MARK,
    CharCategory.COMBINING_SPACING_MARK,
    CharCategory.ENCLOSING_MARK,
    CharCategory.LETTER_NUMBER,
    CharCategory.OTHER_NUMBER,
)

/**
 * Two titles are the same series when this gives the same text. Empty means the title matches nothing.
 * Surrogates are kept so letters outside the basic plane survive; emoji then count as text too.
 */
internal fun normalizeTitle(title: String): String = buildString(title.length) {
    var gap = false
    for (char in title.lowercase()) {
        if (char.isLetterOrDigit() || char.isSurrogate() || char.category in keptCategories) {
            if (gap && isNotEmpty()) append(' ')
            gap = false
            append(char)
        } else {
            gap = true
        }
    }
}

data class BestMatch(val key: String, val title: String, val copies: List<KmpItemModel>) // copies[0] gives cover and first button

/** [key] null means "hold no card". [order] is the urls of the copies when held. */
data class CardHold(val key: String?, val order: List<String>)

/**
 * [wanted] is the query after [normalizeTitle]. [answers] holds one per source, in the order sources answered.
 * Runs on the main thread for every answer, so it only compares titles that are normalized already.
 */
internal fun bestMatch(
    wanted: String,
    answers: List<SourceOutcome.Found>,
    favoriteUrls: Set<String>,
    hold: CardHold?,
): BestMatch? {
    // Title to one copy per source, in the order the titles arrived.
    val titles = answers
        .flatMap { it.byTitle.entries }
        .groupBy({ it.key }, { it.value })

    val (key, copies) = if (hold != null) {
        val key = hold.key ?: return null
        val remaining = titles[key]?.toMutableList() ?: return null
        val held = hold.order.mapNotNull { url ->
            remaining.firstOrNull { it.url == url }?.also { remaining.remove(it) }
        }
        key to held + remaining
    } else {
        if (wanted.isEmpty()) return null
        fun rank(title: String, sources: Int) = when {
            title == wanted -> 0
            title.startsWith(wanted) -> 1
            sources >= 2 && " $title ".contains(" $wanted ") -> 2
            else -> null
        }

        val best = titles.entries
            .mapNotNull { entry -> rank(entry.key, entry.value.size)?.let { it to entry } }
            .minWithOrNull(compareBy<Pair<Int, Map.Entry<String, List<KmpItemModel>>>> { it.first }.thenByDescending { it.second.value.size })
            ?.second
            ?: return null
        best.key to best.value.sortedBy { it.url !in favoriteUrls }
    }

    return BestMatch(key, copies.first().title, copies)
}
