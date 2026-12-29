package com.programmersbox.kmpuiviews

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.DataStoreSettings
import com.programmersbox.datastore.IosPaths
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.jsextensionloader.loadAtStartup
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.presentation.HomeNav
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.navigation.buildKmpGraph
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.SetupRepository
import com.programmersbox.kmpuiviews.telemetry.TelemetryController
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.IosAppLogo
import com.programmersbox.kmpuiviews.utils.OtakuLogger
import com.programmersbox.kmpuiviews.utils.deleteSavedRecommendations
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import com.programmersbox.telemetry.noOpTelemetryModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okio.ByteString.Companion.encodeUtf8
import org.jetbrains.compose.resources.DrawableResource
import org.koin.compose.koinInject
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.UIKit.UIViewController
import kotlin.experimental.and
import kotlin.experimental.or
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** What makes one app differ from the others when it starts. */
data class IosAppSetup(
    val appName: String,
    val isDebug: Boolean,
    /** The name of the list for saving items for later. Its id comes from this, so it has to match Android's. */
    val forLaterName: String,
    val logo: DrawableResource,
    /** Binds [PlatformGenericInfo] and what only this app has. */
    val appModule: Module,
)

/**
 * The iOS counterpart of KmpOtakuApp and desktopSetup. Create one when the app launches, on the main
 * thread, before asking for [viewController].
 */
class OtakuIosApp(private val setup: IosAppSetup) {
    // Setup that isn't needed for the first frame. Nothing here may block the main thread.
    // The handler is for what the repositories launch in it: an unhandled exception ends the process here.
    internal val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> e.printStackTrace() }
    )

    val koin: Koin

    init {
        DataStoreSettings { "${IosPaths.applicationSupport()}/$it" }
        OtakuLogger.shouldPrintLogs = setup.isDebug

        koin = startKoin {
            modules(
                kmpModule,
                buildKmpGraph(),
                noOpTelemetryModule(printToConsole = setup.isDebug),
                module {
                    single { AppConfig(setup.appName, BuildType.NoFirebase, setup.isDebug) }
                    single { IosAppLogo(setup.logo) }
                },
                setup.appModule,
            )
        }.koin

        val forLaterUuid = nameUuid(setup.forLaterName)
        AppConfig.forLaterUuid = forLaterUuid

        launchSetup { koin.get<AiSettingsMigration>().ensureRun() }
        launchSetup { deleteSavedRecommendations(koin.get()) }
        launchSetup { koin.get<ListRepository>().createList(CustomListItem(uuid = forLaterUuid, name = setup.forLaterName)) }
        launchSetup { koin.get<TelemetryController>().start(scope) }
        launchSetup { koin.get<SetupRepository>().setup(scope) }

        // Nothing asks for the bridge, so it is created here to start turning loaded scripts into sources.
        koin.get<JsExtensionSourceBridge>()
        launchSetup { loadExtensions() }
    }

    private fun launchSetup(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private suspend fun loadExtensions() {
        try {
            koin.get<JsExtensionImporter>().loadAtStartup(onFailure = { it.printStackTrace() }) {
                if (setup.isDebug) loadBundled("example_${koin.get<KmpGenericInfo>().sourceType}")
            }
        } finally {
            koin.get<SourceRepository>().markLoaded()
        }
    }

    /** The app's whole UI. Make it the window's root, or iOS won't ask it whether to hide the status bar. */
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    fun viewController(): UIViewController {
        lateinit var root: StatusBarViewController
        val content = ComposeUIViewController {
            val navigationActions = koinInject<NavigationActions>()
            val dataStoreHandling = koinInject<DataStoreHandling>()
            LaunchedEffect(Unit) {
                if (dataStoreHandling.hasGoneThroughOnboarding.getOrNull() == false) navigationActions.toOnboarding()
            }

            val changingSettingsRepository = koinInject<ChangingSettingsRepository>()
            LaunchedEffect(Unit) {
                changingSettingsRepository.showInsets.collect { root.setStatusBarHidden(!it) }
            }

            HomeNav(
                bottomBarAdditions = {},
                windowSize = calculateWindowSizeClass(),
                customPreferences = koinInject(),
            )
        }
        root = StatusBarViewController(content)
        return root
    }

    /** Lets a test start another app in the same process. */
    fun stop() {
        scope.cancel()
        stopKoin()
    }
}

/** Java's UUID.nameUUIDFromBytes: the MD5 of [name] with the version 3 and variant bits set. */
@OptIn(ExperimentalUuidApi::class)
internal fun nameUuid(name: String): String {
    val bytes = name.encodeUtf8().md5().toByteArray()
    bytes[6] = (bytes[6] and 0x0f) or 0x30
    bytes[8] = (bytes[8] and 0x3f) or 0x80.toByte()
    return Uuid.fromByteArray(bytes).toString()
}
