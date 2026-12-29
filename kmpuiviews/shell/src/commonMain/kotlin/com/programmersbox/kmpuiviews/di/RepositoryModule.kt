package com.programmersbox.kmpuiviews.di

import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.CurrentSourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.FavoritesSearchRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.PrereleaseRepository
import com.programmersbox.kmpuiviews.repository.SetupRepository
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import com.programmersbox.kmpuiviews.telemetry.TelemetryController
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer

val repositories = module {
    singleOf(::SourceRepository)
    singleOf(::CurrentSourceRepository)
    singleOf(::TelemetrySourceNamer)
    singleOf(::TelemetryController)
    singleOf(::ChangingSettingsRepository)
    // Explicit so the defaulted clock stays Clock.System; singleOf would ask Koin for a Clock
    single {
        FavoritesRepository(
            dao = get(), systemAlerter = get(), authManager = get(), sourceRepository = get(),
            analytics = get(), sourceNamer = get(),
        )
    }
    singleOf(::FavoritesSearchRepository)
    single { PrereleaseRepository() }
    singleOf(::SetupRepository)
    singleOf(::DownloadReadMarker)
    includes(platformRepositories())
    singleOf(::ListRepository)
    singleOf(::IncognitoRepository)
    singleOf(::BookmarkRepository)
    single { ReleaseNotesRepository(get()) }
}

expect fun platformRepositories(): Module