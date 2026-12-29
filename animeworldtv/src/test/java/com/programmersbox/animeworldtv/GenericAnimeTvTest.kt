package com.programmersbox.animeworldtv

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.animeworldtv.about.release
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.player.testFavorites
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class GenericAnimeTvTest {

    private inline fun <reified T> unused() =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ -> error(method.name) } as T

    private fun app(type: BuildType): GenericAnimeTv {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        otakuDataStore = TestPreferences()
        val settings = DataStoreHandling()
        return GenericAnimeTv(
            context = context,
            storageHolder = StorageHolder(),
            watchLog = WatchLog(unused<HistoryDao>(), unused<HeatMapDao>(), testFavorites(context), settings),
            episodeFiles = EpisodeFiles(context) { flowOf(emptyList()) },
            downloadQueue = DownloadQueueSource(context),
            dataStoreHandling = settings,
            notifier = DefaultInAppNotifier(),
            appConfig = AppConfig("AnimeWorldTV", type, isDebug = false),
        )
    }

    @Test
    fun the_tvs_file() {
        assertEquals("animetv-noFirebase.apk", app(BuildType.NoFirebase).apkString(release()))
        assertEquals("animetv.apk", app(BuildType.Full).apkString(release()))
        // Never the phone's
        assertEquals(null, app(BuildType.NoFirebase).apkString(release(tvFile = null)))
    }
}
