package com.programmersbox.kmpuiviews.tabs

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.ShortcutsTitleBarButton
import com.programmersbox.kmpuiviews.handleWindowShortcut
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsController
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsTitleBarMenu
import com.programmersbox.kmpuiviews.presentation.quickactions.isMacOs
import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutsDialogHost
import com.programmersbox.kmpuiviews.presentation.tabs.LocalSearchFocusRequest
import com.programmersbox.kmpuiviews.presentation.tabs.LocalTabActions
import com.programmersbox.kmpuiviews.theme.OtakuMaterialTheme
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.KmpLocalCompositionSetup
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import dev.nucleusframework.application.LocalNucleusWindow
import dev.nucleusframework.application.NucleusApplicationScope
import dev.nucleusframework.application.NucleusDecoratedWindowScope
import dev.nucleusframework.application.Tab
import dev.nucleusframework.application.TabWindows
import dev.nucleusframework.window.ExperimentalNucleusApi
import dev.nucleusframework.window.NucleusDecoratedWindowTheme
import dev.nucleusframework.window.TitleBarLayoutPolicy
import dev.nucleusframework.window.material.MaterialTitleBar
import dev.nucleusframework.window.material.rememberMaterialTitleBarStyle
import dev.nucleusframework.window.material.rememberMaterialWindowStyle
import dev.nucleusframework.window.styling.LocalTitleBarStyle
import dev.nucleusframework.window.tao.TabEntry
import dev.nucleusframework.window.tao.TabHoverPreview
import dev.nucleusframework.window.tao.TabHoverPreviewCard
import dev.nucleusframework.window.tao.TabStrip
import dev.nucleusframework.window.tao.TabWindowGroup
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.tabs_home
import otakuworld.kmpuiviews.generated.resources.tabs_new_tab

/**
 * Every desktop window, drawn by Nucleus [TabWindows]: one window per workspace group, the stock tab strip in its
 * title bar, and the selected tab's page under the window's own chrome ([WindowBody]).
 *
 * Browser-style: no window is the main one, and every window has its own pinned Home. Every controller tab is declared
 * here once, at application scope, in one flat keyed loop, so a moved tab keeps its declaration and its state. Only the
 * selected tab of a window is composed; a tab playing video keeps playing through its ViewModel store and the mini
 * player.
 *
 * @param appColors the app theme read back from a window, for the window chrome Nucleus draws outside the content.
 * @param onAppColors receives each window's theme, so the caller can pass it back as [appColors].
 * @param onLastWindowClosed called when the last window's close is asked for, or no window is left.
 * @param onWindowCloseRequest a window's close: its title-bar close, ⌘⇧W, or × on a lone Home. The app's quit rules
 *   go here ([QuitFlow.onWindowCloseRequest]).
 * @param onAnyKey called on every key press in any window (the launch motion skips on it).
 * @param windowBody wraps each window's body, for what the caller draws per window (motion, dialogs).
 */
@OptIn(ExperimentalNucleusApi::class)
@Composable
fun NucleusApplicationScope.OtakuTabWindows(
    bridge: TabWorkspaceBridge,
    appColors: ColorScheme?,
    onLastWindowClosed: () -> Unit,
    onWindowCloseRequest: (WindowId) -> Unit = { id ->
        if (bridge.controller.windows.size > 1) bridge.controller.closeWindow(id) else onLastWindowClosed()
    },
    onAppColors: (ColorScheme) -> Unit = {},
    onAnyKey: () -> Unit = {},
    keys: TabKeys = koinInject(),
    genericInfo: KmpGenericInfo = koinInject(),
    windowBody: @Composable (window: BrowserWindowState, body: @Composable () -> Unit) -> Unit = { _, body -> body() },
) {
    val controller = bridge.controller
    val workspace = bridge.workspace
    val closeRequest by rememberUpdatedState(onWindowCloseRequest)
    DisposableEffect(bridge) {
        bridge.onWindowCloseRequest = { closeRequest(it) }
        controller.onWindowCloseRequest = { closeRequest(it) }
        onDispose {
            bridge.onWindowCloseRequest = { controller.closeWindow(it) }
            controller.onWindowCloseRequest = { if (controller.windows.size > 1) controller.closeWindow(it) }
        }
    }

    // Workspace to controller after every drag, close or selection in a strip; controller to workspace after every
    // controller change. The bridge pushes pending controller changes before it mirrors the workspace.
    LaunchedEffect(bridge) {
        snapshotFlow {
            workspace.groups.map { group -> Triple(group.id, group.ids, group.selectedId) } to workspace.tabs.map { it.id }
        }.collect { bridge.onWorkspaceChanged() }
    }
    LaunchedEffect(bridge) {
        snapshotFlow { controller.windows.map { window -> Triple(window.id, window.tabs.map { it.id }, window.activeId.value) } }
            .collect { bridge.pushToWorkspace() }
    }

    // One holder for every window: a tab's saved UI state follows it into another window.
    val stateHolder = rememberSaveableStateHolder()
    LaunchedEffect(controller) {
        controller.events.collect { event ->
            when (event) {
                is TabEvent.Closed -> stateHolder.removeState(event.tab.v)
                // A sleeping tab forgets its saved UI state.
                is TabEvent.Slept -> stateHolder.removeState(event.tab.v)
                else -> Unit
            }
        }
    }

    val customPreferences = remember { ComposeSettingsDsl().apply(genericInfo.composeCustomPreferences()) }
    val home = stringResource(Res.string.tabs_home)
    val style = rememberTabIconStyle(keys)

    val chromeColors = appColors ?: MaterialTheme.colorScheme
    NucleusDecoratedWindowTheme(
        isDark = chromeColors.background.luminance() < 0.5f,
        windowStyle = rememberMaterialWindowStyle(chromeColors),
        titleBarStyle = rememberMaterialTitleBarStyle(chromeColors),
    ) {
        TabWindows(
            workspace = workspace,
            strip = {
                val window = bridge.windowFor(group)
                fun tabOf(entry: TabEntry) = window?.tabs?.firstOrNull { it.id.key() == entry.id }
                TabStrip(
                    hoverPreview = TabHoverPreview {
                        val subtitle = tabOf(tab)?.let { tabSubtitle(it, keys) }
                        TabHoverPreviewCard(subtitle = subtitle?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } })
                    },
                    tabLeading = { entry ->
                        tabOf(entry)?.let { TabIcon(it, keys.labelOf(it.current), style, controller.motion) }
                    },
                    tabTrailing = { entry -> tabOf(entry)?.let { TabPlayingIndicator(it) } },
                    trailing = {
                        IconButton(
                            onClick = {
                                window?.let { controller.open(NewTabRoute, TabOpenMode.Foreground, it.activeId.value) }
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.Add, stringResource(Res.string.tabs_new_tab), Modifier.size(16.dp))
                        }
                    },
                )
            },
            titleBar = { strip ->
                val window = browserWindow(bridge)
                WindowTitleBar(showStrip = window?.chromeVisible == true, title = window?.let { titleOf(it, keys, home) }.orEmpty(), strip = strip)
            },
            windowWrapper = { inner ->
                WindowShell(bridge, onAppColors, onAnyKey, closeRequest = { closeRequest(it) }, content = inner)
            },
            windowBodyWrapper = { body ->
                BoundWindowBody(browserWindow(bridge), body) { window, tabBody ->
                    windowBody(window) { WindowBody(window, controller, tabBody) }
                }
            },
            // Only when no window is left: a lone Home's close already asked through onWindowCloseRequest.
            onLastWindowClosed = { if (controller.windows.isEmpty()) onLastWindowClosed() },
        )
    }

    // Every controller tab, once, in one flat loop: nested per window, a moved tab would lose its declaration.
    controller.windows.flatMap { window -> window.tabs.map { window.id to it } }.forEach { (window, tab) ->
        key(tab.id.v, bridge.declaration(tab.id)) {
            Tab(
                workspace = workspace,
                id = tab.id.key(),
                title = if (tab.pinned) home else keys.labelOf(tab.current).text,
                group = bridge.groupIdFor(window),
            ) {
                TabPage(tab, controller, stateHolder, genericInfo, customPreferences)
                // A fresh picture for the hover card once the page has settled after a navigation. Only a shown tab
                // can be pictured, so a deselected tab keeps the one taken while it was shown.
                LaunchedEffect(tab.current) { workspace.captureThumbnail(tab.id.key()) }
            }
        }
    }
}

/** The controller window the current Nucleus window shows, once the workspace has bound it. */
@OptIn(ExperimentalNucleusApi::class)
@Composable
private fun NucleusDecoratedWindowScope.browserWindow(bridge: TabWorkspaceBridge): BrowserWindowState? {
    val taoWindow = nucleusWindow.unsafe.taoWindow
    val group: TabWindowGroup? = bridge.workspace.groups.firstOrNull { it.window === taoWindow }
    return group?.let(bridge::windowFor)
}

/**
 * The tab body inside its window's chrome, [bound] once the workspace has bound [window]. The body must never be composed
 * outside it: it reads the window's CompositionLocals.
 */
@Composable
internal fun BoundWindowBody(
    window: BrowserWindowState?,
    body: @Composable () -> Unit,
    bound: @Composable (BrowserWindowState, @Composable () -> Unit) -> Unit,
) {
    // Null on the first frame: the window is bound one frame later and this recomposes then (group.window is snapshot state).
    if (window != null) bound(window, body)
}

/** A window's title: its active tab's label. */
private fun titleOf(window: BrowserWindowState, keys: TabKeys, home: String): String {
    val active = activeTabOf(window) ?: return ""
    return if (active.pinned) home else keys.labelOf(active.current).text
}

/** The hover card's second line: the title's source, then the tab's last pages. */
internal fun tabSubtitle(tab: TabState, keys: TabKeys): String {
    val source = (keys.keyOf(tab.current) as? TabKey.Title)?.source
    val pages = tab.nav.backStack.takeLast(2).joinToString(" / ") { keys.labelOf(it).text }
    return listOfNotNull(source, pages.takeIf { it.isNotBlank() }).joinToString(" · ")
}

/** The title bar: quick actions at the start, then the tab strip (or the title while onboarding hides the tabs). */
@OptIn(ExperimentalNucleusApi::class)
@Composable
private fun NucleusDecoratedWindowScope.WindowTitleBar(showStrip: Boolean, title: String, strip: @Composable () -> Unit) {
    val quickActions = koinInject<QuickActionsController>()
    MaterialTitleBar(
        style = LocalTitleBarStyle.current,
        layoutPolicy = TitleBarLayoutPolicy.FillCenter,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.Start)) {
            QuickActionsTitleBarMenu()
            ShortcutsTitleBarButton(onClick = quickActions::openShortcuts)
        }
        Box(Modifier.align(Alignment.CenterHorizontally), contentAlignment = Alignment.CenterStart) {
            if (showStrip) {
                strip()
            } else {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/**
 * Each window's shell, around its title bar and content: the app theme, the window's close and its shortcuts.
 *
 * `TabWindows` closes a window by closing its tabs in the workspace. Its close request is taken over here, so a
 * window close is [closeRequest] for its controller window (and ⌘Q reaches it the same way, window by window).
 */
@OptIn(ExperimentalNucleusApi::class)
@Composable
private fun NucleusDecoratedWindowScope.WindowShell(
    bridge: TabWorkspaceBridge,
    onAppColors: (ColorScheme) -> Unit,
    onAnyKey: () -> Unit,
    closeRequest: (WindowId) -> Unit,
    content: @Composable () -> Unit,
) {
    val controller = bridge.controller
    val window = browserWindow(bridge)
    val currentWindow by rememberUpdatedState(window)
    val currentClose by rememberUpdatedState(closeRequest)
    val taoWindow = nucleusWindow.unsafe.taoWindow
    LaunchedEffect(taoWindow) {
        // TaoWindow keeps one close listener (a setter, not a list): this replaces the one TabWindows set when it
        // opened the window, which would close the window's tabs in the workspace. Nothing to undo when it leaves:
        // the window goes with it.
        taoWindow?.onCloseRequested { currentWindow?.let { currentClose(it.id) } }
    }

    val quickActions = koinInject<QuickActionsController>()
    val navigationActions = koinInject<NavigationActions>()
    val focus = remember { FocusRequester() }
    KmpLocalCompositionSetup {
        OtakuMaterialTheme(settingsHandling = koinInject()) {
            val colorScheme = MaterialTheme.colorScheme
            SideEffect { onAppColors(colorScheme) }
            CompositionLocalProvider(LocalTitleBarStyle provides rememberMaterialTitleBarStyle(colorScheme)) {
                // Focusable so the window's shortcuts reach it while nothing inside has focus.
                Box(
                    Modifier
                        .fillMaxSize()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) onAnyKey()
                            handleWindowShortcut(event, quickActions, navigationActions) ||
                                (window != null && windowTabShortcut(event, window, controller))
                        }
                        .focusRequester(focus)
                        .focusable(),
                ) {
                    content()
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        }
    }
}

/**
 * One window's chrome around the selected tab's page ([body]): the toolbar, the window's shortcuts and focus, the tab
 * motion and the mini player. In the focused window, also the quick actions, banners, shortcuts list and app dialogs.
 */
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
internal fun WindowBody(window: BrowserWindowState, controller: TabsController, body: @Composable () -> Unit) {
    val windowSize = calculateWindowSizeClass()
    val hostsOverlays = controller.focusedWindow == window.id

    // The OS focus decides which window shortcuts, quick actions and the focused-tab navigation act on.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { if (windowFocused) controller.focus(window.id) }

    // A tab activated from another window (a reused tab, a moved one) brings this window forward.
    val nucleusWindow = LocalNucleusWindow.current
    val raise = controller.raiseRequest
    LaunchedEffect(raise) {
        if (shouldRaise(raise, window.id, windowFocused)) {
            nucleusWindow.setMinimized(false)
            nucleusWindow.toFront()
            nucleusWindow.requestFocus()
        }
    }

    Surface(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavHostPadding provides PaddingValues()) {
            DesktopWindowEffects(
                windowSize = windowSize,
                hostsOverlays = hostsOverlays,
                hostsDialogs = dialogHostWindow(controller.windows) == window.id,
            ) {
                CompositionLocalProvider(LocalWindowSizeClass provides windowSize) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .onFocusChanged { controller.ui.contentHasFocus[window.id] = it.hasFocus }
                            // Reached only when no focused text field used the key: ⌘← / ⌘→ back and forward.
                            .onKeyEvent { event ->
                                tabShortcut(event, isMac = isMacOs, chromeVisible = window.chromeVisible, canStopRefresh = window.canStopRefresh)
                                    ?.let { controller.perform(it, window) } != null
                            },
                    ) {
                        val active = activeTabOf(window)
                        // Onboarding hides the tab chrome and shortcuts; readers and players keep them.
                        if (window.chromeVisible && active != null) TabToolbar(tab = active, controller = controller)
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .onGloballyPositioned { controller.motion.contentBounds[window.id] = it.boundsInWindow() },
                        ) {
                            body()
                        }
                    }
                }
            }
            TabMotionLayer(
                controller = controller,
                window = window,
                tabSlotBounds = { controller.motion.slotBounds[it] },
                contentBounds = { controller.motion.contentBounds[window.id] ?: Rect.Zero },
            )
            MiniPlayerOverlay(registry = koinInject(), window = window)
            if (hostsOverlays) ShortcutsDialogHost(koinInject())
        }
    }
}

/**
 * One tab's page, inside its `Tab {}` body: Home (sidebar and Home pages) or a tab's pages, with the tab's own
 * ViewModel store and saved state, its click actions and its right-click menu.
 */
@Composable
private fun TabPage(
    tab: TabState,
    controller: TabsController,
    stateHolder: SaveableStateHolder,
    genericInfo: KmpGenericInfo,
    customPreferences: ComposeSettingsDsl,
) {
    val windowSize = LocalWindowSizeClass.current
    TabBodyHost(tab, controller) {
        val tabActions = remember { DesktopTabActions(controller, tab.id) }
        val grow = remember { controller.motion.takeGrow(tab.id) }
        CompositionLocalProvider(
            LocalTabActions provides tabActions,
            LocalSearchFocusRequest provides controller.searchFocus,
        ) {
            Box(
                with(tabActions) {
                    Modifier.fillMaxSize()
                        .graphicsLayer { alpha = grow?.contentAlpha ?: 1f }
                        .disarmOnPress()
                        .armOnModClick()
                }
            ) {
                if (tab.pinned) {
                    HomeTab(
                        tab = tab,
                        controller = controller,
                        stateHolder = stateHolder,
                        genericInfo = genericInfo,
                        windowSize = windowSize,
                        customPreferences = customPreferences,
                    )
                } else {
                    TabContent(
                        tab = tab,
                        stateHolder = stateHolder,
                        genericInfo = genericInfo,
                        windowSize = windowSize,
                        customPreferences = customPreferences,
                        motion = controller.motion,
                    )
                }
            }
            tabActions.Menu()
        }
    }
}

/**
 * What every shown tab's content runs in: the tab's own ViewModel store (not the one Nucleus gives each `Tab`), and
 * the content count that keeps a closed tab's store until its content has left composition.
 */
@Composable
internal fun TabBodyHost(tab: TabState, controller: TabsController, content: @Composable () -> Unit) {
    DisposableEffect(tab.id) {
        controller.attachContent(tab.id)
        onDispose { controller.detachContent(tab.id) }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides tab.viewModelStoreOwner, LocalTabId provides tab.id) {
        content()
    }
}

/**
 * A window's tab shortcuts at the window level. With focus inside the content, ⌘← / ⌘→ are left to the content (a
 * text field uses them to move the caret) and handled when they bubble up to [WindowBody].
 */
internal fun windowTabShortcut(event: KeyEvent, window: BrowserWindowState, controller: TabsController): Boolean =
    tabShortcut(
        event,
        isMac = isMacOs,
        chromeVisible = window.chromeVisible,
        textFieldFocused = controller.ui.contentHasFocus[window.id] == true,
        canStopRefresh = window.canStopRefresh,
    )?.let { controller.perform(it, window) } != null

/** Whether the window [self] brings itself forward for [request]: it is the request's window, and not OS-focused. */
internal fun shouldRaise(request: RaiseRequest?, self: WindowId, osFocused: Boolean): Boolean =
    request != null && request.window == self && !osFocused

/** The tab [window] shows: its active tab, else its first, or null once it has no tabs left. */
internal fun activeTabOf(window: BrowserWindowState): TabState? =
    window.tabs.firstOrNull { it.id == window.activeId.value } ?: window.tabs.firstOrNull()

/**
 * Asks before quitting with several tabs open. [onQuit] quits; [onCancel] stays (and answers a held OS quit with
 * "cancel"). "Don't ask again" turns the setting off when quitting.
 */
@Composable
internal fun ConfirmQuitDialog(tabCount: Int, onQuit: (dontAskAgain: Boolean) -> Unit, onCancel: () -> Unit) {
    var dontAsk by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Quit with $tabCount tabs open?") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = dontAsk, onCheckedChange = { dontAsk = it })
                Text("Don't ask again")
            }
        },
        confirmButton = { TextButton(onClick = { onQuit(dontAsk) }) { Text("Quit") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
