package com.programmersbox.animeworldtv

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.util.Log
import com.bumptech.glide.Glide
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.GenericSharedAnime
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.PlaybackStart
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.anime.shared.downloads.enqueueEpisodeDownload
import com.programmersbox.anime.shared.downloads.episodeDownloadRequest
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.StreamKey
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.link.LinkStore
import com.programmersbox.anime.shared.link.MAX_CONTINUE_ROWS
import com.programmersbox.anime.shared.subtitles.DataStoreSubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.upscaling.AndroidUpscalingSupport
import com.programmersbox.animeworldtv.about.TvDownloads
import com.programmersbox.animeworldtv.about.TvInstaller
import com.programmersbox.animeworldtv.about.WantedUpdate
import com.programmersbox.animeworldtv.about.forThisTv
import com.programmersbox.animeworldtv.about.isWaitingUpdate
import com.programmersbox.animeworldtv.account.AccountWork
import com.programmersbox.animeworldtv.account.TvConnectivity
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.animeworldtv.ai.OnScreenAiText
import com.programmersbox.animeworldtv.ai.QuietEngine
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.ai.TvModelPicker
import com.programmersbox.animeworldtv.ai.checkBetweenEpisodes
import com.programmersbox.animeworldtv.data.BackupPlaces
import com.programmersbox.animeworldtv.data.BackupTask
import com.programmersbox.animeworldtv.data.BackupWork
import com.programmersbox.animeworldtv.data.PhoneBackups
import com.programmersbox.animeworldtv.data.TvSettingsBackup
import com.programmersbox.animeworldtv.data.TvStorage
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.details.TitleEdits
import com.programmersbox.animeworldtv.downloads.DownloadDrive
import com.programmersbox.animeworldtv.downloads.DownloadsViewModel
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.SavedEpisode
import com.programmersbox.animeworldtv.downloads.isLive
import com.programmersbox.animeworldtv.downloads.sayNotDeleted
import com.programmersbox.animeworldtv.downloads.toVideoScreen
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.ReposViewModel
import com.programmersbox.animeworldtv.home.HomeViewModel
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.ContinuingViewModel
import com.programmersbox.animeworldtv.library.ListFiles
import com.programmersbox.animeworldtv.library.SavedViewModel
import com.programmersbox.animeworldtv.library.ShownHistory
import com.programmersbox.animeworldtv.library.ShownUpdates
import com.programmersbox.animeworldtv.link.LinkHost
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkTyping
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.PhonePlayback
import com.programmersbox.animeworldtv.link.PlayFromPhone
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.animeworldtv.link.isBusy
import com.programmersbox.animeworldtv.link.tvName
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
import com.programmersbox.animeworldtv.onboarding.dataArrived
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import com.programmersbox.animeworldtv.player.UpscalingProbe
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.player.clear
import com.programmersbox.animeworldtv.screensaver.PrivateTitles
import com.programmersbox.animeworldtv.screensaver.ScreensaverActivity
import com.programmersbox.animeworldtv.screensaver.ScreensaverHistory
import com.programmersbox.animeworldtv.screensaver.ScreensaverItems
import com.programmersbox.animeworldtv.screensaver.ScreensaverLists
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.NoCredentialSignIn
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.SetupReceiver
import com.programmersbox.animeworldtv.setup.SetupRestore
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.setup.TvUse
import com.programmersbox.animeworldtv.setup.ViewModelInstaller
import com.programmersbox.animeworldtv.setup.credentialManager
import com.programmersbox.animeworldtv.setup.hasAnimeExtension
import com.programmersbox.animeworldtv.setup.installQueue
import com.programmersbox.animeworldtv.setup.linksFromFirebase
import com.programmersbox.animeworldtv.shell.TvLinks
import com.programmersbox.animeworldtv.titles.ListFit
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.updates.UpdatesViewModel
import com.programmersbox.aniyomi.aniyomiModule
import com.programmersbox.cloudstream.cloudstreamModule
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.currentAppVersion
import com.programmersbox.kmpuiviews.dailyoverview.LiteRtRuntime
import com.programmersbox.kmpuiviews.di.navigationModule
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.aimodel.DefaultModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelChoiceMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloader
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloads
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.androidDeviceSpecs
import com.programmersbox.kmpuiviews.domain.aimodel.installModelDownloadTimeouts
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFactsBuilder
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.TemplateEngine
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggester
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.downloads.DownloadSidecarRoots
import com.programmersbox.kmpuiviews.presentation.history.HistoryViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationScreenViewModel
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.screensaver.CoverCarouselViewModel
import com.programmersbox.kmpuiviews.screensaver.HistoryFeedViewModel
import com.programmersbox.kmpuiviews.screensaver.StatsDashboardViewModel
import com.programmersbox.kmpuiviews.telemetry.koinAnalytics
import com.programmersbox.kmpuiviews.telemetry.koinSourceName
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.sharedcomponents.Navigator
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.sharedtools.backupProcessor
import com.programmersbox.supabaseintegration.credentials.AndroidCredentialManager
import com.programmersbox.supabaseintegration.credentials.CredentialSignIn
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.SyncEngine
import com.programmersbox.supabaseintegration.sync.SyncEngineImpl
import com.programmersbox.telemetry.events.DownloadStarted
import com.programmersbox.uiviews.GenericInfo
import com.programmersbox.uiviews.utils.bindsGenericInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module
import java.io.File

/** With less than this, a download doesn't start: a TV with full storage misbehaves. */
internal const val MIN_FREE_BYTES = 500_000_000L

private val tvNavigationModule = module {
    single { Navigation3Actions(TvHome) } binds arrayOf(NavigationActions::class, Navigator::class)
}

/** What can read the link of a repo. */
private fun Scope.customCatalogs(): List<KmpExternalCustomApiServicesCatalog> {
    val installed = get<SourceRepository>().list.mapNotNull { it.catalog as? KmpExternalCustomApiServicesCatalog }
    return (get<NativeCatalogs>().catalogs + installed).filter { it.hasRemoteSources }.distinctBy { it.name }
}

val tvAppModule = module {
    singleOf(::GenericAnimeTv) { bindsGenericInfo() }
    single { NotificationLogo(R.mipmap.ic_launcher_foreground) }
    single { StorageHolder() }
    singleOf(::WatchLog)
    single { ContinueWatchingLog(get(), get(), MAX_CONTINUE_ROWS) }
    single { UpscalingProbe { AndroidUpscalingSupport.get(get<Context>()) } }
    viewModel { TvPlayerViewModel(it.get(), get<Context>(), get(), get(), get(), get(), get(), get(), get()) }
    viewModelOf(::HomeViewModel)
    viewModelOf(::TitlesViewModel)
    viewModelOf(::ContinuingViewModel)
    viewModelOf(::SavedViewModel)
    viewModelOf(::UpdatesViewModel)
    viewModelOf(::DownloadsViewModel)
    singleOf(::StartEpisode)
    singleOf(::TitleEdits)
    single<SubtitleSettingsRepository> { DataStoreSubtitleSettingsRepository(get<Context>()) }
    singleOf(::DownloadQueueSource)
    single { EpisodeFiles(get<Context>(), get<DownloadQueueSource>()::observe) }
    single { DownloadSidecarRoots { get<EpisodeFiles>().drives().map { it.folder.path } } }
    single { LinkStore(get<Context>()) }
    single { LinkedPhones { get<LinkStore>().dataStore } }
    single {
        LinkServer(get(), tvName(get())).apply {
            // On the server's threads
            mayAsk = {
                val front = get<TvFront>()
                val typing = get<LinkTyping>()
                front.isFreeUnless { front.isBusy(typing.field.value) }
            }
        }
    }
    single { LinkHost(get(), get()) }
    single { LinkTyping(get()) }
    single { PlayerRemote(get<Context>()) }
    single { PlayFromPhone(get(), get(), get()) }
    single { PhonePlayback(get(), get(), get(), get()) }
    single {
        SetupRestore(get(), get(), get(), get(), get(), get(), get(), get(), get()) { customCatalogs() }
    }
    single<ExtensionInstaller> {
        val packages = get<Context>().packageManager
        ViewModelInstaller(
            newViewModel = { get<ExtensionListViewModel>() },
            downloads = get(),
            queue = installQueue(get()),
            ownInstallers = { get<NativeCatalogs>().catalogs },
            reload = { withContext(Dispatchers.IO) { get<SourceLoader>().blockingLoad() } },
            installedVersion = { runCatching { packages.getPackageInfo(it, 0).versionName.orEmpty() }.getOrNull() },
            canInstall = packages::canRequestPackageInstalls,
            isInFront = get<TvFront>()::awaitPrompt,
        )
    }
    single { ExtensionSetup(get()) }
    single { ExtensionInstalls(get()) }
    viewModel { ReposViewModel(get()) { customCatalogs() } }
    single {
        val sync = get<SyncSignIn>()
        SetupReceiver(
            get(), get(), get(), sync::signIn, { restore -> sync.withoutSending { restore() } }, sync::catchUp,
            File(get<Context>().cacheDir, "setup"),
        )
    }
    single { TvFront(get(), get<GenericAnimeTv>().episodeLoader) }
    single {
        val packages = get<Context>().packageManager
        TvUse(
            get(), get(), get(), get(), get(),
            givenLinks = { withContext(Dispatchers.IO) { linksFromFirebase() } },
            hasExtensionPackage = { withContext(Dispatchers.IO) { packages.hasAnimeExtension() } },
        )
    }
    single { TvAppearance(get()) }
    single {
        // Not made on the main thread, which is starting the app
        val arrived = flow { emitAll(dataArrived(get<BackupWork>().lastRestore, get<PullFirstEngine>().outcome)) }.flowOn(Dispatchers.Default)
        TvOnboarding(
            get(), get(), get<SetupReceiver>().state, get(), get(), get(),
            arrived = arrived, isRestoring = { get<BackupWork>().state.value.running is BackupTask.Restore },
        )
    }
    single { SetupPages(get(), get<SetupReceiver>().state, get(), get(), get(), get(), get()) }
    singleOf(::Backup)
    backupProcessor("tvSettings", ::TvSettingsBackup)
    single { PhoneBackups(get(), get()) }
    single {
        BackupPlaces(
            files = get(),
            backup = get(),
            work = File(get<Context>().cacheDir, "backups"),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            rowsOnly = get<SetupRestore>()::rowsOnly,
            phones = get<PhoneBackups>().phones,
            sendToPhone = get<PhoneBackups>()::send,
        )
    }
    single {
        BackupWork(
            places = get(),
            restore = get(),
            work = File(get<Context>().cacheDir, "restore"),
            withoutSending = get<SyncSignIn>()::withoutSending,
            onRestored = get<AccountWork>()::syncChanges,
        )
    }
    single { ListFiles(get(), get(), get()) }
    single {
        val context = get<Context>()
        // Glide loads all images of the TV
        TvStorage(get(), context.cacheDir, checkNotNull(Glide.getPhotoCacheDir(context)), context::isWaitingUpdate) { Glide.get(context).clearDiskCache() }
    }
    factory { Zipper(get(), getAll<BackupProcessor>(), get()) }
    single { SystemAlerter(get(), get(), BuildConfig.APPLICATION_ID) }

    // The shared one starts on Browse. Koin loads a module once, at its first mention, and what comes later wins.
    includes(navigationModule, tvNavigationModule)
    includes(aniyomiModule)
    includes(cloudstreamModule)
}

/** In place of what the phone uses, so this has to come after the shared modules. */
val tvSyncModule = module {
    single<CredentialSignIn> { NoCredentialSignIn }
    single { credentialManager { AndroidCredentialManager(get()) } }
    single {
        // Doesn't log the rows, which are titles
        val engine = SyncEngineImpl(get(), get(), get(), get(), get(), getAll(), logChanges = false)
        PullFirstEngine(engine, get(), get(), getAll(), get(), get<Context>().getSharedPreferences("sync", Context.MODE_PRIVATE))
    } bind SyncEngine::class
    singleOf(::SyncSignIn)
    single { AccountWork(get(), get(), get(), get(), get<TvConnectivity>().restored) }
    singleOf(::TvConnectivity) bind ConnectivityMonitor::class
}

/** What shows the history, without what is incognito. In place of the phone's too, so it has to come after the shared modules. */
val tvHistoryModule = module {
    viewModel { HistoryViewModel(ShownHistory(get(), get()), get()) }
    // Without the providers: the TV doesn't show what they say, which can be titles, and one needs the phone's translation
    viewModel { AccountInfoViewModel(get(), get(), get(), get(), providers = emptyList()) }
    factory {
        DailyFactsBuilder(
            get(), get(), get(), get(), get(),
            incognito = { get<FavoritesRepository>().incognitoNames().first() },
        )
    }
    // For the screensaver
    factory { PrivateTitles(get(), get()) }
    viewModel { CoverCarouselViewModel(ScreensaverItems(get(), get())) }
    viewModel { HistoryFeedViewModel(ScreensaverHistory(get(), get())) }
    viewModel {
        StatsDashboardViewModel(
            ScreensaverItems(get(), get()), ScreensaverActivity(get()), ScreensaverHistory(get(), get()), ScreensaverLists(get()),
        )
    }
}

/** The updates of the app itself. In place of the phone's too, so it has to come after the shared modules. */
val tvUpdateModule = module {
    single {
        val client = HttpClient()
        val file = get<GenericAnimeTv>().apkString
        AppUpdateRepository(get(), get(), fetch = { AppUpdate.getUpdate()?.forThisTv(currentAppVersion(), file, client) })
    }
    single<DownloadAndInstaller> { TvInstaller(get(), get(), get(), mayUpdate = get<TvFront>()::isFree) }
    single { WantedUpdate(get()) }
    single<DownloadStateInterface> { TvDownloads(get(), get(), get(), get()) }
    single { TvLinks(get(), get<GenericAnimeTv>(), get(), get(), get()) }
}

/** The engines of the AI features. Without AI only the one that fills in a text, so that the others aren't even made. */
private fun Scope.tvEngines(): List<SummaryEngine> {
    if (!get<TvAi>().fits) return listOf(get<TemplateEngine>())
    return getAll<SummaryEngine>().map {
        if (it.id == SummaryEngineId.Template) it else QuietEngine(it, get(), get<TvFront>().watching)
    }
}

/** What gives titles to a model by itself. Never the incognito ones. */
internal fun tvPromptsModule() = module {
    single {
        val favorites = get<FavoritesRepository>()
        val suggester = get<ListSuggester>()
        ListFit(get(), { favorites.incognitoNames().first().hides(it.url, it.sourceName) }, { suggester.suggestions(listOf(it), emptySet()) })
    }
    // Its summary of the updates starts by itself
    viewModel { NotificationScreenViewModel(ShownUpdates(get(), get()), get(), OnScreenAiText(get()), get(), get(), get()) }
}

/** AI only on a TV that can run it, and never during an episode. In place of the phone's too, so it has to come after the shared modules. */
val tvAiModule = module {
    single { TvAi(androidDeviceSpecs(get())) { System.loadLibrary("litertlm_jni") } }
    // Without the tools of Gemini Nano, which would answer during an episode too. Its engine does the same.
    single<AiText> { if (get<TvAi>().fits) DefaultAiText(tvEngines(), nanoTools = null, get(), analytics = get()) else NoAiText }
    single { EngineResolver(tvEngines()) }
    // A restored backup runs it, and it looks for models
    single { ModelChoiceMigration { if (get<TvAi>().fits) get<LocalModels>().restored() } }
    single<LlmRuntime> { LiteRtRuntime(get<Context>()) }
    single {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val watching = get<TvFront>().watching
        val runner = LocalModelRunner(get(), scope, aroundCheck = { checkBetweenEpisodes(watching, it) })
        // The player needs the memory more than the next answer does
        scope.launch { watching.collect { if (it) runner.unload() } }
        runner
    }
    single {
        ModelDownloader(
            http = HttpClient(OkHttp) { installModelDownloadTimeouts() },
            modelsDir = File(get<Context>().filesDir, "models"),
            models = get(),
            health = get(),
            headroomBytes = MIN_FREE_BYTES,
        )
    }
    single<ModelPickerActions> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val downloads = get<ModelDownloads>()
        TvModelPicker(
            all = DefaultModelPickerActions(
                models = get(),
                health = get(),
                downloads = downloads,
                imports = get(),
                settings = get(),
                engines = getAll(),
                device = androidDeviceSpecs(get()),
                scope = scope,
            ),
            downloads = downloads.state,
            ai = get(),
            connectivity = get(),
            partialBytes = get<ModelDownloader>()::partialBytes,
            ownStorage = { get<EpisodeFiles>().drives().firstOrNull() },
            notifier = get(),
            scope = scope,
        )
    }
    includes(tvPromptsModule())
}

class GenericAnimeTv(
    private val context: Context,
    private val storageHolder: StorageHolder,
    private val watchLog: WatchLog,
    private val episodeFiles: EpisodeFiles,
    private val downloadQueue: DownloadQueueSource,
    private val dataStoreHandling: DataStoreHandling,
    private val notifier: InAppNotifier,
    appConfig: AppConfig,
) : GenericSharedAnime(appConfig = appConfig), GenericInfo {

    // Its own, because the page that started a download may be gone before the source answers
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            Log.e("GenericAnimeTv", "Download not started", error)
            notifier.error("Couldn't start the download", error.message)
        }
    )

    private var pagesOpened = 0

    override val deepLinkUri: String get() = "animeworldtv://"

    override val updateUnit: UpdateUnit get() = UpdateUnit.Episodes

    // The shared answer is the phone's
    override val apkString: AppUpdate.AppUpdates.() -> String?
        get() = {
            when (appConfig.buildType) {
                BuildType.NoFirebase -> animetvNoFirebaseFile
                BuildType.Full -> animetvFile
            }
        }

    /** Plays [episode] from the same server as the one before it, if it is offered. */
    suspend fun playFromSameServer(episode: KmpChapterModel, show: KmpInfoModel, navController: NavigationActions) =
        loadToPlay(episode, show, navController, seedColor = null, preferredStream = episodeLoader.playedStream)

    override suspend fun loadToPlay(
        model: KmpChapterModel,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
        preferredStream: StreamKey?,
    ) {
        val loads = episodeLoader.loadNumber
        super.loadToPlay(model, infoModel, navController, seedColor, preferredStream)
        if (episodeLoader.loadNumber == loads) sayBusy()
    }

    /** The loader was busy and ignored an episode. Mostly it still waits for a source that doesn't notice the cancelling. */
    private fun sayBusy() {
        val isDownload = episodeLoader.state?.action == EpisodeAction.Download
        notifier.info(
            if (isDownload) "Another download is still starting" else "The last episode is still stopping",
            "Try again in a moment",
            key = "episodeStopping",
        )
    }

    override fun playOrCast(
        navController: NavigationActions,
        storage: KmpStorage,
        model: KmpChapterModel,
        infoModel: KmpInfoModel,
        seedColor: Int?,
    ) {
        // Something else opened just before this, such as an episode from a phone
        if (episodeLoader.cancelledLoad == episodeLoader.loadNumber) return
        val screen = episodeVideoScreen(storage, model, infoModel, seedColor)
        val isReload = isPlaying(model.url, infoModel.url, screen, navController)
        // What follows an episode from a phone still belongs to it, also in incognito, until the user leaves the player
        val before = storageHolder.start?.takeIf { navController.isOnTop(screen) }
        storageHolder.hold(storage, model, infoModel)
        if (before != null) storageHolder.start = PlaybackStart(
            positionMs = before.positionMs.takeIf { isReload && before.incognito },
            incognito = before.incognito,
            onError = before.onError,
            requestId = before.requestId,
            isNext = before.isNext || !isReload,
        )
        openPlayer(screen, navController)
        // The same episode from another server was counted already
        if (!isReload && before?.incognito != true) watchLog.onEpisodeStarted(infoModel)
    }

    /**
     * Plays the stream of [storage], which a phone sent, in place of the player that is open.
     *
     * @param nowPlaying null when its show wasn't found. Then the player offers no other episodes.
     */
    fun playFromPhone(
        storage: KmpStorage,
        screen: VideoScreen,
        showTitle: String,
        posterUrl: String?,
        nowPlaying: NowPlaying?,
        start: PlaybackStart,
        navController: NavigationActions,
    ) {
        // Its screen would cover the player. A download only shows the choice of a server.
        val load = episodeLoader.state
        if (load?.action == EpisodeAction.Play || load?.step is EpisodeLoadStep.ChooseSource) {
            episodeLoader.decide(EpisodeLoadDecision.Cancel)
        }
        episodeLoader.forgetPlayedStream()
        val isReload = nowPlaying != null && isPlaying(nowPlaying.episode.url, nowPlaying.show.url, screen, navController)
        storageHolder.clear()
        storageHolder.storageModel = storage
        storageHolder.showTitle = showTitle.ifEmpty { null }
        storageHolder.posterUrl = posterUrl
        storageHolder.showUrl = screen.itemUrl
        storageHolder.sourceName = screen.source
        storageHolder.nowPlaying = nowPlaying
        storageHolder.start = start
        openPlayer(screen, navController)
        if (nowPlaying != null && !isReload && !start.incognito) watchLog.onEpisodeStarted(nowPlaying.show)
    }

    private fun isPlaying(episodeUrl: String, showUrl: String, screen: VideoScreen, navController: NavigationActions): Boolean {
        val playing = storageHolder.nowPlaying?.takeIf { navController.isOnTop(screen) }
        return playing?.episode?.url == episodeUrl && playing.show.url == showUrl
    }

    private fun openPlayer(screen: VideoScreen, navController: NavigationActions) {
        // One player at a time, however many episodes are chosen in it
        if (navController.isOnTop(screen)) navController.popBackStack()
        // The source may answer with a link that was open before. An equal page would get its closed player, or not open at
        // all. The TV's player has no use for the color, so that tells them apart.
        navController.navigate(screen.copy(seedColor = ++pagesOpened))
    }

    /** Plays the file without asking any source. */
    fun playSaved(episode: SavedEpisode, navController: NavigationActions) {
        // The player would play what is held instead
        storageHolder.clear()
        navController.navigate(episode.toVideoScreen().copy(seedColor = ++pagesOpened))
    }

    /** Where a download of [episode] goes now. Null, after telling the user why, when it can't start. */
    private suspend fun driveForDownload(episode: KmpChapterModel, show: KmpInfoModel): DownloadDrive? {
        val chosen = dataStoreHandling.tvDownloadDrive.get()
        val drive = episodeFiles.drives().find { it.id == chosen }
        when {
            drive == null && chosen.isEmpty() -> notifier.error("The TV's storage isn't available")
            drive == null -> notifier.error("The USB drive isn't connected", "Connect it, or choose where to save in Downloads")
            drive.freeBytes < MIN_FREE_BYTES -> notifier.error("Not enough space", "Less than 500 MB is free on ${drive.name}")
            else -> {
                // The queue knows downloads by folder and title. It would drop this one, or start it in place of the other.
                val key = "${drive.folder.path}/${downloadTitle(show.title, episode)}"
                if (episodeFiles.queue().first().none { it.key == key && it.isLive }) return drive
                val other = episodeFiles.episodeUrl(key)
                if (other == null || other == episode.url) {
                    notifier.info("This episode is already downloading")
                } else {
                    notifier.error("An episode with the same name is downloading", "Try again when it is done")
                }
            }
        }
        return null
    }

    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) {
        scope.launch {
            if (driveForDownload(model, infoModel) == null) return@launch
            val loads = episodeLoader.loadNumber
            loadForDownload(model, infoModel)
            if (episodeLoader.loadNumber == loads) sayBusy()
        }
    }

    override suspend fun enqueueResolved(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) {
        if (storage.isDash) {
            notifier.error("This source can't be downloaded")
            return
        }
        // Again, because choosing a server takes time
        val drive = driveForDownload(model, infoModel) ?: return
        runCatching { koinAnalytics().log(DownloadStarted(koinSourceName(model.source.serviceName), "anime")) }
        enqueueEpisodeDownload(context, episodeDownloadRequest(storage, model, infoModel, "${drive.folder.path}/"))
        notifier.success("Download started")
    }

    /** The downloader can't put the pieces of these together. It would save their playlist as the video. */
    private val KmpStorage.isDash
        get() = mimeType?.substringBefore(';')?.trim().equals("application/dash+xml", ignoreCase = true) ||
            link.orEmpty().substringBefore('#').substringBefore('?').endsWith(".mpd", ignoreCase = true)

    /** By the episode's URL. One without an entry has no download. A negative fraction stands for an unknown length. */
    override fun observeChapterDownloadStates(
        chapters: List<KmpChapterModel>,
        mangaTitle: String,
    ): Flow<Map<String, ChapterDownloadUiState>> {
        // Only for downloads whose request doesn't say which episode it is
        val byTitle = chapters.groupBy { downloadTitle(mangaTitle, it) }
        val urls = chapters.mapTo(HashSet()) { it.url }
        return combine(
            super<GenericSharedAnime>.observeChapterDownloadStates(chapters, mangaTitle),
            episodeFiles.queue(),
            episodeFiles.observeAll(),
        ) { starting, now, downloads ->
            // Only for how far they are. A row leaves it before its file is found, and would leave a gap.
            val running = now.filter { it.state == QueuedDownloadState.Running }.associateBy { it.key }
            buildMap {
                downloads.saved.mapNotNull { it.sidecar?.chapterUrl }.filter { it in urls }.forEach { put(it, ChapterDownloadUiState.Downloaded) }
                downloads.queue.forEach { row ->
                    val state = when (row.state) {
                        QueuedDownloadState.Running -> ChapterDownloadUiState.Downloading(running[row.key]?.progress ?: -1f)
                        QueuedDownloadState.Waiting -> ChapterDownloadUiState.Queued
                        QueuedDownloadState.Failed -> return@forEach
                    }
                    val url = downloads.episodeUrls[row.key]
                    val episodes = if (url != null) listOf(url) else byTitle[row.title].orEmpty().map { it.url }
                    episodes.filter { it in urls }.forEach { put(it, state) }
                }
                putAll(starting.filterKeys { it in urls })
            }
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    /** The one that [episodeDownloadRequest] gives a download. */
    private fun downloadTitle(show: String, episode: KmpChapterModel) = "$show - ${episode.name}"

    /** Also while its source is still asked for the link. */
    fun cancelDownload(episode: KmpChapterModel, show: KmpInfoModel) {
        val load = episodeLoader.state
        if (load?.action == EpisodeAction.Download && load.episodeUrl == episode.url) {
            episodeLoader.decide(EpisodeLoadDecision.Cancel)
            return
        }
        scope.launch {
            episodeFiles.queue().first()
                .filter { it.isLive && it.isOf(episode, show) }
                .forEach { downloadQueue.cancel(it.key) }
        }
    }

    private fun QueuedDownload.isOf(episode: KmpChapterModel, show: KmpInfoModel): Boolean {
        val url = episodeFiles.episodeUrl(key)
        return if (url != null) url == episode.url else title == downloadTitle(show.title, episode)
    }

    /** Plays the newest file of [episode]. */
    fun playDownload(episode: KmpChapterModel, navController: NavigationActions) {
        scope.launch {
            val saved = savedFiles(episode).firstOrNull()
            if (saved == null) {
                notifier.error("The download isn't there anymore")
            } else {
                withContext(Dispatchers.Main) { playSaved(saved, navController) }
            }
        }
    }

    /** Deletes [episode] from every drive that is connected. */
    fun deleteDownload(episode: KmpChapterModel) {
        scope.launch {
            val saved = savedFiles(episode)
            // None when their drive was pulled out a moment ago
            if (saved.isEmpty() || episodeFiles.delete(saved).isNotEmpty()) notifier.sayNotDeleted(1)
        }
    }

    private suspend fun savedFiles(episode: KmpChapterModel) =
        episodeFiles.observe().first().filter { it.sidecar?.chapterUrl == episode.url }

    override fun onNoDownloadSources(model: KmpChapterModel) {
        notifier.error("No sources found for ${model.name}")
    }

    override fun onResolveFailed(storage: KmpStorage, error: Throwable) {
        val name = listOfNotNull(storage.source, storage.quality).joinToString(" ").ifBlank { "stream" }
        notifier.error("Couldn't load $name", error.message ?: error::class.simpleName)
    }

    override fun deepLinkDetails(context: Context, itemModel: KmpItemModel?): PendingIntent? =
        deepLink(context, deepLinkDetailsUri(itemModel))

    override fun deepLinkSettings(context: Context): PendingIntent? =
        deepLink(context, deepLinkSettingsUri())

    override fun deepLinkUpdateCheckErrors(context: Context): PendingIntent? =
        deepLink(context, deepLinkUpdateCheckErrorsUri())

    override fun deepLink(context: Context, uri: Uri, cancelNotificationId: Int?): PendingIntent? =
        deepLinkSetup(
            context = context,
            uri = uri,
            activity = MainActivity::class.java,
            cancelNotificationId = cancelNotificationId,
        )
}
