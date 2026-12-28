package com.programmersbox.desktop

import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SportsMartialArts
import com.programmersbox.anime.shared.onboarding.playerSetupStep
import com.programmersbox.kmpuiviews.utils.GenreCard
import com.programmersbox.kmpuiviews.utils.OnboardingAppConfig
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopMac
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import com.programmersbox.sharedcomponents.notify.DesktopNotifier
import com.programmersbox.sharedcomponents.notify.DesktopNotificationType
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.GenericSharedAnime
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastRequest
import com.programmersbox.anime.shared.cast.DesktopTv
import com.programmersbox.anime.shared.cast.downloadCastRequest
import com.programmersbox.anime.shared.cast.streamCastRequest
import com.programmersbox.anime.shared.downloads.EpisodeDownloadQueue
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import com.programmersbox.anime.shared.episodeload.EpisodeLoadHost
import com.programmersbox.anime.shared.link.DesktopTvRoute
import com.programmersbox.anime.shared.link.DesktopTvScreen
import com.programmersbox.anime.shared.videoexport.VideoExportRoute
import com.programmersbox.anime.shared.videoexport.VideoExportScreen
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsScreen
import com.programmersbox.anime.shared.videoplayer.DesktopPlayerSettings
import com.programmersbox.anime.shared.videoplayer.VideoPlayerUi
import com.programmersbox.anime.shared.videoplayer.buildSubtitleTracks
import com.programmersbox.anime.shared.videos.FreeUpSpaceRoute
import com.programmersbox.anime.shared.videos.FreeUpSpaceScreen
import com.programmersbox.anime.shared.videos.LibraryFoldersRoute
import com.programmersbox.anime.shared.videos.SharedVideoContent
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.anime.shared.videos.ViewVideoScreen
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.tabs.navigationItem
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.sharedtools.SearchRegistryItem
import com.programmersbox.sharedtools.SettingSearchItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class AnimeDesktopSearchItems : SearchRegistryItem {
    override fun addSearchItems() = listOf(
        SettingSearchItem(
            displayName = "TV",
            keywords = listOf("link a tv", "android tv", "google tv", "television"),
            breadcrumb = listOf(Screen.Settings),
            targetScreen = DesktopTvRoute,
            highlightKey = "tv",
        ),
    )
}

open class GenericAnimeDesktop(
    appConfig: AppConfig,
    private val episodeDownloads: EpisodeDownloadQueue,
    private val storageHolder: StorageHolder,
    private val notifier: DesktopNotifier,
    private val tv: DesktopTv,
    private val subtitleSettings: SubtitleSettingsRepository,
    private val generatedSubtitles: SubtitleFallbackDirs,
) : GenericSharedAnime(appConfig = appConfig), PlatformGenericInfo {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Composable
    override fun DialogSetups() {
        EpisodeLoadHost(episodeLoader)
    }

    override fun onResolveFailed(storage: KmpStorage, error: Throwable) {
        val name = listOfNotNull(storage.source, storage.quality).joinToString(" ").ifBlank { "stream" }
        notifyUser("Playback Failed", "Couldn't load $name: ${error.message ?: error::class.simpleName}", isError = true)
    }

    /** Shows a tray notification; open so tests can capture messages instead. */
    protected open fun notifyUser(title: String, message: String, isError: Boolean) {
        scope.launch {
            withContext(Dispatchers.Main) {
                notifier.notify(title, message, if (isError) DesktopNotificationType.Error else DesktopNotificationType.Info)
            }
        }
    }

    @Composable
    override fun ProfileIcon(): String = ""

    override val apkString: AppUpdate.AppUpdates.() -> String? = { "" }

    override fun playOrCast(
        navController: NavigationActions,
        storage: KmpStorage,
        model: KmpChapterModel,
        infoModel: KmpInfoModel,
        seedColor: Int?,
    ) {
        val screen = VideoScreen(
            showPath = storage.link.orEmpty(),
            showName = model.name,
            downloadOrStream = false,
            referer = storage.headers["referer"] ?: storage.source.orEmpty(),
            seedColor = seedColor,
            episodeUrl = model.url,
            itemUrl = infoModel.url,
            episodeName = model.name,
            source = runCatching { model.source.serviceName }.getOrNull(),
        )
        if (tv.isCasting) {
            scope.launch {
                tv.play(null) {
                    streamCastRequest(storage, screen, infoModel.title, infoModel.imageUrl, 0, defaultSubtitle(storage.subtitles))
                }
            }
            episodeLoader.finishHandoff()
            return
        }
        storageHolder.storageModel = storage
        storageHolder.showTitle = infoModel.title
        storageHolder.posterUrl = infoModel.imageUrl
        storageHolder.showUrl = infoModel.url
        navController.navigate(screen)
    }

    /** Plays a video of the library on the TV in use. */
    private fun castDownload(content: SharedVideoContent) {
        scope.launch { tv.play(null) { withContext(Dispatchers.IO) { downloadRequest(content) } } }
    }

    private suspend fun downloadRequest(content: SharedVideoContent): CastRequest {
        val video = File(content.path)
        val request = downloadCastRequest(video, DownloadSidecars.read(video), content.lastPlayedPositionMs, generatedSubtitles.forVideo(video))
        return request.copy(selectedSubtitle = defaultSubtitle(request.subtitles))
    }

    /** The one that the player here would show. */
    private suspend fun defaultSubtitle(subtitles: List<KmpSubtitle>): Int? =
        buildSubtitleTracks(subtitles, emptyList(), subtitleSettings.style.first(), Locale.getDefault().language).second

    /** The library, whose videos open on the TV while it has an episode. Only tests need another [screen]. */
    @Composable
    internal fun Videos(
        screen: @Composable (isCastActive: () -> Boolean, onCastLoad: (SharedVideoContent) -> Unit) -> Unit = { isCastActive, onCastLoad ->
            ViewVideoScreen(isCastActive = isCastActive, onCastLoad = onCastLoad)
        },
    ) = screen({ tv.isCasting }, ::castDownload)

    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) {
        scope.launch { startDownload(model, infoModel) }
    }

    internal suspend fun startDownload(model: KmpChapterModel, infoModel: KmpInfoModel) {
        loadForDownload(model, infoModel)
    }

    override fun onNoDownloadSources(model: KmpChapterModel) {
        notifyUser("Download Failed", "${model.name}: no videos found", isError = true)
    }

    override suspend fun enqueueResolved(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) {
        enqueueDownload(storage, model, infoModel)
    }

    /** The single hand-off to the downloader. */
    protected open fun enqueueDownload(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) {
        episodeDownloads.download(
            storage = storage,
            referer = storage.headers["referer"] ?: storage.source,
            animeTitle = infoModel.title.ifBlank { infoModel.url },
            episodeName = model.name,
            sidecar = DownloadSidecar(
                chapterUrl = model.url,
                chapterName = model.name,
                itemUrl = infoModel.url,
                source = model.source.serviceName,
            ),
        )
    }

    context(navGraph: EntryProviderScope<NavKey>)
    override fun globalNav3Setup() {
        navGraph.entry<VideoScreen> { VideoPlayerUi(it) }
    }

    context(navGraph: EntryProviderScope<NavKey>)
    override fun settingsNav3Setup() {
        navGraph.entry<PlatformSettings> { JvmSettingsScreen() }
        navGraph.entry<VideoViewerRoute> { Videos() }
        navGraph.entry<FreeUpSpaceRoute> { FreeUpSpaceScreen() }
        navGraph.entry<LibraryFoldersRoute> { LibraryFoldersScreen() }
        navGraph.entry<VideoExportRoute> { VideoExportScreen(it) }
        navGraph.entry<SubtitleSettingsRoute> { SubtitleSettingsScreen() }
        navGraph.entry<DesktopTvRoute> { DesktopTvScreen() }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun composeCustomPreferences(): ComposeSettingsDsl.() -> Unit = {
        viewSettings {
            navigationItem(VideoViewerRoute, Icons.Default.VideoLibrary, "Videos")
            navigationItem(DesktopTvRoute, Icons.Default.Tv, "TV")
            navigationItem(PlatformSettings, Icons.Default.DesktopMac, "Platform Settings")
        }

        playerSettings { DesktopPlayerSettings() }

        onboardingConfig = OnboardingAppConfig(
            genres = listOf(
                GenreCard("Action", Icons.Default.SportsMartialArts, 20f),
                GenreCard("Romance", Icons.Default.Favorite, 340f),
                GenreCard("Sci-fi", Icons.Default.RocketLaunch, 200f),
                GenreCard("Slice of life", Icons.Default.LocalCafe, 90f),
                GenreCard("Fantasy", Icons.Default.AutoAwesome, 280f),
            ),
            startLabel = "Start watching",
            updateNoun = "episode",
            appStepTab = "Player",
        )
        onboardingSettings {
            playerSetupStep()
        }
    }
}
