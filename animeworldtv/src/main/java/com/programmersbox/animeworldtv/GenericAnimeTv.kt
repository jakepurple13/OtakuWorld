package com.programmersbox.animeworldtv

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import com.programmersbox.anime.shared.ContinueWatchingLog
import com.programmersbox.anime.shared.GenericSharedAnime
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.StreamKey
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.subtitles.DataStoreSubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.details.TitleEdits
import com.programmersbox.animeworldtv.home.HomeViewModel
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.ContinuingViewModel
import com.programmersbox.animeworldtv.library.SavedViewModel
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.updates.UpdatesViewModel
import com.programmersbox.aniyomi.aniyomiModule
import com.programmersbox.cloudstream.cloudstreamModule
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.di.navigationModule
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.downloads.DownloadSidecarRoots
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.sharedcomponents.Navigator
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.uiviews.GenericInfo
import com.programmersbox.uiviews.utils.bindsGenericInfo
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.binds
import org.koin.dsl.module

private val tvNavigationModule = module {
    single { Navigation3Actions(TvHome) } binds arrayOf(NavigationActions::class, Navigator::class)
}

val tvAppModule = module {
    singleOf(::GenericAnimeTv) { bindsGenericInfo() }
    single { NotificationLogo(R.mipmap.ic_launcher_foreground) }
    single { StorageHolder() }
    singleOf(::WatchLog)
    singleOf(::ContinueWatchingLog)
    viewModel { TvPlayerViewModel(it.get(), get<Context>(), get(), get(), get(), get(), get()) }
    viewModelOf(::HomeViewModel)
    viewModelOf(::TitlesViewModel)
    viewModelOf(::ContinuingViewModel)
    viewModelOf(::SavedViewModel)
    viewModelOf(::UpdatesViewModel)
    singleOf(::StartEpisode)
    singleOf(::TitleEdits)
    single<SubtitleSettingsRepository> { DataStoreSubtitleSettingsRepository(get<Context>()) }
    single { DownloadSidecarRoots { listOfNotNull(get<Context>().getExternalFilesDir(null)?.path) } }
    singleOf(::Backup)
    factory { Zipper(get(), getAll<BackupProcessor>(), get()) }
    single { SystemAlerter(get(), get(), BuildConfig.APPLICATION_ID) }

    // The shared one starts on Browse. Koin loads a module once, at its first mention, and what comes later wins.
    includes(navigationModule, tvNavigationModule)
    includes(aniyomiModule)
    includes(cloudstreamModule)
}

class GenericAnimeTv(
    private val storageHolder: StorageHolder,
    private val watchLog: WatchLog,
    private val notifier: InAppNotifier,
    appConfig: AppConfig,
) : GenericSharedAnime(appConfig = appConfig), GenericInfo {

    private var pagesOpened = 0

    override val deepLinkUri: String get() = "animeworldtv://"

    override val updateUnit: UpdateUnit get() = UpdateUnit.Episodes

    // No TV APK is published yet, and the shared answer is the phone's
    override val apkString: AppUpdate.AppUpdates.() -> String? get() = { null }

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
        // The loader was busy and ignored this one. Mostly it still waits for a source that doesn't notice the cancelling.
        if (episodeLoader.loadNumber == loads) {
            notifier.info("The last episode is still stopping", "Try again in a moment", key = "episodeStopping")
        }
    }

    override fun playOrCast(
        navController: NavigationActions,
        storage: KmpStorage,
        model: KmpChapterModel,
        infoModel: KmpInfoModel,
        seedColor: Int?,
    ) {
        val screen = episodeVideoScreen(storage, model, infoModel, seedColor)
        val playerIsOpen = navController.isOnTop(screen)
        val playing = storageHolder.nowPlaying?.takeIf { playerIsOpen }
        val isReload = playing?.episode?.url == model.url && playing.show.url == infoModel.url
        storageHolder.hold(storage, model, infoModel)
        // One player at a time, however many episodes are chosen in it
        if (playerIsOpen) navController.popBackStack()
        // The source may answer with a link that was open before. An equal page would get its closed player, or not open at
        // all. The TV's player has no use for the color, so that tells them apart.
        navController.navigate(screen.copy(seedColor = ++pagesOpened))
        // The same episode from another server was counted already
        if (!isReload) watchLog.onEpisodeStarted(infoModel)
    }

    // The TV has no downloads yet
    override fun canStartDownload(): Boolean = false

    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) = Unit

    override suspend fun enqueueResolved(storage: KmpStorage, model: KmpChapterModel, infoModel: KmpInfoModel) = Unit

    override fun onNoDownloadSources(model: KmpChapterModel) = Unit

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
