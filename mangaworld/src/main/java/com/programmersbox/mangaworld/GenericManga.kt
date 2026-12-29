package com.programmersbox.mangaworld

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import java.io.File
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.downloads.DownloadSidecarRoots
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.kmpuiviews.utils.plus
import com.programmersbox.kmpuiviews.workers.workerDisplay
import com.programmersbox.manga.shared.ChapterHolder
import com.programmersbox.manga.shared.GenericSharedManga
import com.programmersbox.manga.shared.downloads.DownloadChapterWorker
import com.programmersbox.manga.shared.downloads.DownloadedMediaHandler
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import com.programmersbox.manga.pagetranslate.di.pageTranslateModule
import com.programmersbox.manga.shared.mangaSharedModule
import com.programmersbox.manga.shared.reader.ReadViewModel
import com.programmersbox.manga.shared.translate.ChapterTranslateQueue
import com.programmersbox.manga.shared.translate.chapterTranslateRequests
import com.programmersbox.manga.shared.translate.pageTranslationSettings
import com.programmersbox.manga.shared.translate.ChapterTranslateStore
import com.programmersbox.manga.shared.translate.MarkChapterReadyWorker
import com.programmersbox.manga.shared.translate.TranslateChapterWorker
import com.programmersbox.manga.shared.translate.WorkManagerChapterTranslateQueue
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import com.programmersbox.mihon.mihonModule
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.source_utilities.NetworkHelper
import com.programmersbox.uiviews.GenericInfo
import com.programmersbox.uiviews.utils.bindsGenericInfo
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

val appModule = module {
    singleOf(::GenericManga) { bindsGenericInfo() }
    single { SystemAlerter(get(), get(), BuildConfig.APPLICATION_ID) }
    singleOf(::NetworkHelper)
    single { NotificationLogo(R.drawable.manga_world_round_logo) }
    single {
        MangaNewSettingsHandling(
            createProtobuf(
                context = get(),
                serializer = MangaNewSettingsSerializer,
                fileName = "MangaSettings.preferences_pb"
            )
        )
    }
    factoryOf(::DownloadedMediaHandler)
    factory { Zipper(get(), getAll<BackupProcessor>(), get()) }
    singleOf(::MangaDownloadManager)
    single {
        object : DownloadSidecarRoots {
            override fun roots() =
                listOf(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MangaWorld").absolutePath)

            override fun companions() = listOf(ChapterStore.COMPANION)
        }
    }
    workerOf(::DownloadChapterWorker)
    workerDisplay(
        DownloadChapterWorker::class.java,
        "Download chapter",
        "Saves a chapter for offline reading.",
        WorkerIcon.Download,
    )
    single { ChapterTranslateStore(File(androidContext().noBackupFilesDir, "chapter_translate_queue.json")) }
    single<ChapterTranslateQueue> { WorkManagerChapterTranslateQueue(androidContext(), get(), get(), get()) }
    chapterTranslateRequests()
    pageTranslationSettings(table = false)
    workerOf(::TranslateChapterWorker)
    workerOf(::MarkChapterReadyWorker)
    workerDisplay(
        TranslateChapterWorker::class.java,
        "Translate chapter",
        "Translates a downloaded chapter's pages, one chapter at a time.",
        WorkerIcon.Generic,
    )

    navigation<Screen.SourcePreferences> { MihonPreferencesScreen(it.serviceName) }

    single<LanguagePacks> { MlKitLanguagePacks(get()) }

    includes(
        mangaSharedModule(),
        mihonModule,
        // noFirebase has no translator: isAvailable is false there, so the reader hides 文A.
        pageTranslateModule(
            rootDir = { androidContext().filesDir.absolutePath },
            cacheDir = { androidContext().cacheDir.absolutePath },
            available = { get<TranslationModelHandler>().isAvailable },
        ),
    )
}

//TODO: For multiplatform, maybe this becomes an open class that then the Android version overrides
// while ios and desktop just use the open class?
class GenericManga(
    val context: Context,
    val chapterHolder: ChapterHolder,
    mangaSettingsHandling: MangaNewSettingsHandling,
    settingsHandling: NewSettingsHandling,
    appConfig: AppConfig,
    navigationActions: NavigationActions,
    mangaDownloadManager: MangaDownloadManager,
) : GenericSharedManga(
    mangaSettingsHandling = mangaSettingsHandling,
    settingsHandling = settingsHandling,
    appConfig = appConfig,
    navigationActions = navigationActions,
    mangaDownloadManager = mangaDownloadManager,
), GenericInfo {

    override val deepLinkUri: String get() = "mangaworld://"

    override suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
    ) {
        chapterHolder.chapters = allChapters
        chapterHolder.chapterModel = model
        ReadViewModel.navigateToMangaReader(
            navController,
            infoModel.title,
            model.url,
            model.sourceUrl,
            seedColor = seedColor
        )
    }

    override fun composeCustomPreferences(): ComposeSettingsDsl.() -> Unit {
        return super<GenericSharedManga>.composeCustomPreferences() + super<GenericInfo>.composeCustomPreferences()
    }

    override fun deepLinkDetails(context: Context, itemModel: KmpItemModel?): PendingIntent? {
        return deepLinkSetup(
            context = context,
            uri = deepLinkDetailsUri(itemModel),
            activity = MainActivity::class.java
        )
    }

    override fun deepLinkSettings(context: Context): PendingIntent? {
        return deepLinkSetup(
            context = context,
            uri = deepLinkSettingsUri(),
            activity = MainActivity::class.java
        )
    }

    override fun deepLinkUpdateCheckErrors(context: Context): PendingIntent? {
        return deepLinkSetup(
            context = context,
            uri = deepLinkUpdateCheckErrorsUri(),
            activity = MainActivity::class.java
        )
    }

    override fun deepLink(context: Context, uri: Uri, cancelNotificationId: Int?): PendingIntent? {
        return deepLinkSetup(
            context = context,
            uri = uri,
            activity = MainActivity::class.java,
            cancelNotificationId = cancelNotificationId,
        )
    }
}