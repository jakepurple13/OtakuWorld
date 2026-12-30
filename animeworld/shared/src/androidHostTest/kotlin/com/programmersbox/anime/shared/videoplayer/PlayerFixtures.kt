package com.programmersbox.anime.shared.videoplayer

import android.content.Context
import androidx.datastore.core.DataStore
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Method
import java.lang.reflect.Proxy

internal fun testSession(context: Context, scope: CoroutineScope) = PlaybackSession(
    videoScreen = VideoScreen("https://videos.example/1.mp4", "Part 1", false, "", episodeUrl = "https://site.example/show/1"),
    context = context,
    storage = null,
    subtitleSettings = InMemorySubtitleSettingsRepository(),
    downloadReadMarker = testReadMarker(context),
    scope = scope,
    nowPlaying = null,
    continueWatching = testContinueWatching(context),
)

internal fun testReadMarker(context: Context): DownloadReadMarker {
    val settings = object : DataStore<Settings> {
        override val data = flowOf(Settings())
        override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
    }
    return DownloadReadMarker(testFavorites(context), NewSettingsHandling(settings))
}

internal fun testContinueWatching(context: Context) =
    ContinueWatchingLog(proxy<HistoryDao> { method, _ -> error(method.name) }, testFavorites(context))

private fun testFavorites(context: Context): FavoritesRepository {
    val itemDao = proxy<ItemDao> { method, _ -> error(method.name) }
    return FavoritesRepository(
        itemDao, SystemAlerter(itemDao, context, context.packageName), proxy<AuthManager> { method, _ -> error(method.name) }, SourceRepository(),
    )
}

internal inline fun <reified T : Any> proxy(crossinline answer: (method: Method, args: Array<out Any?>) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        answer(method, args.orEmpty())
    } as T
