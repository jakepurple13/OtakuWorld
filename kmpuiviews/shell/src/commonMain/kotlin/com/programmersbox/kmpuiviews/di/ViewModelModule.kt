package com.programmersbox.kmpuiviews.di

import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.presentation.bookmarks.BookmarkChaptersViewModel
import com.programmersbox.kmpuiviews.presentation.dailyoverview.DailyOverviewViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.ReleaseNotesDetailViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.ReleaseNotesViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.AppUpdateViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.WhatsNewAfterUpdateViewModel
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.DailyOverviewSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.debug.navmap.NavMapViewModel
import com.programmersbox.kmpuiviews.presentation.details.DetailsViewModel
import com.programmersbox.kmpuiviews.presentation.dictionary.DictionaryDetailViewModel
import com.programmersbox.kmpuiviews.presentation.dictionary.DictionaryFormViewModel
import com.programmersbox.kmpuiviews.presentation.dictionary.DictionaryListViewModel
import com.programmersbox.kmpuiviews.presentation.favorite.FavoriteViewModel
import com.programmersbox.kmpuiviews.presentation.notes.NoteDetailViewModel
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsViewModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchViewModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.SourceSearchViewModel
import com.programmersbox.kmpuiviews.presentation.history.HistoryViewModel
import com.programmersbox.kmpuiviews.presentation.notes.AllNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.CatchUpViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationScreenViewModel
import com.programmersbox.kmpuiviews.presentation.recent.RecentViewModel
import com.programmersbox.kmpuiviews.presentation.settings.SettingViewModel
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoViewModel
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.accountstatdetails.AccountStatDetailsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.backuprestore.BackupWizardViewModel
import com.programmersbox.kmpuiviews.presentation.settings.backuprestore.RestoreWizardViewModel
import com.programmersbox.kmpuiviews.presentation.settings.downloadstate.DownloadStateViewModel
import com.programmersbox.kmpuiviews.presentation.settings.exceptions.ExceptionViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.incognito.IncognitoViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuCustomListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportFullListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.moresettings.MoreSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.prerelease.PrereleaseViewModel
import com.programmersbox.kmpuiviews.presentation.settings.translationhub.TranslationHubViewModel
import com.programmersbox.kmpuiviews.presentation.settings.translationmodels.TranslationViewModel
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerInfoViewModel
import com.programmersbox.kmpuiviews.presentation.updatecheck.UpdateCheckErrorsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.updatesources.UpdateSourcesViewModel
import com.programmersbox.kmpuiviews.presentation.urlopener.UrlOpenerViewModel
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.utils.Backup
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.map
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModels: Module = module {
    viewModelOf(::NotificationSettingsViewModel)
    viewModelOf(::NotificationScreenViewModel)
    viewModelOf(::DailyOverviewViewModel)
    viewModel { ReleaseNotesViewModel(get(), get()) }
    viewModel { (version: String) -> ReleaseNotesDetailViewModel(version, get(), get()) }
    viewModel { (startDownload: Boolean) -> AppUpdateViewModel(startDownload, get(), get(), get(), get(), get(), get()) }
    viewModel { WhatsNewAfterUpdateViewModel(get(), get()) }
    viewModelOf(::DailyOverviewSettingsViewModel)
    viewModelOf(::CatchUpViewModel)
    viewModelOf(::PrereleaseViewModel)
    // Not viewModelOf, here and for the lists: it would look for the platform features in Koin
    viewModel { ExtensionListViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModelOf(::IncognitoViewModel)
    viewModelOf(::FavoriteViewModel)
    // Not viewModelOf: it would look for the connectivity flow in Koin
    viewModel { params -> GlobalSearchViewModel(params.get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModelOf(::SourceSearchViewModel)
    viewModelOf(::RecentViewModel)
    viewModelOf(::ImportFullListViewModel)
    viewModelOf(::ImportListViewModel)
    viewModel { OtakuListViewModel(get(), get()) }
    viewModel { MoreSettingsViewModel(get(), getAll()) }
    viewModel {
        BackupWizardViewModel<PlatformFile>(
            uiInfos = getAll(),
            listDao = get(),
            resultsFlow = get<BackgroundWorkHandler>().backupResultsFlow(),
            startBackup = { file, keys, listIds -> get<BackgroundWorkHandler>().startBackup(file, keys, listIds) },
            analytics = get(),
        )
    }
    viewModel {
        RestoreWizardViewModel<PlatformFile>(
            uiInfos = getAll(),
            peekZip = { file -> get<Backup>().peekBackup(file, getAll()) },
            peekListContents = { file -> get<Backup>().peekListContents(file) },
            resultsFlow = get<BackgroundWorkHandler>().restoreResultsFlow(),
            startRestore = { file, keys, listIds -> get<BackgroundWorkHandler>().startRestore(file, keys, listIds) },
            analytics = get(),
        )
    }
    viewModelOf(::SettingViewModel)
    viewModelOf(::DetailsViewModel)
    viewModelOf(::TranslationViewModel)
    viewModel { TranslationHubViewModel(get(), handler = getOrNull()) }
    viewModelOf(::DownloadStateViewModel)
    viewModel {
        AccountInfoViewModel(
            itemDao = get(),
            heatMapDao = get(),
            activityDao = get(),
            authManager = get(),
            providers = getAll()
        )
    }
    viewModelOf(::HistoryViewModel)
    viewModelOf(::WorkerInfoViewModel)
    viewModelOf(::UrlOpenerViewModel)
    viewModelOf(::OtakuCustomListViewModel)
    viewModel { ExceptionViewModel(get(), get(), get(), versionName = get<SourceInfoRepository>()::versionName) }
    viewModelOf(::BookmarkChaptersViewModel)
    viewModelOf(::DetailsNotesViewModel)
    viewModelOf(::AllNotesViewModel)
    viewModelOf(::NoteDetailViewModel)
    viewModelOf(::DictionaryListViewModel)
    viewModelOf(::DictionaryDetailViewModel)
    viewModelOf(::DictionaryFormViewModel)
    viewModelOf(::AccountStatDetailsViewModel)
    viewModelOf(::UpdateCheckErrorsViewModel)
    viewModel { AiSettingsViewModel(get(), get(), picker = getOrNull(), unused = getOrNull(), ollama = getOrNull()) }
    viewModelOf(::UpdateSourcesViewModel)
    viewModelOf(::NavMapViewModel)
    viewModel {
        QuickActionsViewModel(
            controller = get(),
            workRepository = get(),
            reportStore = get(),
            backgroundWorkHandler = get(),
            navigationActions = get(),
            counts = get(),
            dailyOverviewEnabled = get<DailyOverviewSettings>().prefs.map { it.enabled },
            analytics = get(),
        )
    }

    includes(platformViewModels())
}

expect fun platformViewModels(): Module