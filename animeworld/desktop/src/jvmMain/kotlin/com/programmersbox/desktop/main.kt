package com.programmersbox.desktop

import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.tabs.TabHandoff
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.tabs.DownloadsDestination
import com.programmersbox.kmpuiviews.tabs.NavKeySerializers
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import com.programmersbox.kmpuiviews.tabs.TabKey
import com.programmersbox.kmpuiviews.tabs.MiniPlayerSupported
import com.programmersbox.kmpuiviews.tabs.TabKeyProvider
import com.programmersbox.kmpuiviews.tabs.TabLabel
import com.programmersbox.kmpuiviews.tabs.TabsController
import com.programmersbox.kmpuiviews.utils.composables.transitions.rememberChapterRevealOrigin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterOpenMotion
import com.programmersbox.kmpuiviews.utils.composables.transitions.chapterOpenTransition
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.anime.shared.AnimeDesktopSettings
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.subtitlegen.DesktopSubtitleGenerator
import com.programmersbox.anime.shared.subtitlegen.DesktopSubtitleSetup
import com.programmersbox.anime.shared.subtitlegen.GuideOs
import com.programmersbox.anime.shared.subtitlegen.Homebrew
import com.programmersbox.anime.shared.subtitlegen.findBrew
import com.programmersbox.anime.shared.subtitlegen.resolveWhisperCli
import com.programmersbox.desktop.motion.animeMotionCatalog
import com.programmersbox.anime.shared.subtitlegen.SubtitleFallbackDirs
import com.programmersbox.anime.shared.subtitlegen.SubtitleGenerator
import com.programmersbox.anime.shared.subtitlegen.FfmpegInstaller
import com.programmersbox.anime.shared.subtitlegen.WhisperCliInstaller
import com.programmersbox.anime.shared.subtitlegen.WhisperModelStore
import com.programmersbox.anime.shared.subtitles.JvmSubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsScreen
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsViewModel
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastMediaServer
import com.programmersbox.anime.shared.cast.DesktopTv
import com.programmersbox.anime.shared.cast.TvChip
import com.programmersbox.anime.shared.cast.TvLinkPlayer
import com.programmersbox.anime.shared.cast.TvWindowFocus
import com.programmersbox.anime.shared.episodeload.isWatching
import com.programmersbox.anime.shared.link.DesktopTvRoute
import com.programmersbox.anime.shared.link.DesktopTvScreen
import com.programmersbox.anime.shared.link.JmdnsTvFinder
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.TypeOnTv
import com.programmersbox.anime.shared.link.TypeOnTvPanel
import com.programmersbox.anime.shared.link.computerName
import com.programmersbox.anime.shared.link.desktopLinkedTvs
import com.programmersbox.anime.shared.link.explainToComputer
import com.programmersbox.anime.shared.link.lanAddressFor
import com.programmersbox.anime.shared.downloads.AnimeDownloadManager
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.EpisodeDownloadQueue
import com.programmersbox.anime.shared.videoexport.VideoExportManager
import com.programmersbox.anime.shared.videoexport.VideoExportRoute
import com.programmersbox.anime.shared.videoexport.VideoExportScreen
import com.programmersbox.anime.shared.videoplayer.VideoPlayerUi
import com.programmersbox.anime.shared.videos.VideoLibrarySource
import com.programmersbox.anime.shared.videos.FreeUpSpaceRoute
import com.programmersbox.anime.shared.videos.FreeUpSpaceScreen
import com.programmersbox.anime.shared.videos.LibraryFoldersRoute
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.aniyomi.aniyomiModule
import com.programmersbox.cloudstream.cloudstreamModule
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.ExtensionWatcher
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.MangaDesktopSettings
import com.programmersbox.kmpuiviews.desktopSetup
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.ToolbarExtra
import com.programmersbox.sharedtools.SearchRegistryItem
import dev.nucleusframework.systeminfo.SystemInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import com.programmersbox.kmpuiviews.downloads.DownloadSidecarRoots
import okhttp3.OkHttpClient
import org.koin.core.module.dsl.singleOf
import org.koin.core.qualifier.named
import com.programmersbox.anime.shared.videoplayer.playerShortcutSection
import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutSection
import org.koin.dsl.bind
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.navigation3.navigation
import java.io.File

/**
 * AnimeWorld's tab identities. Library folders and subtitle settings are left unkeyed: the Downloads tab opens them,
 * and they must stay in that tab so Back returns to Downloads.
 */
internal object AnimeTabKeyProvider : TabKeyProvider {
    override fun keyOf(key: NavKey): TabKey? = when (key) {
        is VideoScreen -> TabKey.Chapter(key.episodeUrl ?: key.showPath)
        VideoViewerRoute -> TabKey.Downloads
        PlatformSettings, DesktopTvRoute -> TabKey.Settings
        else -> null
    }

    override fun labelOf(key: NavKey): TabLabel? = when (key) {
        is VideoScreen -> TabLabel(key.showName, null, null)
        DesktopTvRoute -> TabLabel("TV", null, Icons.Default.Tv)
        else -> null
    }
}

/** Every page this app adds, so saved tabs showing them restore on the next launch. */
internal val AnimeNavKeySerializers = NavKeySerializers(
    SerializersModule {
        polymorphic(NavKey::class) {
            subclass(VideoScreen::class)
            subclass(VideoViewerRoute::class)
            subclass(FreeUpSpaceRoute::class)
            subclass(LibraryFoldersRoute::class)
            subclass(VideoExportRoute::class)
            subclass(SubtitleSettingsRoute::class)
            subclass(PlatformSettings::class)
            subclass(DesktopTvRoute::class)
        }
    },
    // A stream needs the resolved link and headers its click handed over; a download plays its file.
    restorable = { it !is VideoScreen || it.downloadOrStream },
)

/** The page that the user has in front of them, in the window that has the focus or had it last. Reads snapshot state. */
internal fun TabsController.focusedPage(): NavKey? {
    val window = windows.firstOrNull { it.id == focusedWindow } ?: return null
    return window.tabs.firstOrNull { it.id == window.activeId.value }?.current
}

fun main(args: Array<String>) {
    stopToolProcessesOnExit()
    desktopSetup(
        args = args,
        name = "AnimeWorld",
        appConfig = {
            AppConfig(
                appName = "AnimeWorld",
                buildType = BuildType.NoFirebase,
                isDebug = false,
                userName = SystemInfo.users().firstOrNull()?.name
            )
        },
        appDirs = AppDirs {
            appName = "AnimeWorld"
            appAuthor = "jakepurple13"
        },
        jvmAppLogo = { JvmAppLogo(Res.drawable.app_icon) },
        genericInfo = { singleOf(::GenericAnimeDesktop) },
        moduleBlock = {
            singleOf(::AnimeDesktopSettings)
            single {
                val settings = get<AnimeDesktopSettings>()
                DownloadSidecarRoots { listOf(runBlocking { settings.downloadsDirectory.get() }) }
            }
            single { DownloadsDestination(VideoViewerRoute) }
            single(named("animeNavKeys")) { AnimeNavKeySerializers }
            single { MiniPlayerSupported(true) }
            single { AnimeTabKeyProvider } bind TabKeyProvider::class
            single { animeMotionCatalog() }
            single<ShortcutSection>(named("videoPlayerShortcuts")) { playerShortcutSection() }
            singleOf(::StorageHolder)
            // Each player tab keeps the stream its click handed over.
            single {
                val holder = get<StorageHolder>()
                object : TabHandoff {
                    override fun capture(): Any? = listOf(holder.storageModel, holder.showTitle, holder.posterUrl, holder.showUrl)

                    override fun restore(state: Any?) {
                        @Suppress("UNCHECKED_CAST")
                        val (storage, title, poster, showUrl) = state as List<Any?>
                        holder.storageModel = storage as KmpStorage?
                        holder.showTitle = title as String?
                        holder.posterUrl = poster as String?
                        holder.showUrl = showUrl as String?
                    }
                }
            } bind TabHandoff::class
            single<SubtitleSettingsRepository> {
                JvmSubtitleSettingsRepository(File(get<AppDirs>().getUserDataDir(), "subtitle_style.json"))
            }
            viewModelOf(::SubtitleSettingsViewModel)
            single { SubtitleFallbackDirs(File(get<AppDirs>().getUserDataDir(), "generated-subtitles")) }
            singleOf(::VideoLibrarySource)
            singleOf(::DownloadQueueSource)
            single {
                ExtensionWatcher(
                    extensionsDir = get<MangaDesktopSettings>()
                        .extensionDirectory
                        .asFlow()
                )
            }
            single {
                AnimeDownloadManager(
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                    animeDesktopSettings = get(),
                    notifier = get(),
                    partsDir = File(get<AppDirs>().getUserDataDir(), "download-parts"),
                    readMarker = get(),
                )
            } bind EpisodeDownloadQueue::class
            single {
                VideoExportManager(
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                    settings = get(),
                    notifier = get(),
                    subtitleFallback = get(),
                    installer = get(),
                )
            }
            single {
                FfmpegInstaller(
                    installRoot = File(get<AppDirs>().getUserDataDir(), "ffmpeg"),
                    client = OkHttpClient.Builder().followSslRedirects(false).build(),
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                )
            }
            single {
                WhisperModelStore(
                    settings = get(),
                    modelsDir = File(get<AppDirs>().getUserDataDir(), "whisper-models"),
                    client = OkHttpClient.Builder().followSslRedirects(false).build(),
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                )
            }
            single {
                WhisperCliInstaller(
                    installRoot = File(get<AppDirs>().getUserDataDir(), "whisper-cli"),
                    client = OkHttpClient.Builder().followSslRedirects(false).build(),
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                )
            }
            single {
                val osName = System.getProperty("os.name")
                val os = when {
                    osName.startsWith("Mac") -> GuideOs.Mac
                    osName.startsWith("Windows") -> GuideOs.Windows
                    else -> GuideOs.Linux
                }
                DesktopSubtitleSetup(
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                    os = os,
                    brew = if (os == GuideOs.Mac) findBrew()?.let(::Homebrew) else null,
                    findFfmpeg = { get<VideoExportManager>().ffmpeg() },
                    ffmpegInstaller = get(),
                    findWhisper = { resolveWhisperCli(get(), get()) },
                    whisperInstaller = get(),
                    model = get<WhisperModelStore>().summary,
                    downloadModel = { get<WhisperModelStore>().ensureSelected(it) },
                )
            }
            single {
                DesktopSubtitleGenerator(
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                    settings = get(),
                    models = get(),
                    setup = get<DesktopSubtitleSetup>(),
                    ffmpeg = { get<VideoExportManager>().ffmpeg() },
                    installer = get(),
                    onSidecarsChanged = { get<VideoLibrarySource>().rescan() },
                    fallbackDirs = get(),
                    notifier = get(),
                )
            } bind SubtitleGenerator::class

            single { desktopLinkedTvs(File(get<AppDirs>().getUserDataDir(), "tv-link")) }
            single { TvLink(get(), JmdnsTvFinder(), CoroutineScope(SupervisorJob() + Dispatchers.IO), ::computerName, takesBackups = false) }
            single {
                val link = get<TvLink>()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
                val player = TvLinkPlayer(
                    link = link,
                    server = CastMediaServer(
                        okHttp = OkHttpClient(),
                        hostProvider = { lanAddressFor((link.status.value as? LinkStatus.Connected)?.address) },
                        onlyOnHost = true,
                    ),
                    isIncognito = { get<FavoritesRepository>().isIncognito(it) },
                    scope = scope,
                    onSession = {},
                    explain = LinkRefusal::explainToComputer,
                )
                DesktopTv(link, player, get(), scope).also(::stopTvOnExit)
            }
            single {
                val tabs = get<TabsController>()
                val loader = (get<KmpGenericInfo>() as GenericAnimeDesktop).episodeLoader
                TypeOnTv(get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Main), onComputer = true) {
                    loader.isWatching(tabs.focusedPage())
                }.also(get<DesktopTv>()::follow)
            }
            singleOf(::AnimeDesktopSearchItems) bind SearchRegistryItem::class
            // The toolbar is the part of the app that is in every window, so it also tells which one has the focus
            single<ToolbarExtra>(named("tv")) {
                val tv = get<DesktopTv>()
                val typeOnTv = get<TypeOnTv>()
                ToolbarExtra {
                    val window = remember { Any() }
                    TvWindowFocus(tv, window)
                    TvChip(tv, it)
                    TypeOnTvPanel(typeOnTv) { tv.isLastFocused(window) }
                }
            }

            navigation<VideoScreen>(metadata = ChapterOpenMotion.readerMetadata()) {
                // Library rows record a tap point; streams arrive from the loading overlay and get depth
                val origin = rememberChapterRevealOrigin(it.showPath)
                Box(Modifier.fillMaxSize().chapterOpenTransition(origin, it)) { VideoPlayerUi(it) }
            }
            navigation<PlatformSettings> { JvmSettingsScreen() }
            navigation<VideoViewerRoute> { (get<KmpGenericInfo>() as GenericAnimeDesktop).Videos() }
            navigation<FreeUpSpaceRoute> { FreeUpSpaceScreen() }
            navigation<LibraryFoldersRoute> { LibraryFoldersScreen() }
            navigation<VideoExportRoute> { VideoExportScreen(it) }
            navigation<SubtitleSettingsRoute> { SubtitleSettingsScreen() }
            navigation<DesktopTvRoute> { DesktopTvScreen() }

            includes(aniyomiModule, cloudstreamModule)
        }
    )
}

/**
 * Exports and subtitle generation run ffmpeg and whisper-cli as child processes, which the JVM leaves running when
 * the app quits, so they are stopped on exit.
 */
private fun stopToolProcessesOnExit() {
    Runtime.getRuntime().addShutdownHook(
        Thread {
            ProcessHandle.current().children()
                .filter { child ->
                    child.info().command()
                        .map { File(it).name.lowercase().let { name -> "ffmpeg" in name || "whisper" in name } }
                        .orElse(false)
                }
                .forEach { it.destroy() }
        }
    )
}

/** What plays on the TV comes from this computer, or is controlled from here, so it ends with the app. */
private fun stopTvOnExit(tv: DesktopTv) {
    Runtime.getRuntime().addShutdownHook(Thread { tv.stopOnQuit() })
}
