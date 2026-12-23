package com.programmersbox.kmpuiviews.utils

import com.programmersbox.favoritesdatabase.DatabaseBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** Only the removed AI chat could show these. A failed delete is tried again on the next start. */
suspend fun deleteSavedRecommendations(databaseBuilder: DatabaseBuilder) = withContext(Dispatchers.IO) {
    try {
        databaseBuilder.delete("recommendations.db")
    } catch (e: Exception) {
        e.printStackTrace()
    }
}
