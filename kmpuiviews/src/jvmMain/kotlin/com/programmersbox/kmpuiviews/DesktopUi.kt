package com.programmersbox.kmpuiviews

import androidx.compose.foundation.layout.Box
import java.awt.Desktop
import java.util.logging.Logger
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import com.programmersbox.kmpuiviews.presentation.shortcuts.AppShortcut
import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutsDialogHost
import com.programmersbox.kmpuiviews.presentation.shortcuts.matches
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res as KmpRes
import otakuworld.kmpuiviews.generated.resources.qa_shortcuts_button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import dev.nucleusframework.window.tao.v2.WindowState
import dev.nucleusframework.window.tao.v2.rememberWindowState
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.DataStoreSettings
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.jsextensionloader.ExtensionDiscovery
import com.programmersbox.jsextensionloader.JSExtensionLoader
import com.programmersbox.jsextensionloader.JsExtensionRepository
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.di.kmpModule
import com.programmersbox.kmpuiviews.downloads.DownloadSidecarRoots
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import com.programmersbox.kmpuiviews.motion.AppQuitHandler
import com.programmersbox.kmpuiviews.motion.PendingQuitReply
import com.programmersbox.kmpuiviews.motion.QuitController
import com.programmersbox.kmpuiviews.motion.REDUCED_MOTION_REFRESH_MILLIS
import com.programmersbox.kmpuiviews.motion.QuitHost
import com.programmersbox.kmpuiviews.motion.QuitOverlay
import com.programmersbox.kmpuiviews.motion.WindowPicture
import com.programmersbox.kmpuiviews.motion.quitPlan
import com.programmersbox.kmpuiviews.motion.recordInto
import com.programmersbox.kmpuiviews.motion.refreshSystemReducesMotion
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.programmersbox.kmpuiviews.motion.DesktopMotionCatalog
import com.programmersbox.kmpuiviews.motion.MotionConditions
import com.programmersbox.kmpuiviews.motion.MotionHost
import com.programmersbox.kmpuiviews.motion.MotionPhase
import com.programmersbox.kmpuiviews.motion.MotionRun
import com.programmersbox.kmpuiviews.motion.MotionSettingsRoute
import com.programmersbox.kmpuiviews.motion.MotionSettingsScreen
import com.programmersbox.kmpuiviews.motion.OffMotion
import com.programmersbox.kmpuiviews.motion.OverlayPlatform
import com.programmersbox.kmpuiviews.motion.Play
import com.programmersbox.kmpuiviews.motion.launchMotion
import com.programmersbox.kmpuiviews.motion.resolve
import com.programmersbox.kmpuiviews.motion.skipMotionOnInput
import com.programmersbox.kmpuiviews.motion.systemReducesMotion
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.quickactions.OpenOrigin
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsController
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsTitleBarMenu
import com.programmersbox.kmpuiviews.presentation.quickactions.isMacOs
import com.programmersbox.kmpuiviews.presentation.quickactions.isQuickActionsShortcut
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandlerImpl
import com.programmersbox.kmpuiviews.repository.JsExtensionSourceBridge
import com.programmersbox.kmpuiviews.repository.SetupRepository
import com.programmersbox.kmpuiviews.theme.OtakuMaterialTheme
import com.programmersbox.kmpuiviews.updates.DataStoreUpdatePrefs
import com.programmersbox.kmpuiviews.updates.BackgroundReadyBanner
import com.programmersbox.kmpuiviews.updates.DesktopUpdater
import com.programmersbox.kmpuiviews.updates.JustUpdatedSnackbar
import com.programmersbox.kmpuiviews.updates.NucleusUpdaterEngine
import com.programmersbox.kmpuiviews.updates.UpdateLaunchDialog
import com.programmersbox.kmpuiviews.updates.UpdatePrefs
import com.programmersbox.kmpuiviews.updates.UpdaterEngine
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import androidx.compose.runtime.collectAsState
import com.programmersbox.kmpuiviews.utils.KmpLocalCompositionSetup
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.tabs.ConfirmQuitDialog
import com.programmersbox.kmpuiviews.tabs.DesktopAppOnce
import com.programmersbox.kmpuiviews.tabs.OtakuTabWindows
import com.programmersbox.kmpuiviews.tabs.TabWorkspaceBridge
import com.programmersbox.kmpuiviews.tabs.autosave
import com.programmersbox.kmpuiviews.tabs.QuitFlow
import com.programmersbox.kmpuiviews.tabs.QuitSource
import com.programmersbox.kmpuiviews.tabs.WindowId
import com.programmersbox.kmpuiviews.tabs.restoredLayout
import com.programmersbox.kmpuiviews.tabs.SystemQuitWindow
import com.programmersbox.kmpuiviews.tabs.WindowLayoutChanges
import dev.nucleusframework.window.tao.TabLayoutSnapshot
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.unit.DpRect
import java.util.concurrent.atomic.AtomicReference
import com.programmersbox.kmpuiviews.tabs.toSession
import dev.nucleusframework.application.NucleusWindow
import dev.nucleusframework.window.tao.rememberTabWorkspace
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.tabs.tabCount
import com.programmersbox.kmpuiviews.tabs.tabsConfirmQuitPref
import com.programmersbox.kmpuiviews.tabs.TabsSettingsPage
import com.programmersbox.kmpuiviews.tabs.NewTabPage
import com.programmersbox.kmpuiviews.tabs.NewTabRoute
import com.programmersbox.kmpuiviews.tabs.TabsSettingsRoute
import com.programmersbox.kmpuiviews.tabs.TabsController
import com.programmersbox.kmpuiviews.tabs.TabSessionStore
import com.programmersbox.kmpuiviews.tabs.desktopTabsModule
import com.programmersbox.kmpuiviews.utils.bindsPlatformGenericInfo
import com.programmersbox.supabaseintegration.Res
import com.programmersbox.supabaseintegration.supabase_logo_icon
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.LocalNucleusApplicationScope
import dev.nucleusframework.application.LocalNucleusWindow
import dev.nucleusframework.application.NucleusApplicationScope
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.tray.Tray
import dev.nucleusframework.window.NucleusDecoratedWindowTheme
import dev.nucleusframework.window.TitleBarLayoutPolicy
import dev.nucleusframework.window.TitleBarScope
import dev.nucleusframework.window.material.MaterialTitleBar
import dev.nucleusframework.window.material.rememberMaterialTitleBarStyle
import dev.nucleusframework.window.material.rememberMaterialWindowStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.programmersbox.kmpuiviews.tabs.PendingWrites
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import org.koin.compose.KoinApplication
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.koin.core.KoinApplication
import org.koin.core.definition.KoinDefinition
import org.koin.core.logger.Level
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.scope.Scope
import org.koin.dsl.koinConfiguration
import org.koin.dsl.navigation3.navigation
import org.koin.dsl.module
import com.programmersbox.telemetry.noOpTelemetryModule
import com.programmersbox.kmpuiviews.telemetry.TelemetryController
import java.io.File
import kotlin.system.exitProcess

private class DesktopViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

private val quitLog: Logger = Logger.getLogger("com.programmersbox.kmpuiviews.Quit")

/** Brings the whole app to the foreground where the OS allows it (macOS); elsewhere does nothing. */
private fun requestAppForeground() {
    runCatching {
        if (!Desktop.isDesktopSupported()) return
        val desktop = Desktop.getDesktop()
        if (desktop.isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) desktop.requestForeground(true)
    }
}

fun desktopSetup(
    args: Array<String>,
    name: String,
    appDirs: AppDirs,
    appConfig: Scope.() -> AppConfig,
    jvmAppLogo: Scope.() -> JvmAppLogo,
    genericInfo: Module.() -> KoinDefinition<PlatformGenericInfo>,
    moduleBlock: Module.() -> Unit,
) {
    DataStoreSettings { File(appDirs.getUserDataDir(), it).absolutePath }

    if (BackgroundWorkHandlerImpl.setupSyncCheckers(args)) return
    NativeSplash.start()
    val desktopViewModelStoreOwner = DesktopViewModelStoreOwner()
    val quitReply = PendingQuitReply()
    // nucleusApplication() returns only after the composition is disposed (exitProcessOnExit = false), so every
    // onDispose teardown has run before the held OS quit is answered (answering it exits the JVM on macOS).
    quitReply.releaseAfter {
        nucleusApplication(args, enableSingleInstance = false, exitProcessOnExit = false) {
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides desktopViewModelStoreOwner
            ) {
                BaseDesktopUi(
                    title = name,
                    quitReply = quitReply,
                    moduleBlock = {
                        modules(
                            module {
                                single { appConfig() }
                                single<UpdatePrefs> { DataStoreUpdatePrefs(get()) }
                                single<UpdaterEngine> { NucleusUpdaterEngine(channel = name.lowercase()) }
                                single { DesktopUpdater(get(), get(), CoroutineScope(Dispatchers.IO + SupervisorJob())) }
                                single { jvmAppLogo() }
                                navigation<MotionSettingsRoute> { MotionSettingsScreen() }
                                navigation<TabsSettingsRoute> { TabsSettingsPage() }
                                navigation<NewTabRoute> { NewTabPage() }
                                genericInfo(this).bindsPlatformGenericInfo()
                                moduleBlock()
                            }
                        )
                    }
                )
            }
        }
        // Dispose has queued the Notes panel's last write and the tab session's last save; give them a moment before
        // the quit is answered
        runBlocking { withTimeoutOrNull(1_000) { PendingWrites.App.awaitAll() } }
    }
    exitProcess(0)
}

fun baseDesktopSetup(
    args: Array<String>,
    name: String,
    appDirs: AppDirs,
    appConfig: Scope.() -> AppConfig,
    jvmAppLogo: Scope.() -> JvmAppLogo = { JvmAppLogo(Res.drawable.supabase_logo_icon) },
    genericInfo: Module.() -> KoinDefinition<PlatformGenericInfo>,
    moduleBlock: Module.() -> Unit,
    content: @Composable () -> Unit,
) {
    DataStoreSettings { File(appDirs.getUserDataDir(), it).absolutePath }

    if (BackgroundWorkHandlerImpl.setupSyncCheckers(args)) return
    val desktopViewModelStoreOwner = DesktopViewModelStoreOwner()
    nucleusApplication(args, enableSingleInstance = false) {
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides desktopViewModelStoreOwner
        ) {
            InternalBaseDesktopUi(
                title = name,
                moduleBlock = {
                    modules(
                        module {
                            single { appConfig() }
                            single { jvmAppLogo() }
                            genericInfo(this).bindsPlatformGenericInfo()
                            moduleBlock()
                        }
                    )
                },
                tray = {},
                exitApplication = ::exitApplication,
                content = content,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun NucleusApplicationScope.BaseDesktopUi(
    title: String,
    quitReply: PendingQuitReply,
    moduleBlock: KoinApplication.() -> Unit,
) {
    InternalDesktopUi(
        tray = { Tray(icon = painterLogo(), tooltip = title, menuContent = null) },
        exitApplication = ::exitApplication,
        quitReply = quitReply,
        moduleBlock = moduleBlock
    )
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
private fun NucleusApplicationScope.InternalDesktopUi(
    tray: @Composable () -> Unit,
    exitApplication: () -> Unit,
    // Held OS quit; the caller answers it with PendingQuitReply.releaseAfter once the app loop has ended.
    quitReply: PendingQuitReply,
    moduleBlock: KoinApplication.() -> Unit,
) {
    KoinApplication(
        configuration = koinConfiguration(
            declaration = {
                printLogger(Level.DEBUG)
                modules(
                    module {
                        includes(kmpModule, noOpTelemetryModule(printToConsole = true), desktopTabsModule)

                        singleOf(::DataStoreHandling)
                        single {
                            NewSettingsHandling(
                                createProtobuf(
                                    serializer = SettingsSerializer(),
                                    fileName = File(
                                        System.getProperty("user.home"),
                                        "Settings.preferences_pb"
                                    ).absolutePath,
                                ),
                            )
                        }
                    }
                )
                moduleBlock()
            }
        ),
        content = {
            val navigationActions = koinInject<NavigationActions>()
            val dataStoreHandling = koinInject<DataStoreHandling>()
            LaunchedEffect(Unit) {
                if (dataStoreHandling.hasGoneThroughOnboarding.getOrNull() == false) {
                    navigationActions.toOnboarding()
                }
            }

            val sourceLoader = koinInject<SourceLoader>()
            val sourceRepository = koinInject<SourceRepository>()
            val setupRepository = koinInject<SetupRepository>()
            val extensionWatcher = koinInject<ExtensionWatcher>()
            val telemetryController = koinInject<TelemetryController>()
            LaunchedEffect(Unit) {
                setupRepository.setup(this)
                telemetryController.start(this)
                val exampleService = ExampleService.getSourceInformation()
                extensionWatcher
                    .observeExtensionsDir()
                    .onEach {
                        sourceLoader.blockingLoad()
                        sourceRepository.addSource(exampleService)
                    }
                    .launchIn(this)
            }

            val jsExtensionLoader = koinInject<JSExtensionLoader>()
            val jsExtensionRepository = koinInject<JsExtensionRepository>()
            val jsExtensionDiscovery = koinInject<ExtensionDiscovery>()
            val jsExtensionSourceBridge = koinInject<JsExtensionSourceBridge>()
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    jsExtensionDiscovery.scanBundledResources().forEach { source ->
                        val extension = jsExtensionLoader.load(source.scriptText, source.fileName, source.companionManifestJson)
                        jsExtensionRepository.register(extension)
                    }
                }
            }

            val backgroundWorkHandler = koinInject<BackgroundWorkHandler>()
            LaunchedEffect(Unit) {
                backgroundWorkHandler.setupPeriodicCheckers()
            }

            // Clears download sidecars whose files are gone, once the window has had time to settle
            val sidecarKoin = getKoin()
            val sidecarRoots = remember { sidecarKoin.getOrNull<DownloadSidecarRoots>() }
            LaunchedEffect(Unit) {
                if (sidecarRoots == null) return@LaunchedEffect
                withContext(Dispatchers.IO) {
                    delay(5_000)
                    runCatching { DownloadSidecars.sweep(sidecarRoots.roots().map(::File)) }
                        .onFailure { it.printStackTrace() }
                }
            }

            // Created at Koin start, which also restored the last session's tabs.
            val tabsController = koinInject<TabsController>()
            val workspace = rememberTabWorkspace(captureThumbnails = true)
            val bridge = remember(tabsController, workspace) {
                TabWorkspaceBridge(tabsController, workspace).also { bridge ->
                    // Before any tab is declared: every restored window opens where it was.
                    workspace.restore(restoredLayout(tabsController, bridge::groupIdFor))
                }
            }
            // Setup and sync, once per app however many windows are open.
            DesktopAppOnce()
            val sessionStore = koinInject<TabSessionStore>()
            // Where the windows were just before they left composition: taken by the effect after OtakuTabWindows.
            val lastLayout = remember { AtomicReference<TabLayoutSnapshot?>(null) }
            // Every window move or resize, so a moved window is saved without waiting for a tab change or the quit.
            val layoutChanges = remember { WindowLayoutChanges() }
            LaunchedEffect(tabsController, sessionStore) {
                sessionStore.autosave(
                    tabsController,
                    layout = { workspace.snapshot() },
                    groupOf = bridge::groupIdFor,
                    layoutChanges = layoutChanges,
                )
            }
            DisposableEffect(tabsController, sessionStore) {
                // The last window's close and ⌘Q both end the composition; the caller waits for this queue before
                // exiting. Every window is still in the controller here: the one full save of the quit.
                onDispose {
                    val layout = lastLayout.get() ?: workspace.snapshot()
                    val session = tabsController.toSession(sessionStore::encode, layout, bridge::groupIdFor)
                    PendingWrites.App.launch { sessionStore.write(session) }
                }
            }
            // Each open window's handle, for the quit motion's geometry. A closed window leaves it.
            val nucleusWindows = remember { mutableStateMapOf<WindowId, NucleusWindow>() }
            // Where the quitting window is on screen, read when the quit starts, for QuitOverlay.
            var quitBounds by remember { mutableStateOf<DpRect?>(null) }
            // The launch motion plays in the window that is focused first.
            val launchWindow = remember { tabsController.focusedWindow }
            val settings = koinInject<MangaDesktopSettings>()
            val koin = getKoin()
            val catalog = remember { koin.getOrNull<DesktopMotionCatalog>() }
            val launchRun = remember {
                val key = runBlocking { settings.launchAnimation.get() }
                val chosen = catalog?.resolve(MotionPhase.Launch, key) ?: OffMotion
                MotionRun(
                    launchMotion(
                        chosen,
                        // Off never reads the system setting (it runs a process); otherwise this first read blocks once.
                        MotionConditions(chosen !== OffMotion && systemReducesMotion(), platform = OverlayPlatform.current()),
                    )
                )
            }
            // Keeps systemReducesMotion()'s cache fresh off the UI thread, so the quit read never runs a process.
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    while (true) {
                        refreshSystemReducesMotion()
                        delay(REDUCED_MOTION_REFRESH_MILLIS)
                    }
                }
            }
            val picture = remember { WindowPicture() }
            var contentHeight by remember { mutableStateOf(Dp.Unspecified) }
            var contentColors by remember { mutableStateOf<ColorScheme?>(null) }
            // "Ask before quitting with several tabs open": window close and ⌘Q both come through here.
            // Plain collectAsState: this runs outside the Window, where there is no LocalLifecycleOwner.
            val confirmQuit = remember { tabsConfirmQuitPref.asFlow() }.collectAsState(true)
            val appScope = this@InternalDesktopUi
            val (quitController, quitFlow) = remember {
                lateinit var flow: QuitFlow
                val quit = QuitController(
                    plan = {
                        // The window focused when the quit started; the motion stays there.
                        val window = nucleusWindows[flow.motionWindow]
                        val bounds = window?.boundsOnScreen()?.let {
                            DpRect(it.x.dp, it.y.dp, (it.x + it.width).dp, (it.y + it.height).dp)
                        }
                        quitBounds = bounds
                        val key = runBlocking { settings.quitAnimation.get() }
                        val chosen = catalog?.resolve(MotionPhase.Quit, key) ?: OffMotion
                        val plan = quitPlan(
                            chosen,
                            MotionConditions(
                                chosen !== OffMotion && systemReducesMotion(),
                                fullscreen = window?.isFullscreen == true,
                                minimized = window?.isMinimized == true,
                                platform = OverlayPlatform.current(),
                            ),
                        )
                        // The overlay needs the window's real position.
                        if (bounds != null) plan else {
                            println("Quit motion: window position unknown, playing in-window")
                            plan.copy(host = QuitHost.InWindow)
                        }
                    },
                    launch = { launchRun },
                    // The held OS quit is answered by the caller after the app loop ends, never here: answering exits the
                    // JVM, and exitApplication() only schedules the disposal.
                    exit = exitApplication,
                )
                flow = QuitFlow(
                    controller = tabsController,
                    quit = quit,
                    confirmEnabled = { confirmQuit.value },
                    isQuitting = { appScope.isQuitting },
                    // An OS quit (⌘Q, Dock) waits for an answer; without one macOS refuses later quits.
                    onCancel = quitReply::cancel,
                    // Permanent: tells a real quit request apart from the process being killed (which logs nothing).
                    log = quitLog::info,
                )
                quit to flow
            }
            // A request arriving after exit is a no-op; its held answer is still sent once the app loop ends.
            AppQuitHandler(quitReply) { quitFlow.requestQuit(QuitSource.OsQuit) }
            // How ⌘Q, Dock Quit and logout reach the quit flow under Tao: see SystemQuitWindow.
            SystemQuitWindow(onSystemQuit = quitFlow::onSystemQuit)
            val quitInWindow = (quitController.state as? QuitController.State.Playing)
                ?.takeIf { it.plan.host == QuitHost.InWindow }
                ?.run
            val updater = koinInject<DesktopUpdater>()
            LaunchedEffect(Unit) { updater.checkOnLaunch() }
            LaunchedEffect(Unit) { updater.startBackgroundChecks() }
            val showUpdateDialog by updater.showLaunchDialog.collectAsState()

            // Gone once quitting: the app's exit closes every window.
            if (quitController.state != QuitController.State.Exited) {
                OtakuTabWindows(
                    bridge = bridge,
                    appColors = contentColors,
                    // No window left.
                    onLastWindowClosed = { quitFlow.requestQuit(QuitSource.WindowClose) },
                    // Closing a window closes its tabs; the last one's close quits; an OS quit asking each window is
                    // one quit for all of them.
                    onWindowCloseRequest = quitFlow::onWindowCloseRequest,
                    onAppColors = { contentColors = it },
                    onAnyKey = { launchRun.skip() },
                ) { window, body ->
                    val focused = tabsController.focusedWindow == window.id
                    val nucleusWindow = LocalNucleusWindow.current
                    DisposableEffect(window.id, nucleusWindow) {
                        nucleusWindows[window.id] = nucleusWindow
                        onDispose { if (nucleusWindows[window.id] === nucleusWindow) nucleusWindows.remove(window.id) }
                    }
                    val taoWindow = nucleusWindow.unsafe.taoWindow
                    LaunchedEffect(taoWindow) {
                        // Multi-cast listeners with no public removal: they go with the window.
                        taoWindow?.onMoved { _, _ -> layoutChanges.changed() }
                        taoWindow?.onResized { _, _ -> layoutChanges.changed() }
                    }
                    // Every window hides while the quit overlay plays over the quitting one.
                    LaunchedEffect(quitController.hideMainWindow) {
                        if (quitController.hideMainWindow) nucleusWindow.hide()
                    }
                    // The window the quit motion plays in (the focused one until a quit starts), and so the one recorded.
                    val quitsHere = quitFlow.motionWindow == window.id
                    if (focused && quitFlow.asking) {
                        // The dialog lives in the focused window: un-minimize it and bring it forward, so ⌘Q with the
                        // window minimized or behind others never waits on a hidden prompt.
                        LaunchedEffect(quitFlow.askAgain) {
                            // A Dock quit leaves the app in the background on macOS, where toFront() alone can't activate it.
                            requestAppForeground()
                            nucleusWindow.setMinimized(false)
                            nucleusWindow.toFront()
                            nucleusWindow.requestFocus()
                        }
                        ConfirmQuitDialog(
                            tabCount = tabsController.tabCount,
                            onQuit = { dontAskAgain ->
                                // On the queue quit waits for, so exiting at once can't drop it.
                                if (dontAskAgain) PendingWrites.App.launch { tabsConfirmQuitPref.set(false) }
                                quitFlow.confirm()
                            },
                            onCancel = quitFlow::cancel,
                        )
                    }
                    val launchHere = window.id == launchWindow
                    if (launchHere) launchRun.Play()
                    val quitHere = quitInWindow?.takeIf { quitsHere }
                    quitHere?.Play(onEnd = quitController::finished)
                    val activeRun = quitHere ?: launchRun.takeIf { launchHere }
                    MotionHost(
                        motion = if (activeRun == null || activeRun.finished) OffMotion else activeRun.motion,
                        time = { activeRun?.timeMillis ?: 0 },
                        modifier = Modifier.fillMaxSize().skipMotionOnInput(launchRun),
                    ) {
                        val density = LocalDensity.current
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (quitsHere) Modifier.recordInto(picture) else Modifier)
                                .onSizeChanged { if (quitsHere) contentHeight = with(density) { it.height.toDp() } }
                        ) {
                            body()
                            if (focused) {
                                // The update dialog opens in the focused window, brought forward.
                                LaunchedEffect(showUpdateDialog) {
                                    if (showUpdateDialog) {
                                        nucleusWindow.setMinimized(false)
                                        nucleusWindow.toFront()
                                        nucleusWindow.requestFocus()
                                    }
                                }
                                UpdateLaunchDialog(updater)
                                BackgroundReadyBanner(updater)
                                JustUpdatedSnackbar(updater)
                            }
                        }
                    }
                }
                // Disposed before the windows above (effects leave in reverse order), while every window is still
                // where the user put it: the layout the quit's save writes.
                DisposableEffect(workspace) { onDispose { lastLayout.set(workspace.snapshot()) } }
            }

            val chromeColors = contentColors ?: MaterialTheme.colorScheme
            QuitOverlay(
                controller = quitController,
                picture = picture,
                bounds = quitBounds,
                contentHeight = { contentHeight },
                titleBarColor = rememberMaterialTitleBarStyle(chromeColors).colors.background,
                surfaceColor = chromeColors.surface,
            )

            // Tray must come after Window: the Skiko graphics implementation is registered
            // when the window's ComposeContainer is created, and Tray converts its icon
            // painter to an AWT image as soon as it enters composition.
            tray()
        }
    )
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun InternalBaseDesktopUi(
    title: String,
    tray: @Composable () -> Unit,
    exitApplication: () -> Unit,
    moduleBlock: KoinApplication.() -> Unit,
    content: @Composable () -> Unit,
) {
    KoinApplication(
        configuration = koinConfiguration(
            declaration = {
                printLogger(Level.DEBUG)
                modules(
                    module {
                        includes(kmpModule, noOpTelemetryModule(printToConsole = true), desktopTabsModule)

                        singleOf(::DataStoreHandling)
                        single {
                            NewSettingsHandling(
                                createProtobuf(
                                    serializer = SettingsSerializer(),
                                    fileName = File(
                                        System.getProperty("user.home"),
                                        "Settings.preferences_pb"
                                    ).absolutePath,
                                ),
                            )
                        }
                    }
                )
                moduleBlock()
            }
        ),
        content = {
            OtakuDecoratedWindow(
                title = title,
                onCloseRequest = exitApplication,
                content = content,
            )

            // Tray must come after Window: the Skiko graphics implementation is registered
            // when the window's ComposeContainer is created, and Tray converts its icon
            // painter to an AWT image as soon as it enters composition.
            tray()
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShortcutsTitleBarButton(onClick: () -> Unit) {
    val description = stringResource(KmpRes.string.qa_shortcuts_button)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            Icon(Icons.Default.Keyboard, contentDescription = description)
        }
    }
}

@Composable
fun BaseWindow(
    title: String,
    exitApplication: () -> Unit,
    content: @Composable () -> Unit,
) {
    OtakuDecoratedWindow(
        title = title,
        onCloseRequest = exitApplication,
        content = content,
    )
}

/**
 * Native-decorated window (Nucleus JNI backend): real OS window controls, drag, snap and resize,
 * with the title bar colored from the app's Material theme.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun OtakuDecoratedWindow(
    title: String,
    onCloseRequest: () -> Unit,
    state: WindowState = rememberWindowState(),
    visible: Boolean = true,
    showQuickActions: Boolean = false,
    /** Whether this window shows the shortcuts dialog. With several windows, only the focused one does. */
    hostsOverlays: Boolean = showQuickActions,
    /** Replaces the centered title, filling the space between the start and end items. */
    titleBarContent: (@Composable TitleBarScope.() -> Unit)? = null,
    /** Runs after the window's own shortcut handlers; return true to consume the event. */
    onKeyEvent: ((KeyEvent) -> Boolean)? = null,
    /** Drawn over the title bar and the content, outside the content surface's clip. */
    overlay: (@Composable () -> Unit)? = null,
    onAnyKey: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val quickActionsController = if (showQuickActions) koinInject<QuickActionsController>() else null
    val navigationActions = if (showQuickActions) koinInject<NavigationActions>() else null

    // The window chrome reads its styles outside the window's content, where the app theme isn't
    // composed yet (and isSystemInDarkTheme() isn't resolvable). The content publishes its color
    // scheme back up here so the border and resize background follow the app theme.
    var appColorScheme by remember { mutableStateOf<ColorScheme?>(null) }
    val chromeColorScheme = appColorScheme ?: MaterialTheme.colorScheme

    NucleusDecoratedWindowTheme(
        isDark = chromeColorScheme.background.luminance() < 0.5f,
        windowStyle = rememberMaterialWindowStyle(chromeColorScheme),
        titleBarStyle = rememberMaterialTitleBarStyle(chromeColorScheme),
    ) {
        LocalNucleusApplicationScope.current.DecoratedWindow(
            onCloseRequest = onCloseRequest,
            state = state,
            visible = visible,
            title = title,
            onPreviewKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown) onAnyKey()
                (quickActionsController != null && handleWindowShortcut(event, quickActionsController, navigationActions)) ||
                    onKeyEvent?.invoke(event) == true
            },
        ) {
            KmpLocalCompositionSetup {
                OtakuMaterialTheme(
                    settingsHandling = koinInject(),
                ) {
                    val colorScheme = MaterialTheme.colorScheme
                    SideEffect { appColorScheme = colorScheme }

                    // Title bar must be a direct child of the window's layout (it is placed by layoutId).
                    MaterialTitleBar(
                        style = rememberMaterialTitleBarStyle(colorScheme),
                        layoutPolicy = if (titleBarContent != null) TitleBarLayoutPolicy.FillCenter else TitleBarLayoutPolicy.Default,
                    ) {
                        if (showQuickActions && quickActionsController != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.align(Alignment.Start),
                            ) {
                                QuickActionsTitleBarMenu()
                                ShortcutsTitleBarButton(onClick = quickActionsController::openShortcuts)
                            }
                        }
                        if (titleBarContent != null) {
                            titleBarContent()
                        } else {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }

                    // One child for the window's layout: the Surface clips to its bounds, the overlay does not.
                    Box(modifier = Modifier.fillMaxSize()) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            CompositionLocalProvider(
                                LocalNavHostPadding provides PaddingValues()
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    content()
                                    if (hostsOverlays && quickActionsController != null) {
                                        ShortcutsDialogHost(quickActionsController)
                                    }
                                }
                            }
                        }
                        overlay?.invoke()
                    }
                }
            }
        }
    }
}

/** The app-wide window shortcuts: quick actions, global search, the shortcuts list, and Escape closing either. */
internal fun handleWindowShortcut(
    event: KeyEvent,
    quickActionsController: QuickActionsController,
    navigationActions: NavigationActions?,
): Boolean = when {
    isQuickActionsShortcut(event, isMac = isMacOs) -> {
        quickActionsController.toggle(OpenOrigin.Keyboard)
        true
    }

    AppShortcut.GlobalSearch.matches(event, isMac = isMacOs) -> {
        quickActionsController.closeAll()
        navigationActions?.globalSearch()
        true
    }

    AppShortcut.ShortcutsList.matches(event, isMac = isMacOs) -> {
        quickActionsController.openShortcuts()
        true
    }

    event.type == KeyEventType.KeyDown &&
            event.key == Key.Escape &&
            quickActionsController.shortcutsOpen.value -> {
        quickActionsController.closeShortcuts()
        true
    }

    event.type == KeyEventType.KeyDown &&
            event.key == Key.Escape &&
            quickActionsController.open.value != null -> {
        quickActionsController.close()
        true
    }

    else -> false
}
