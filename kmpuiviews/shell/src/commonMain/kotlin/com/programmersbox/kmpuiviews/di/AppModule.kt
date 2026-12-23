package com.programmersbox.kmpuiviews.di

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.encrypted.EncryptedDataStoreHandling
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.presentation.quickactions.DaoQuickActionCounts
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionCounts
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsController
import com.programmersbox.kmpuiviews.domain.MediaUpdateChecker
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aitext.AiSettings
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.presentation.notifications.UpdateSummaryCache
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.accountstats.MoodStatisticsProvider
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggester
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.details.TldrCache
import com.programmersbox.kmpuiviews.domain.aitext.DefaultAiText
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFactsBuilder
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.TemplateEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.platformAutomaticOrder
import com.programmersbox.kmpuiviews.domain.updatecheck.DataStoreUpdateCheckReportStore
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.navigation.buildKmpGraph
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.accountstats.CollectionStatisticsProvider
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.accountstats.DiscoveryStatisticsProvider
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.accountstats.SystemStatisticsProvider
import com.programmersbox.kmpuiviews.presentation.settings.search.DefaultSettingsItems
import com.programmersbox.kmpuiviews.presentation.settings.search.SettingsSearchViewModel
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.workers.WorkerDisplayRegistry
import com.programmersbox.kmpuiviews.repository.WorkRunHistory
import com.programmersbox.kmpuiviews.repository.WorkRunHistoryImpl
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.backupproccesor.ActivityBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.BackupSettingsProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.BookmarksBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.ChaptersWatchedBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.DictionaryBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.EncryptedBackupSettingsProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.FavoriteBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.HeatMapBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.HistoryBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.IncognitoBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.ListBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.NewSettingsBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.NotesBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.NotificationsBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.RecentlyViewedBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.RecommendationsBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.SkippedUpdateSourcesBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.SourceOrderBackupProcessor
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.qrcode.qrCodeModule
import com.programmersbox.sharedcomponents.stats.StatisticsProvider
import com.programmersbox.sharedtools.SearchRegistryItem
import com.programmersbox.supabaseintegration.di.supabaseModule
import com.programmersbox.supabaseintegration.sync.SupabaseAppId
import com.programmersbox.supabaseintegration.sync.SyncConfigDataStore
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import org.koin.dsl.module
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

val appModule = module {
    singleOf(::AppUpdateCheck)
    single { AppUpdateRepository(get(), get()) }
    singleOf(::AppUpdateStatusStore)
    single<InAppNotifier> { DefaultInAppNotifier() }
    singleOf(::QuickActionsController)
    // Explicit so clock and zone keep their defaults; singleOf would ask Koin for them
    single { DaoQuickActionCounts(itemDao = get(), listDao = get(), heatMapDao = get()) } bind QuickActionCounts::class
    single { JsExtensionSourceBridge(get(), get()) }
    single { NativeCatalogs(getAll()) }
    single {
        OtakuWorldCatalog(
            get<KmpGenericInfo>().sourceType
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        )
    }

    single {
        ComposeSettingsDsl()
            .apply(get<KmpGenericInfo>().composeCustomPreferences())
    }

    singleOf(::EncryptedDataStoreHandling)
    singleOf(::DataStoreHandling)
    single<WorkRunHistory> { get<DataStoreHandling>().lastWorkRunPrune.let { WorkRunHistoryImpl(get(), it::get, it::set) } }
    single { WorkerDisplayRegistry(getAll()) }
    single { DailyOverviewSettings(get(), get()) }
    singleOf(::TemplateEngine) bind SummaryEngine::class
    single { EngineResolver(getAll<SummaryEngine>(), platformAutomaticOrder) }
    singleOf(::TldrCache)
    single<AiSettings> {
        val scope = this
        DataStoreAiSettings(get()) { scope.get<AiSettingsMigration>().ensureRun() }
    }
    singleOf(::AiNotices)
    single {
        val scope = this
        AiSettingsMigration(get(), { scope.get<EncryptedDataStoreHandling>() }, get(), get())
    }
    singleOf(::UpdateSummaryCache)
    singleOf(::MoodRepository)
    singleOf(::ListMoodRepository)
    singleOf(::ListSuggester)
    single<AiText> { DefaultAiText(getAll(), getOrNull(), get(), analytics = get()) }
    singleOf(::MediaUpdateChecker)
    singleOf(::DataStoreUpdateCheckReportStore) bind UpdateCheckReportStore::class
    singleOf(::SharedCoverBitmaps)
    factoryOf(::Backup)
    // Explicit so clock and zone keep their defaults; factoryOf would ask Koin for them
    factory {
        DailyFactsBuilder(
            itemDao = get(),
            heatMapDao = get(),
            historyDao = get(),
            reportStore = get(),
            genericInfo = get(),
        )
    }
    backupProcessors()
    includes(platformModule())

    single {
        val pollDataStore = DataStoreHandler(
            longPreferencesKey("pollInterval"),
            5.minutes.inWholeMilliseconds
        )
        val maxRetriesDataStore = DataStoreHandler(
            intPreferencesKey("maxRetries"),
            3
        )
        val initialBackoffDataStore = DataStoreHandler(
            longPreferencesKey("initialBackoff"),
            10.minutes.inWholeMilliseconds
        )
        val maxBackOffDataStore = DataStoreHandler(
            longPreferencesKey("maxBackoff"),
            1.hours.inWholeMilliseconds
        )

        SyncConfigDataStore(
            pollIntervalMs = pollDataStore.asFlow(),
            setPollIntervalMs = { pollDataStore.set(it) },
            maxRetries = maxRetriesDataStore.asFlow(),
            setMaxRetries = { maxRetriesDataStore.set(it) },
            initialBackoffMs = initialBackoffDataStore.asFlow(),
            setInitialBackoffMs = { initialBackoffDataStore.set(it) },
            maxBackoffMs = maxBackOffDataStore.asFlow(),
            setMaxBackoffMs = { maxBackOffDataStore.set(it) },
        )
    }

    // Keeps each app's Supabase rows separate when apps share an account
    single { SupabaseAppId(get<AppConfig>().appName.lowercase()) }

    viewModel { SettingsSearchViewModel(getAll()) }
    single { DefaultSettingsItems(hasDownloads = get<KmpGenericInfo>().sourceType in setOf("manga", "anime")) } bind SearchRegistryItem::class

    factoryOf(::CollectionStatisticsProvider) bind StatisticsProvider::class
    factoryOf(::MoodStatisticsProvider) bind StatisticsProvider::class
    factoryOf(::DiscoveryStatisticsProvider) bind StatisticsProvider::class
    factoryOf(::SystemStatisticsProvider) bind StatisticsProvider::class

    includes(
        supabaseModule(),
        qrCodeModule(),
        buildKmpGraph()
    )
}

private fun Module.backupProcessors() {
    backupProcessorWithUiInfo("backupSettings", ::BackupSettingsProcessor)
    backupProcessorWithUiInfo("encryptedBackupSettings", ::EncryptedBackupSettingsProcessor)
    backupProcessorWithUiInfo("bookmarks", ::BookmarksBackupProcessor)
    backupProcessorWithUiInfo("chaptersWatched", ::ChaptersWatchedBackupProcessor)
    backupProcessorWithUiInfo("favorite", ::FavoriteBackupProcessor)
    backupProcessorWithUiInfo("heatMap", ::HeatMapBackupProcessor)
    backupProcessorWithUiInfo("history", ::HistoryBackupProcessor)
    backupProcessorWithUiInfo("incognito", ::IncognitoBackupProcessor)
    backupProcessorWithUiInfo("list", ::ListBackupProcessor)
    backupProcessorWithUiInfo("newSettings", ::NewSettingsBackupProcessor)
    backupProcessorWithUiInfo("notifications", ::NotificationsBackupProcessor)
    backupProcessorWithUiInfo("sourceOrder", ::SourceOrderBackupProcessor)
    backupProcessorWithUiInfo("notes", ::NotesBackupProcessor)
    backupProcessorWithUiInfo("recommendations", ::RecommendationsBackupProcessor)
    backupProcessorWithUiInfo("dictionary", ::DictionaryBackupProcessor)
    backupProcessorWithUiInfo("activity", ::ActivityBackupProcessor)
    backupProcessorWithUiInfo("recentlyViewed", ::RecentlyViewedBackupProcessor)
    backupProcessorWithUiInfo("skippedUpdateSources", ::SkippedUpdateSourcesBackupProcessor)
}

expect fun platformModule(): Module