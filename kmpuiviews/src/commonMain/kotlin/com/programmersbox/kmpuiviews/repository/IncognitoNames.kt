package com.programmersbox.kmpuiviews.repository

/**
 * What is incognito, as [FavoritesRepository.isIncognito] has it.
 *
 * @param titles URLs
 * @param sources service names
 */
data class IncognitoNames(val titles: Set<String> = emptySet(), val sources: Set<String> = emptySet()) {
    fun hides(url: String, source: String) = url in titles || source in sources
}
