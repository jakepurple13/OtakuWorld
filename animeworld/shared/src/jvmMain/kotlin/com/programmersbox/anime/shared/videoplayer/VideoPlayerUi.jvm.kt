package com.programmersbox.anime.shared.videoplayer

import androidx.compose.animation.Crossfade
import androidx.compose.material3.MaterialTheme
import com.programmersbox.kmpuiviews.theme.SeedColorTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.programmersbox.anime.shared.GenericSharedAnime
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.cast.playerCastRequest
import com.programmersbox.anime.shared.downloads.OfflineSubtitles
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.tabs.LocalTabId
import com.programmersbox.kmpuiviews.tabs.MiniPlayerRegistry
import com.programmersbox.kmpuiviews.tabs.TabId
import com.programmersbox.kmpuiviews.tabs.TabsController
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import androidx.lifecycle.viewmodel.compose.viewModel
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.downloads.WatchProgressTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import java.io.File

@Composable
actual fun VideoPlayerUi(videoScreen: VideoScreen) {
    SeedColorTheme(videoScreen.seedColor) { VideoPlayerContent(videoScreen) }
}

@Composable
private fun VideoPlayerContent(videoScreen: VideoScreen) {
    val storageHolder = koinInject<StorageHolder>()
    val subtitleFallback = koinInject<SubtitleFallbackDirs>()
    // The first load scans libVLC's plugins, so keep it off the UI thread.
    // Already loaded when a parked tab returns, so it goes straight back to its player.
    val factory by produceState(VlcRuntime.loadedFactory()) {
        value = withContext(Dispatchers.IO) { VlcRuntime.factory() }
    }
    // DesktopPlayerScreen ends the loading overlay's hand-off; without libVLC it never shows, so end it here.
    val genericInfo = koinInject<KmpGenericInfo>()
    LaunchedEffect(factory) {
        if (factory?.isFailure == true) (genericInfo as? GenericSharedAnime)?.episodeLoader?.finishHandoff()
    }

    // Black behind both states so the swap from the startup spinner to the player never flashes
    Crossfade(
        targetState = factory,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        modifier = Modifier.fillMaxSize().background(Color.Black),
    ) { result ->
        when (result) {
            null -> Box(Modifier.fillMaxSize()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }

            else -> result.fold(
                onSuccess = {
                    // The show is read once per source: another tab taking over StorageHolder must not rekey this one.
                    val (source, showUrl) = remember(videoScreen) { playerSource(videoScreen, storageHolder) to storageHolder.showUrl }
                    val subtitles = remember(source) { externalSubtitles(source, storageHolder, subtitleFallback) }
                    val castRequest = remember(source) { playerCastRequest(videoScreen, storageHolder, subtitleFallback) }
                    PlayerHost(it, videoScreen, source, showUrl, subtitles, storageHolder.storageModel?.headers.orEmpty(), castRequest)
                },
                onFailure = { PlayerUnavailable("The video player couldn't start: libVLC failed to load (${it.message}).") },
            )
        }
    }
}

@Composable
private fun PlayerHost(
    factory: MediaPlayerFactory,
    videoScreen: VideoScreen,
    source: PlayerSource,
    showUrl: String?,
    subtitles: List<KmpSubtitle>,
    streamHeaders: Map<String, String>,
    castRequest: suspend (positionMs: Long, subtitle: KmpSubtitle?) -> CastRequest,
) {
    val tab = LocalTabId.current
    val tabs = if (tab == null) null else koinInject<TabsController>()
    val navActions = LocalNavActions.current
    val miniPlayers = if (tab == null) null else koinInject<MiniPlayerRegistry>()
    val player = if (tab == null) rememberScreenPlayer(factory, source) else rememberTabPlayer(tab, factory, source, videoScreen)
    MarkWatchedAtNinetyPercent(player, videoScreen)
    DesktopPlayerScreen(
        player,
        title = videoScreen.showName,
        showUrl = showUrl,
        externalSubtitles = subtitles,
        referer = videoScreen.referer,
        streamHeaders = streamHeaders,
        castRequest = castRequest,
        onClose = {
            if (tab == null) {
                if (navActions.isOnTop(videoScreen)) navActions.popBackStack()
            } else if (miniPlayers != null) tabs?.closePlayer(tab, videoScreen, miniPlayers, player::close)
        },
    )
}

/**
 * Back if [tab] has an earlier page, otherwise the tab closes. Nothing if the user has left [screen] meanwhile. The player goes
 * with its page, but in a tab that isn't shown that is only noticed when it is shown again, so [release] closes it now.
 */
internal fun TabsController.closePlayer(tab: TabId, screen: VideoScreen, miniPlayers: MiniPlayerRegistry, release: () -> Unit) {
    val state = windows.flatMap { it.tabs }.find { it.id == tab }?.takeIf { it.current == screen } ?: return
    if (!state.nav.history.canGoBack) return close(tab)
    state.nav.popBackStack()
    if (windows.none { it.activeId.value == tab }) {
        // Before the mini player would show nothing
        miniPlayers.unregister(tab)
        release()
    }
}

/** Marks the episode watched once playback passes 90%; runs on the UI thread, which the tracker needs. */
@Composable
private fun MarkWatchedAtNinetyPercent(player: DesktopPlayer, videoScreen: VideoScreen) {
    val marker = koinInject<DownloadReadMarker>()
    LaunchedEffect(player, videoScreen) {
        val target = withContext(Dispatchers.IO) {
            videoScreen.watchTarget(File(videoScreen.showPath).takeIf { videoScreen.downloadOrStream })
        } ?: return@LaunchedEffect
        val tracker = WatchProgressTracker {
            // Own scope: leaving the screen right after 90% must not cancel the write.
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { marker.onFinishedReading(target) }
                    .onFailure { if (it is CancellationException) throw it }
            }
        }
        player.state.collect { tracker.onProgress(it.positionMs, it.durationMs) }
    }
}

/** Outside the tab shell: the player lives as long as the screen. */
@Composable
private fun rememberScreenPlayer(factory: MediaPlayerFactory, source: PlayerSource): DesktopPlayer {
    val proxy = remember(source) { LocalStreamProxy() }
    val player = remember(factory, source) { DesktopPlayer(factory, proxy) }
    DisposableEffect(player) {
        player.open(source)
        onDispose {
            player.close()
            proxy.close()
        }
    }
    return player
}

/**
 * In a tab: the player lives in the tab's ViewModel store, one per episode, so it keeps playing (in the mini
 * player) while the tab is parked. It is registered while this screen is composed and unregistered when cleared.
 */
@Composable
private fun rememberTabPlayer(tab: TabId, factory: MediaPlayerFactory, source: PlayerSource, videoScreen: VideoScreen): DesktopPlayer {
    val tabs = koinInject<TabsController>()
    // Asked only when the holder is created: a restored tab's video opens paused, one opened any other way plays.
    val holder = viewModel(key = "player:$videoScreen") {
        PlayerHolderViewModel(factory, source, videoScreen.showName, startPaused = tabs.takeRestored(tab, videoScreen))
    }
    val registry = koinInject<MiniPlayerRegistry>()
    LaunchedEffect(holder, tab) { holder.attach(tab, registry) }
    return holder.player
}

/** A download's sidecar files, else the subtitles the source returned. */
private fun externalSubtitles(
    source: PlayerSource,
    storageHolder: StorageHolder,
    subtitleFallback: SubtitleFallbackDirs,
): List<KmpSubtitle> = when (source) {
    is PlayerSource.LocalFile -> File(source.path).let { OfflineSubtitles.find(it, subtitleFallback.forVideo(it)) }
    is PlayerSource.Stream -> storageHolder.storageModel?.subtitles.orEmpty()
}

/**
 * Downloads play from their file; everything else streams the resolved [StorageHolder] video with its headers.
 * A download has no show of its own, so it also clears [StorageHolder.showUrl]: it must never save a
 * picture size under the show last opened from Details.
 */
internal fun playerSource(videoScreen: VideoScreen, storageHolder: StorageHolder): PlayerSource {
    if (videoScreen.downloadOrStream) {
        storageHolder.showUrl = null
        return PlayerSource.LocalFile(videoScreen.showPath)
    }
    val storage = storageHolder.storageModel
    return PlayerSource.Stream(
        url = storage?.link ?: videoScreen.showPath,
        headers = playerHeaders(storage?.headers.orEmpty(), videoScreen.referer),
        mimeType = storage?.let(::streamMime),
    )
}
