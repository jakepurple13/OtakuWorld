package com.programmersbox.anime.shared.cast

import android.content.Context
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.module

private fun Scope.mediaServer(localAddress: (Context) -> String?): CastMediaServer {
    // Same User-Agent the phone player sends, so proxied requests look like local playback.
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val userAgent = androidx.media3.common.util.Util.getUserAgent(get<Context>(), "AnimeWorld")
    return CastMediaServer(OkHttpClient(), { localAddress(get<Context>()) }, userAgent = userAgent)
}

/** Playing on a Chromecast and on a linked TV. [localAddress] is where they find this phone. */
fun castModule(localAddress: (Context) -> String? = ::wifiIpv4) = module {
    single { mediaServer(localAddress) }
    single { CastController(get<Context>(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
    single {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        // Not the server of Chromecast, whose session can end while this one goes on
        val context = get<Context>()
        // What the service knows this player by
        val user = Any()
        val tvs = TvLinkPlayer(get(), mediaServer(localAddress), get<FavoritesRepository>()::isIncognito, scope, onSession = { device ->
            if (device == null) CastSessionService.stop(context, user) else CastSessionService.start(context, device, user)
        })
        PlaybackTargets(get<CastController>(), tvs, scope)
    } bind RemotePlayer::class
}
