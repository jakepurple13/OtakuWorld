package com.programmersbox.kmpuiviews

import android.app.Application
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.StrictMode
import android.util.Log
import androidx.annotation.CallSuper
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composer
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.programmersbox.datastore.DataStoreSettings
import com.programmersbox.datastore.PlatformDataStoreHandling
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewScheduler
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.presentation.navigation.buildKmpGraph
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.AndroidLogger
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.kmpuiviews.utils.NotificationGroups
import com.programmersbox.kmpuiviews.utils.OtakuLogger
import com.programmersbox.kmpuiviews.utils.deleteSavedRecommendations
import com.programmersbox.kmpuiviews.utils.printLogs
import com.programmersbox.kmpuiviews.widget.notification.NotificationWidget
import com.programmersbox.kmpuiviews.workers.WorkRunWatcher
import com.programmersbox.supabaseintegration.repository.ActivityRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import org.koin.core.module.Module
import org.koin.dsl.module
import com.programmersbox.kmpuiviews.telemetry.TelemetryController
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import java.util.UUID

abstract class KmpOtakuApp : Application(), Configuration.Provider {
    @OptIn(ExperimentalComposeUiApi::class, ExperimentalComposeRuntimeApi::class, ExperimentalFoundationApi::class, ExperimentalCoroutinesApi::class)
    @CallSuper
    override fun onCreate() {
        super.onCreate()
        Composer.setDiagnosticStackTraceMode(if (isDebug) ComposeStackTraceMode.SourceInformation else ComposeStackTraceMode.None)

        //TODO: Create an abstract class for KMPOtakuApp that handles some of this stuff
        DataStoreSettings { filesDir.resolve(it).absolutePath }

        OtakuLogger.shouldPrintLogs = isDebug
        OtakuLogger.init(AndroidLogger())

        if (isDebug) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
        }

        NotificationChannels.setupNotificationChannels(this)
        NotificationGroups.setupNotificationGroups(this)

        koinSetup()

        get<TelemetryController>().start(GlobalScope)

        if (startsAi) GlobalScope.launch(Dispatchers.IO) {
            get<AiSettingsMigration>().ensureRun()
            get<LocalModels>().start()
            // Creating it deletes what an import left when it ended the app
            get<ModelImporter>()
        }
        GlobalScope.launch { deleteSavedRecommendations(get()) }

        get<WorkRunWatcher>().start(GlobalScope)

        GlobalScope.launch(Dispatchers.IO) { get<SourceLoader>().blockingLoad() }

        // Nothing asks for the bridge, so it is created here to start turning loaded scripts into sources.
        // Here and not in an activity, because WorkManager starts the process without one.
        get<JsExtensionSourceBridge>()
        GlobalScope.launch(Dispatchers.IO) {
            runCatching { get<JsExtensionImporter>().loadInstalled() }
                .onFailure { Log.e("KmpOtakuApp", "Failed to load the saved JS extensions", it) }
        }

        forLaterSetup()

        runCatching {
            val backgroundWorkHandler = get<BackgroundWorkHandler>()
            backgroundWorkHandler.setupPeriodicCheckers()
        }

        val dailyOverviewSettings = get<DailyOverviewSettings>()
        val dailyOverviewScheduler = get<DailyOverviewScheduler>()
        dailyOverviewSettings.prefs
            .distinctUntilChanged()
            .onEach { prefs -> runCatching { dailyOverviewScheduler.sync(prefs) } }
            .flowOn(Dispatchers.IO)
            .launchIn(GlobalScope)

        shortcutSetup()

        val activityRepository = get<ActivityRepository>()
        val localModelRunner = if (startsAi) get<LocalModelRunner>() else null

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                localModelRunner?.setBackground(false)
            }

            override fun onStop(owner: LifecycleOwner) {
                localModelRunner?.setBackground(true)
                GlobalScope.launch(Dispatchers.IO) { activityRepository.onActivityStop() }
            }
        })

        val platformDataStoreHandling = get<PlatformDataStoreHandling>()
        val itemDao = get<ItemDao>()

        GlobalScope.launch(Dispatchers.IO) {
            platformDataStoreHandling.hasWidget
                .asFlow()
                .distinctUntilChanged()
                // flatMapLatest so turning the widget off stops the count observer
                .flatMapLatest { if (it) itemDao.getTotalCountFlow() else emptyFlow() }
                .onEach { NotificationWidget().updateAll(this@KmpOtakuApp) }
                .launchIn(this)
        }
    }

    @CallSuper
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // TRIM_MEMORY_UI_HIDDEN only means the app left the screen, which onStop covers.
        // A running answer finishes first.
        if (level != TRIM_MEMORY_UI_HIDDEN && startsAi) GlobalScope.launch { get<LocalModelRunner>().unload() }
    }

    abstract val isDebug: Boolean

    abstract fun Module.models()

    @StringRes
    protected abstract fun getForLaterString(): Int

    private fun koinSetup() {
        startKoin {
            androidLogger(if (isDebug) Level.DEBUG else Level.INFO)
            androidContext(this@KmpOtakuApp)
            workManagerFactory()
            loadKoinModules(
                module {
                    includes(buildModules, kmpModule, navigationGraph)
                    models()
                }
            )
        }
    }

    private fun forLaterSetup() {
        GlobalScope.launch(Dispatchers.IO) {
            val forLaterName = getString(getForLaterString())
            val forLaterUUID = UUID.nameUUIDFromBytes(forLaterName.toByteArray())
                .toString()
                .also { AppConfig.forLaterUuid = it }

            runCatching {
                get<ListRepository>().createList(
                    CustomListItem(
                        uuid = forLaterUUID,
                        name = forLaterName,
                    )
                )
            }
                .onSuccess { printLogs { "For later list id: $it" } }
                .onFailure {
                    koinCrashReporter().recordException(it)
                    it.printStackTrace()
                }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setWorkerExecutionExceptionHandler { it.throwable.printStackTrace() }
            .build()

    abstract val buildModules: Module

    /** The screens this app registers. An app with its own UI overrides this. */
    protected open val navigationGraph: Module get() = buildKmpGraph()

    /** Whether to look for AI models at the start. False on a device that must not run any. Asked once Koin has started. */
    protected open val startsAi: Boolean get() = true

    protected open fun shortcuts(): List<ShortcutInfo> = emptyList()

    private fun shortcutSetup() {
        // Null on devices without launcher shortcuts, such as TVs
        val manager = getSystemService(ShortcutManager::class.java) ?: return
        if (manager.dynamicShortcuts.isEmpty()) {
            // Application restored. Need to re-publish dynamic shortcuts.
            if (manager.pinnedShortcuts.isNotEmpty()) {
                // Pinned shortcuts have been restored. Use
                // updateShortcuts() to make sure they contain
                // up-to-date information.
                manager.removeAllDynamicShortcuts()
            }
        }

        val shortcuts = mutableListOf<ShortcutInfo>()

        shortcuts.addAll(shortcuts())

        manager.dynamicShortcuts = shortcuts
    }
}