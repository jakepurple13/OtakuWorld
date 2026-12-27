package com.programmersbox.animeworldtv.setup

import android.annotation.SuppressLint
import android.content.pm.PackageManager
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** Debug builds come with these, on a new TV too. */
private val KmpSourceInformation.isExample get() = apiService is ExampleService || packageName == "js.example_anime"

/** Of this app's own extensions, and of Aniyomi's. Without a repo link there are no others. */
private val EXTENSION_FEATURES = setOf("programmersbox.otaku.extension.anime", "tachiyomi.animeextension")

/** Whether an extension is installed, also one that doesn't load. */
@SuppressLint("QueryPermissionsNeeded")
fun PackageManager.hasAnimeExtension() = getInstalledPackages(PackageManager.GET_CONFIGURATIONS)
    .any { app -> app.reqFeatures.orEmpty().any { it.name in EXTENSION_FEATURES } }

/**
 * Tells a TV that somebody has used from a new one.
 *
 * @param hasExtensionPackage whether Android has an extension, also one that doesn't load
 */
class TvUse(
    private val items: ItemDao,
    private val history: HistoryDao,
    private val lists: ListDao,
    private val settings: NewSettingsHandling,
    private val sources: SourceRepository,
    private val hasExtensionPackage: suspend () -> Boolean,
) {
    /** Suspends until the extensions have loaded, if nothing else tells. */
    suspend fun isUsed(): Boolean = hasData() || hasExtensionPackage() || hasSource()

    /** Deleted and incognito rows tell as much as the others. */
    private suspend fun hasData() = settings.customUrls.first().isNotEmpty() ||
        items.getAllFavoritesSync().isNotEmpty() ||
        items.getAllChaptersSync().isNotEmpty() ||
        history.getAllRecentlyViewedSync().isNotEmpty() ||
        history.getAllHistorySync().isNotEmpty() ||
        history.getNewestContinueWatching(1).isNotEmpty() ||
        lists.getAllCustomListItemsSync().isNotEmpty()

    private suspend fun hasSource() = combine(sources.sources, sources.hasLoaded) { installed, hasLoaded ->
        // The list is set before it counts as loaded
        if (installed.any { !it.isExample }) true else if (hasLoaded) false else null
    }.filterNotNull().first()
}
