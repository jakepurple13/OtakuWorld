package com.programmersbox.kmpuiviews.di

import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.releasenotes.InMemoryReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesStore
import com.programmersbox.kmpuiviews.utils.AppConfig
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformRepositories(): Module = module {
    single<ReleaseNotesStore> { InMemoryReleaseNotesStore() }
    single {
        ReleaseNotesBuildInfo(
            appName = get<AppConfig>().appName,
            version = BuildKonfig.VERSION_NAME_KMP,
            isPrerelease = BuildKonfig.IS_PRERELEASE,
        )
    }
}