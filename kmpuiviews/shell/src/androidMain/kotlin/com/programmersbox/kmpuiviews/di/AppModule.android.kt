package com.programmersbox.kmpuiviews.di

import android.content.Context
import android.os.Process
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.WorkManager
import com.programmersbox.telemetry.events.ExtensionUninstalled
import com.programmersbox.telemetry.events.ExtensionUpdated
import com.programmersbox.telemetry.events.ExtensionInstalled
import com.programmersbox.kmpextensionloader.ExtensionChange
import com.programmersbox.kmpuiviews.telemetry.TelemetrySourceNamer
import com.programmersbox.telemetry.Analytics
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.PlatformDataStoreHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.datastore.encrypted.EncryptedDataStoreFactory
import com.programmersbox.jsextensionloader.jsExtensionLoaderModule
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpuiviews.AboutLibraryBuilder
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.IconLoader
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.aitext.MlKitNanoTools
import com.programmersbox.kmpuiviews.dailyoverview.LiteRtRuntime
import com.programmersbox.kmpuiviews.dailyoverview.LocalEngine
import com.programmersbox.kmpuiviews.dailyoverview.NanoEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewScheduler
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.NavGraphSource
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionShareHandler
import com.programmersbox.kmpuiviews.presentation.updatecheck.AndroidUpdateCheckReportSharer
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportSharer
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.repository.PlatformRepository
import com.programmersbox.kmpuiviews.utils.DeepLinks
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import com.programmersbox.kmpuiviews.workers.WorkManagerDailyOverviewScheduler
import com.programmersbox.kmpuiviews.workers.WorkManagerModelDownloads
import com.programmersbox.kmpuiviews.workers.UpdateNotification
import com.programmersbox.kmpuiviews.workers.WorkRunWatcher
import com.programmersbox.kmpuiviews.workers.kmpWorkerDisplays
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aimodel.AndroidExitReasons
import com.programmersbox.kmpuiviews.domain.aimodel.DefaultModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelChoiceMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloader
import com.programmersbox.kmpuiviews.domain.aimodel.ModelDownloads
import com.programmersbox.kmpuiviews.domain.aimodel.ModelFileMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelHealthStore
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.UnusedModelFiles
import com.programmersbox.kmpuiviews.domain.aimodel.UnusedModels
import com.programmersbox.kmpuiviews.domain.aimodel.androidDeviceSpecs
import com.programmersbox.kmpuiviews.domain.aimodel.installModelDownloadTimeouts
import com.programmersbox.kmpuiviews.domain.aitext.NanoTools
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImports
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.PlatformModelImports
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.File
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

actual fun platformModule(): Module = module {
    // navgraph.json is only packaged in debug/noFirebase builds; elsewhere this reads null.
    single<NavGraphSource> {
        val context = get<Context>()
        object : NavGraphSource {
            override val available: Boolean by lazy {
                runCatching { context.assets.list("")?.contains("navgraph.json") == true }.getOrDefault(false)
            }

            override suspend fun read(): String? = withContext(Dispatchers.IO) {
                runCatching { context.assets.open("navgraph.json").bufferedReader().use { it.readText() } }.getOrNull()
            }
        }
    }
    singleOf(::PackageInstallEngine)
    singleOf(::InstallStatusRepository)
    singleOf(::DownloadAndInstaller)
    singleOf(::IconLoader)
    singleOf(::DateTimeFormatHandler)
    singleOf(::AboutLibraryBuilder)
    singleOf(::PlatformDataStoreHandling)
    single {
        NewSettingsHandling(
            createProtobuf(
                context = get<Context>(),
                serializer = SettingsSerializer()
            ),
        )
    }

    single {
        val analytics = get<Analytics>()
        val namer = get<TelemetrySourceNamer>()
        SourceLoader(
            application = get(),
            context = get(),
            sourceType = get<KmpGenericInfo>().sourceType,
            sourceRepository = get(),
            nativeCatalogs = get(),
            onExtensionChange = { change, packageName, catalog ->
                val name = namer.packageName(packageName)
                analytics.log(
                    when (change) {
                        ExtensionChange.Installed -> ExtensionInstalled(name, catalog)
                        ExtensionChange.Updated -> ExtensionUpdated(name)
                        ExtensionChange.Removed -> ExtensionUninstalled(name)
                    }
                )
            },
        )
    }

    singleOf(::DeepLinks)

    singleOf(::UpdateNotification)
    singleOf(::PlatformRepository)
    singleOf(::ExtensionShareHandler)
    singleOf(::AndroidUpdateCheckReportSharer) { bind<UpdateCheckReportSharer>() }
    factoryOf(::ImageModifier)
    singleOf(::EncryptedDataStoreFactory)
    single<NanoTools> { MlKitNanoTools(androidContext(), get()) }
    singleOf(::NanoEngine) { bind<SummaryEngine>() }
    single { LocalModelRunner(LiteRtRuntime(androidContext()), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    single {
        ModelHealthStore(
            // Not backed up: what crashes this phone says nothing about the next one
            dir = File(androidContext().noBackupFilesDir, "ai-health"),
            exits = AndroidExitReasons(androidContext()),
            versionCode = PackageInfoCompat.getLongVersionCode(
                androidContext().packageManager.getPackageInfo(androidContext().packageName, 0)
            ),
            pid = Process.myPid(),
            now = System::currentTimeMillis,
        )
    }
    single {
        ModelFileMigration(
            modelsDir = File(androidContext().filesDir, "models"),
            cacheDir = File(androidContext().cacheDir, "models"),
            dataStore = get(),
            notices = get(),
            runsLocalModels = androidDeviceSpecs(androidContext()).runsLocalModels,
        )
    }
    single {
        val nano = get<NanoEngine>()
        val settings = get<AiSettingsMigration>()
        LocalModels(
            modelsDir = File(androidContext().filesDir, "models"),
            // Where LiteRtRuntime writes the weight cache
            cacheDir = File(androidContext().cacheDir, "models"),
            dataStore = get(),
            health = get(),
            notices = get(),
            runner = get(),
            oldFiles = get(),
            moveSettings = settings::ensureRun,
            nanoReady = nano::isReady,
            runsLocalModels = androidDeviceSpecs(androidContext()).runsLocalModels,
        )
    }
    single { ModelChoiceMigration(get<LocalModels>()::restored) }
    single<UnusedModels> {
        UnusedModelFiles(
            dirs = listOf(File(androidContext().filesDir, "models"), File(androidContext().cacheDir, "models")),
            inUse = get<LocalModels>()::filesInUse,
            changes = get<LocalModels>().fileChanges,
        )
    }
    singleOf(::LocalEngine) { bind<SummaryEngine>() }
    single {
        ModelImporter(
            modelsDir = File(androidContext().filesDir, "models"),
            // Where LiteRtRuntime writes the weight cache
            cacheDir = File(androidContext().cacheDir, "models"),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            verify = { get<LocalModels>().check(AiModelId.Own, it, RunMode.Slow) },
            install = get<LocalModels>()::install,
            analytics = get(),
        )
    }
    single<ModelImports> { PlatformModelImports(get()) }
    single {
        ModelDownloader(
            http = HttpClient(OkHttp) { installModelDownloadTimeouts() },
            modelsDir = File(androidContext().filesDir, "models"),
            models = get(),
            health = get(),
        )
    }
    single<ModelDownloads> {
        WorkManagerModelDownloads(
            context = androidContext(),
            downloader = get(),
            dismissedDir = File(androidContext().filesDir, "models/${ModelDownloader.DOWNLOAD_DIR}"),
            runsLocalModels = androidDeviceSpecs(androidContext()).runsLocalModels,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
    }
    single<ModelPickerActions> {
        DefaultModelPickerActions(
            models = get(),
            health = get(),
            downloads = get(),
            imports = get(),
            settings = get(),
            engines = getAll(),
            device = androidDeviceSpecs(androidContext()),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
    }
    single<DailyOverviewScheduler> { WorkManagerDailyOverviewScheduler(get()) }
    single { WorkRunWatcher(WorkManager.getInstance(get<Context>()), get(), get()) }
    kmpWorkers()
    kmpWorkerDisplays()
    includes(jsExtensionLoaderModule)
}