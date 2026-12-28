package com.programmersbox.animeworldtv.setup

import android.app.Application
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvUseTest {

    private val packages = ApplicationProvider.getApplicationContext<Application>().packageManager

    /** The question that finds something. */
    private var hasRows: String? = null
    private var links = emptyList<String>()
    private val sources = SourceRepository()

    /** How often Firebase was asked for its links. */
    private var asked = 0

    private inline fun <reified T> dao() = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        when {
            method.name != hasRows -> emptyList<Any>()
            hasRows == "getAllCustomListItemsSync" -> listOf(CustomListItem("random", "Mine"))
            else -> listOf(1)
        }
    } as T

    private val use = TvUse(
        dao<ItemDao>(), dao<HistoryDao>(), dao<ListDao>(),
        NewSettingsHandling(
            object : DataStore<Settings> {
                override val data = flow { emit(Settings(customUrls = links)) }
                override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
            }
        ),
        sources,
        givenLinks = {
            asked++
            listOf("https://given.example")
        },
    ) { packages.hasAnimeExtension() }

    private fun isUsed() = runBlocking { withTimeout(10.seconds) { use.isUsed() } }

    @Test
    fun a_new_tv() {
        sources.setSources(emptyList())
        assertEquals(false, isUsed())
        assertEquals(0, asked)
    }

    // Raw rows: what was deleted or watched in incognito tells as much
    @Test
    fun any_trace_is_enough() {
        sources.setSources(emptyList())
        val traces = listOf(
            "getAllFavoritesSync", "getAllChaptersSync", "getAllRecentlyViewedSync", "getAllHistorySync", "getNewestContinueWatching",
            "getAllCustomListItemsSync", "getAllCustomListInfoSync",
        )
        assertEquals(traces, traces.filter { hasRows = it; isUsed() })
    }

    @Test
    fun only_a_repo_link() {
        sources.setSources(emptyList())
        links = listOf("https://given.example")
        assertEquals(false, isUsed())
        links += "https://repo.example"
        assertEquals(true, isUsed())
    }

    // The list stays empty, but it counts as loaded
    @Test
    fun extensions_that_do_not_load() {
        sources.markLoaded()
        assertEquals(false, isUsed())
        listOf("programmersbox.otaku.extension.anime", "tachiyomi.animeextension").forEach { feature ->
            shadowOf(packages).installPackage(
                PackageInfo().apply {
                    packageName = "extension"
                    reqFeatures = arrayOf(FeatureInfo().apply { name = feature })
                }
            )
            assertEquals(feature, true, isUsed())
            shadowOf(packages).removePackage("extension")
        }
    }

    @Test
    fun the_apps_of_the_tv_are_not_extensions() {
        sources.setSources(emptyList())
        shadowOf(packages).installPackage(
            PackageInfo().apply {
                packageName = "manga"
                reqFeatures = arrayOf(FeatureInfo().apply { name = "tachiyomi.extension" })
            }
        )
        assertEquals(false, isUsed())
    }
}
