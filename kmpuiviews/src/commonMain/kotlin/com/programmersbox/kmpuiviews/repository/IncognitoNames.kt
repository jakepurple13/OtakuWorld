package com.programmersbox.kmpuiviews.repository

/**
 * What to hide because it is incognito. See [FavoritesRepository.incognitoNames].
 *
 * @param titles URLs
 * @param sources service names
 * @param onlySources if set, every source that isn't one of these is hidden too
 */
data class IncognitoNames(
    val titles: Set<String> = emptySet(),
    val sources: Set<String> = emptySet(),
    val onlySources: Set<String>? = null,
) {
    fun hides(url: String, source: String) =
        url in titles || source in sources || (onlySources != null && source !in onlySources)
}
