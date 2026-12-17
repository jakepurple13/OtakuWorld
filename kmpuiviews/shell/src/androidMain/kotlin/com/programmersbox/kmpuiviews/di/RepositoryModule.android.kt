package com.programmersbox.kmpuiviews.di

import com.programmersbox.kmpuiviews.domain.NotificationScreenInterface
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandlerImpl
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.DownloadStateRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.repository.NotificationScreenRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.repository.WorkRepositoryImpl
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.appVersion
import com.programmersbox.kmpuiviews.releasenotes.FileReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesStore
import com.programmersbox.kmpuiviews.utils.AppConfig
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import java.io.File

actual fun platformRepositories(): Module = module {
    singleOf(::NotificationRepository)
    single<ReleaseNotesStore> { FileReleaseNotesStore(File(androidContext().filesDir, "release-notes.json")) }
    single {
        ReleaseNotesBuildInfo(
            appName = get<AppConfig>().appName,
            version = androidContext().appVersion,
            isPrerelease = BuildKonfig.IS_PRERELEASE,
        )
    }
    singleOf(::SourceInfoRepository)
    singleOf(::NotificationScreenRepository) { bind<NotificationScreenInterface>() }
    singleOf(::WorkRepositoryImpl) { bind<WorkRepository>() }
    singleOf(::BackgroundWorkHandlerImpl) { bind<BackgroundWorkHandler>() }
    singleOf(::DownloadStateRepository) { bind<DownloadStateInterface>() }
}