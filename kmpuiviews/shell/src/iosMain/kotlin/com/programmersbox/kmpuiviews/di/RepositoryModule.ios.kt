package com.programmersbox.kmpuiviews.di

import com.programmersbox.datastore.IosPaths
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.currentAppVersion
import com.programmersbox.kmpuiviews.domain.NotificationScreenInterface
import com.programmersbox.kmpuiviews.releasenotes.FileReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesStore
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.IosBackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.IosDownloadStateRepository
import com.programmersbox.kmpuiviews.repository.IosNotificationScreenRepository
import com.programmersbox.kmpuiviews.repository.IosWorkRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.repository.PlatformRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

actual fun platformRepositories(): Module = module {
    singleOf(::NotificationRepository)
    single<ReleaseNotesStore> { FileReleaseNotesStore("${IosPaths.applicationSupport()}/release-notes.json") }
    single {
        ReleaseNotesBuildInfo(
            appName = get<AppConfig>().appName,
            version = currentAppVersion(),
            isPrerelease = BuildKonfig.IS_PRERELEASE,
        )
    }
    singleOf(::SourceInfoRepository)
    singleOf(::PlatformRepository)
    singleOf(::IosNotificationScreenRepository) { bind<NotificationScreenInterface>() }
    singleOf(::IosWorkRepository) { bind<WorkRepository>() }
    singleOf(::IosBackgroundWorkHandler) { bind<BackgroundWorkHandler>() }
    singleOf(::IosDownloadStateRepository) { bind<DownloadStateInterface>() }
}
