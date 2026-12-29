package com.programmersbox.kmpuiviews.di

import com.programmersbox.datastore.IosPaths
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.PlatformDataStoreHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.datastore.encrypted.EncryptedDataStoreFactory
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.jsExtensionLoaderModule
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpuiviews.AboutLibraryBuilder
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.IconLoader
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.NavGraphSource
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewScheduler
import com.programmersbox.kmpuiviews.domain.dailyoverview.NoOpDailyOverviewScheduler
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportSharer
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionShareHandler
import com.programmersbox.kmpuiviews.presentation.updatecheck.NoOpUpdateCheckReportSharer
import com.programmersbox.kmpuiviews.translation.IosTranslationHandler
import com.programmersbox.kmpuiviews.translation.IosTranslationModelHandler
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.Zipper
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

// DataStore allows one instance per file, so it outlives any one Koin.
private val settingsStore by lazy {
    createProtobuf(
        serializer = SettingsSerializer(),
        fileName = "${IosPaths.applicationSupport()}/Settings.preferences_pb",
    )
}

actual fun platformModule(): Module = module {
    singleOf(::DateTimeFormatHandler)
    singleOf(::IconLoader)
    singleOf(::AboutLibraryBuilder)
    singleOf(::PlatformDataStoreHandling)
    singleOf(::EncryptedDataStoreFactory)
    single { NewSettingsHandling(settingsStore) }
    singleOf(::Zipper)
    singleOf(::ExtensionShareHandler)
    singleOf(::NoOpUpdateCheckReportSharer) { bind<UpdateCheckReportSharer>() }
    factoryOf(::ImageModifier)
    singleOf(::SystemAlerter)
    singleOf(::DownloadAndInstaller)
    single<DailyOverviewScheduler> { NoOpDailyOverviewScheduler }
    singleOf(::IosTranslationHandler) { bind<TranslationHandler>() }
    singleOf(::IosTranslationModelHandler) { bind<TranslationModelHandler>() }
    single<NavGraphSource> {
        object : NavGraphSource {
            override suspend fun read(): String? = null
            override val available = false
        }
    }
    single { SourceLoader(reload = get<JsExtensionImporter>()::loadInstalled, sourceRepository = get()) }
    includes(jsExtensionLoaderModule)
}
