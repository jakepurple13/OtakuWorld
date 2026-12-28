package com.programmersbox.animeworldtv.setup

import android.annotation.SuppressLint
import android.content.pm.PackageManager
import com.google.firebase.Firebase
import com.google.firebase.remoteconfig.remoteConfig
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.uiviews.datastore.RemoteConfigKeys
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.util.UUID

/** Debug builds come with these, on a new TV too. */
internal val KmpSourceInformation.isExample get() = apiService is ExampleService || packageName == "js.example_anime"

/** Of this app's own extensions, and of Aniyomi's. Without a repo link there are no others. */
private val EXTENSION_FEATURES = setOf("programmersbox.otaku.extension.anime", "tachiyomi.animeextension")

/** Whether an extension is installed, also one that doesn't load. */
@SuppressLint("QueryPermissionsNeeded")
fun PackageManager.hasAnimeExtension() = getInstalledPackages(PackageManager.GET_CONFIGURATIONS)
    .any { app -> app.reqFeatures.orEmpty().any { it.name in EXTENSION_FEATURES } }

/**
 * The app makes "For Later" at every start, with the ID that its name gives, which may be in another language now. The lists of
 * the user have random IDs.
 */
private val CustomListItem.isMadeByApp get() = uuid == UUID.nameUUIDFromBytes(name.toByteArray()).toString()

/** The repo links that Firebase adds to every device by itself. None without Firebase. */
fun linksFromFirebase(): List<String> = runCatching {
    Json.decodeFromString<List<String>>(Firebase.remoteConfig.getString(RemoteConfigKeys.ExternalBridge.key))
}.getOrDefault(emptyList())

/**
 * Tells a TV that somebody has used from a new one.
 *
 * @param givenLinks the repo links that nobody has typed
 * @param hasExtensionPackage whether Android has an extension, also one that doesn't load
 */
class TvUse(
    private val items: ItemDao,
    private val history: HistoryDao,
    private val lists: ListDao,
    private val settings: NewSettingsHandling,
    private val sources: SourceRepository,
    private val givenLinks: suspend () -> List<String>,
    private val hasExtensionPackage: suspend () -> Boolean,
) {
    /** Suspends until the extensions have loaded, if nothing else tells. */
    suspend fun isUsed(): Boolean = hasData() || hasExtensionPackage() || hasSource()

    /** Deleted and incognito rows tell as much as the others. */
    private suspend fun hasData() = hasTypedLink() ||
        items.getAllFavoritesSync().isNotEmpty() ||
        items.getAllChaptersSync().isNotEmpty() ||
        history.getAllRecentlyViewedSync().isNotEmpty() ||
        history.getAllHistorySync().isNotEmpty() ||
        history.getNewestContinueWatching(1).isNotEmpty() ||
        lists.getAllCustomListItemsSync().any { !it.isMadeByApp } ||
        lists.getAllCustomListInfoSync().isNotEmpty()

    private suspend fun hasTypedLink(): Boolean {
        val links = settings.customUrls.first()
        return links.isNotEmpty() && (links - givenLinks().toSet()).isNotEmpty()
    }

    private suspend fun hasSource() = combine(sources.sources, sources.hasLoaded) { installed, hasLoaded ->
        // The list is set before it counts as loaded
        if (installed.any { !it.isExample }) true else if (hasLoaded) false else null
    }.filterNotNull().first()
}
