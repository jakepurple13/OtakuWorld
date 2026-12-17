package com.programmersbox.kmpuiviews.di

import com.programmersbox.kmpuiviews.domain.NotificationScreenInterface
import com.programmersbox.kmpuiviews.repository.DesktopManualCheckTracker
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.DownloadStateRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.repository.NotificationScreenRepository
import com.programmersbox.kmpuiviews.repository.PlatformRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.repository.WorkerRepositoryImpl
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.releasenotes.FileReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesStore
import com.programmersbox.kmpuiviews.utils.AppConfig
import io.ktor.client.HttpClient
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module
import java.io.File

actual fun platformRepositories(): Module = module {
    singleOf(::NotificationRepository)
    single<ReleaseNotesStore> { FileReleaseNotesStore(File(get<AppDirs>().getUserDataDir(), "release-notes.json")) }
    single {
        ReleaseNotesBuildInfo(
            appName = get<AppConfig>().appName,
            version = BuildKonfig.VERSION_NAME_KMP,
            isPrerelease = BuildKonfig.IS_PRERELEASE,
        )
    }
    singleOf(::DesktopManualCheckTracker)
    singleOf(::WorkerRepositoryImpl) { bind<WorkRepository>() }
    single {
        DownloadStateRepository(
            client = HttpClient(),
            stores = getAll(),
            tempDir = File(get<AppDirs>().getUserCacheDir(), "extension-downloads"),
            reload = { get<SourceLoader>().blockingLoad() },
        )
    } bind DownloadStateInterface::class
    singleOf(::NotificationScreenRepository) { bind<NotificationScreenInterface>() }
    single { SourceInfoRepository(getAll()) }
    singleOf(::PlatformRepository)
}