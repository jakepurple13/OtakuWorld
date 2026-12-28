package com.programmersbox.kmpuiviews.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BottomAppBarScrollBehavior
import androidx.compose.material3.BottomAppBarState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation3.runtime.NavKey
import com.programmersbox.datastore.MiddleMultipleActions
import com.programmersbox.datastore.MiddleNavigationAction
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.rememberFloatingNavigation
import com.programmersbox.kmpuiviews.InitialSetup
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.painterLogo
import com.programmersbox.kmpuiviews.notifier.InAppBannerHost
import com.programmersbox.kmpuiviews.presentation.components.HazeScaffold
import com.programmersbox.kmpuiviews.presentation.components.MultipleActions
import com.programmersbox.kmpuiviews.presentation.components.ScreenBottomItem
import com.programmersbox.kmpuiviews.presentation.components.SpaceSwitch
import com.programmersbox.kmpuiviews.presentation.components.blurkind.rememberBlurKindState
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKind
import com.programmersbox.kmpuiviews.presentation.components.rememberMultipleBarState
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.navigation.AndroidTabOrder
import com.programmersbox.kmpuiviews.presentation.navigation.LocalTabMotion
import com.programmersbox.kmpuiviews.presentation.navigation.Nav3
import com.programmersbox.kmpuiviews.presentation.navigation.TabAxis
import com.programmersbox.kmpuiviews.presentation.navigation.TabMotion
import com.programmersbox.kmpuiviews.presentation.navigation.listTabOrder
import com.programmersbox.kmpuiviews.spatial.LocalSpaceController
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.spatial.SpatialEdge
import com.programmersbox.kmpuiviews.spatial.SpatialLayout
import com.programmersbox.kmpuiviews.theme.OtakuMaterialTheme
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.KmpLocalCompositionSetup
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsOverlay
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import com.programmersbox.supabaseintegration.sync.SyncManager
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.browse
import otakuworld.kmpuiviews.generated.resources.custom_lists_title
import otakuworld.kmpuiviews.generated.resources.extensions
import otakuworld.kmpuiviews.generated.resources.global_search
import otakuworld.kmpuiviews.generated.resources.notifications
import otakuworld.kmpuiviews.generated.resources.settings
import otakuworld.kmpuiviews.generated.resources.viewFavoritesMenu
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(
    ExperimentalMaterial3WindowSizeClassApi::class, ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class,
)
@Composable
fun HomeNav(
    bottomBarAdditions: @Composable () -> Unit,
    windowSize: WindowSizeClass,
    settingsHandling: NewSettingsHandling = koinInject(),
    changingSettingsRepository: ChangingSettingsRepository = koinInject(),
    genericInfo: KmpGenericInfo = koinInject(),
    customPreferences: ComposeSettingsDsl,
) {

    val isAmoledMode by settingsHandling.rememberIsAmoledMode()

    val showBlur by settingsHandling.rememberShowBlur()

    //val backStack = rememberNavBackStack(startDestination)

    CompositionLocalProvider(
        LocalWindowSizeClass provides windowSize
    ) {
        KmpLocalCompositionSetup {
            OtakuMaterialTheme(
                settingsHandling = settingsHandling,
            ) {
                InitialSetup()

                val supabaseSync = koinInject<SyncManager>()
                LaunchedEffect(Unit) {
                    supabaseSync.start()
                }

                val middleNavItem by settingsHandling.rememberMiddleNavigationAction()
                val multipleActions by settingsHandling.rememberMiddleMultipleActions()

                val navType = when (windowSize.widthSizeClass) {
                    WindowWidthSizeClass.Expanded -> NavigationBarType.Rail
                    else -> NavigationBarType.Bottom
                }

                val showNavBar by changingSettingsRepository.showNavBar.collectAsStateWithLifecycle(true)
                val floatingNavigation by rememberFloatingNavigation()
                val blurKindState = rememberBlurKindState()

                val navigationActions = LocalNavActions.current

                //val bottomAppBarScrollBehavior = BottomAppBarDefaults.exitAlwaysScrollBehavior()

                genericInfo.DialogSetups()

                // The overlay sits outside the scaffold, so it reads the nav padding through this
                var navHostPadding by remember { mutableStateOf(PaddingValues()) }

                SharedTransitionLayout {
                    Box(Modifier.fillMaxSize()) {
                        ShellRow(
                            navActions = navigationActions,
                            showNavBar = showNavBar,
                            navType = navType,
                        ) {
                            //TODO: Look into the global states again for the navigation stuff
                            // Use the metadata to know whether to show it or not
                            HazeScaffold(
                                blurKindState = blurKindState,
                                bottomBar = {
                                    if (!floatingNavigation) {
                                        BottomNav(
                                            navActions = navigationActions,
                                            showNavBar = showNavBar,
                                            navType = navType,
                                            showBlur = showBlur,
                                            isAmoledMode = isAmoledMode,
                                            middleNavItem = middleNavItem,
                                            multipleActions = multipleActions,
                                            bottomBarAdditions = bottomBarAdditions,
                                            modifier = Modifier.setBlurKind(blurKindState = blurKindState)
                                            //modifier = Modifier.renderInSharedTransitionScopeOverlay()
                                        )
                                    } else {
                                        val shape = MaterialTheme.shapes.extraLarge
                                        Column {
                                            bottomBarAdditions()
                                            HomeNavigationBar(
                                                showNavBar = showNavBar,
                                                navType = navType,
                                                showBlur = showBlur,
                                                isAmoledMode = isAmoledMode,
                                                middleNavItem = middleNavItem,
                                                //scrollBehavior = null,
                                                multipleActions = multipleActions,
                                                navActions = navigationActions,
                                                modifier = Modifier
                                                    .padding(horizontal = 24.dp)
                                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                                    .clip(shape)
                                                    .setBlurKind(
                                                        blurKindState = blurKindState,
                                                        liquidGlassShape = { shape }
                                                    )
                                                    .fillMaxWidth()
                                                //.renderInSharedTransitionScopeOverlay()
                                            )
                                        }
                                    }
                                },
                                contentWindowInsets = WindowInsets(0.dp),
                                //blurBottomBar = showBlur && !floatingNavigation,
                            ) { innerPadding ->
                                SideEffect { navHostPadding = innerPadding }
                                CompositionLocalProvider(
                                    LocalNavHostPadding provides innerPadding,
                                    LocalSharedElementScope provides this@SharedTransitionLayout,
                                    //For later maybe
                                    //LocalBottomAppBarScrollBehavior provides bottomAppBarScrollBehavior
                                ) {
                                    // The rail ranks by its own item order; the bottom bar keeps the 3-slot pager ranks
                                    val tabMotion = remember(navType) {
                                        if (navType == NavigationBarType.Rail) {
                                            TabMotion(TabAxis.Vertical, listTabOrder(railKeys))
                                        } else {
                                            TabMotion(TabAxis.Horizontal, AndroidTabOrder)
                                        }
                                    }
                                    CompositionLocalProvider(LocalTabMotion provides tabMotion) {
                                        Nav3(
                                            genericInfo = genericInfo,
                                            navigation3Actions = navigationActions as Navigation3Actions,
                                            windowSize = windowSize,
                                            customPreferences = customPreferences,
                                        )
                                    }
                                }
                            }
                        }

                        CompositionLocalProvider(LocalNavHostPadding provides navHostPadding) {
                            QuickActionsOverlay()
                        }

                        InAppBannerHost()
                        AiNoticeEffect()
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingNavigationBar(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = NavigationBarDefaults.containerColor,
    contentColor: Color = MaterialTheme.colorScheme.contentColorFor(containerColor),
    tonalElevation: Dp = NavigationBarDefaults.Elevation,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shape = shape,
        border = BorderStroke(
            width = 0.5.dp,
            color = MaterialTheme.colorScheme.surfaceVariant
            /*brush = Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                ),
            ),*/
        ),
        modifier = modifier,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .fillMaxWidth()
                .height(80.dp)
                .selectableGroup(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeNavigationBar(
    showNavBar: Boolean,
    navActions: NavigationActions,
    navType: NavigationBarType,
    showBlur: Boolean,
    isAmoledMode: Boolean,
    middleNavItem: MiddleNavigationAction,
    modifier: Modifier = Modifier,
    scrollBehavior: BottomAppBarScrollBehavior? = null,
    multipleActions: MiddleMultipleActions?,
) {
    val scope = rememberCoroutineScope()
    AnimatedVisibility(
        visible = showNavBar && navType == NavigationBarType.Bottom,
        enter = slideInVertically { it / 2 } + expandVertically() + fadeIn(),
        exit = slideOutVertically { it / 2 } + shrinkVertically() + fadeOut(),
    ) {
        val appBarDragModifier = if (scrollBehavior != null && !scrollBehavior.isPinned) {
            Modifier.draggable(
                orientation = Orientation.Vertical,
                state =
                    rememberDraggableState { delta -> scrollBehavior.state.heightOffset -= delta },
                onDragStopped = { velocity ->
                    settleAppBarBottom(
                        scrollBehavior.state,
                        velocity,
                        scrollBehavior.flingAnimationSpec,
                        scrollBehavior.snapAnimationSpec
                    )
                }
            )
        } else {
            Modifier
        }

        val multipleBarState = rememberMultipleBarState()

        Box(modifier = Modifier.fillMaxWidth()) {
            FloatingNavigationBar(
                containerColor = when {
                    showBlur -> Color.Transparent
                    isAmoledMode -> MaterialTheme.colorScheme.surface
                    else -> NavigationBarDefaults.containerColor
                },
                modifier = modifier
                    .layout { measurable, constraints ->
                        // Sets the app bar's height offset to collapse the entire bar's height when
                        // content
                        // is scrolled.
                        scrollBehavior?.state?.heightOffsetLimit = -80.dp.toPx()

                        val placeable = measurable.measure(constraints)
                        val height = placeable.height + (scrollBehavior?.state?.heightOffset ?: 0f)
                        layout(placeable.width, height.roundToInt()) { placeable.place(0, 0) }
                    }
                    .then(appBarDragModifier),
            ) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )

                @Composable
                fun ScreenBottomItem(
                    screen: Screen,
                    icon: ImageVector,
                    label: StringResource,
                    onClick: () -> Unit = { navActions.homeScreenNavigate(screen) },
                    badge: @Composable BoxScope.() -> Unit = {},
                ) {
                    NavigationBarItem(
                        icon = { BadgedBox(badge = badge) { Icon(icon, null) } },
                        label = { Text(stringResource(label)) },
                        selected = navActions.currentDestination(screen),
                        colors = colors,
                        onClick = onClick
                    )
                }

                ScreenBottomItem(
                    screen = Screen.RecentScreen,
                    icon = if (navActions.currentDestination(Screen.RecentScreen)) Icons.Default.Explore else Icons.Outlined.Explore,
                    label = Res.string.browse
                )

                middleNavItem.ScreenBottomItem(
                    rowScope = this,
                    colors = colors,
                    multipleClick = {
                        scope.launch {
                            if (multipleBarState.showHorizontalBar) {
                                multipleBarState.hide()
                            } else {
                                multipleBarState.show()
                            }
                        }
                    },
                    onClick = { navActions.homeScreenNavigate(it.screen) }
                )

                ScreenBottomItem(
                    screen = Screen.Settings,
                    icon = if (navActions.currentDestination(Screen.Settings)) Icons.Default.Settings else Icons.Outlined.Settings,
                    label = Res.string.settings,
                    badge = { if (updateCheck()) Badge { Text("") } },
                    onClick = { navActions.settings() }
                )
            }

            multipleActions?.let {
                MultipleActions(
                    state = multipleBarState,
                    middleNavItem = middleNavItem,
                    multipleActions = it,
                    navigationActions = navActions
                )
            }
        }
    }
}

@Composable
private fun BottomNav(
    navActions: NavigationActions,
    showNavBar: Boolean,
    navType: NavigationBarType,
    showBlur: Boolean,
    isAmoledMode: Boolean,
    middleNavItem: MiddleNavigationAction,
    multipleActions: MiddleMultipleActions?,
    bottomBarAdditions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val multipleBarState = rememberMultipleBarState()
    Box(modifier = modifier) {
        Column {
            bottomBarAdditions()
            AnimatedVisibility(
                visible = showNavBar && navType == NavigationBarType.Bottom,
                enter = slideInVertically { it / 2 } + expandVertically() + fadeIn(),
                exit = slideOutVertically { it / 2 } + shrinkVertically() + fadeOut(),
            ) {
                NavigationBar(
                    containerColor = when {
                        showBlur -> Color.Transparent
                        isAmoledMode -> MaterialTheme.colorScheme.surface
                        else -> NavigationBarDefaults.containerColor
                    }
                ) {

                    @Composable
                    fun ScreenBottomItem(
                        screen: Screen,
                        icon: ImageVector,
                        label: StringResource,
                        badge: @Composable BoxScope.() -> Unit = {},
                    ) {
                        NavigationBarItem(
                            icon = { BadgedBox(badge = badge) { Icon(icon, null) } },
                            label = { Text(stringResource(label)) },
                            selected = navActions.currentDestination(screen),
                            onClick = { navActions.homeScreenNavigate(screen) }
                        )
                    }

                    ScreenBottomItem(
                        screen = Screen.RecentScreen,
                        icon = if (navActions.currentDestination(Screen.RecentScreen)) Icons.Default.Explore else Icons.Outlined.Explore,
                        label = Res.string.browse
                    )

                    middleNavItem.ScreenBottomItem(
                        rowScope = this,
                        multipleClick = {
                            scope.launch {
                                if (multipleBarState.showHorizontalBar) {
                                    multipleBarState.hide()
                                } else {
                                    multipleBarState.show()
                                }
                            }
                        },
                        onClick = { navActions.homeScreenNavigate(it.screen) }
                    )

                    ScreenBottomItem(
                        screen = Screen.Settings,
                        icon = if (navActions.currentDestination(Screen.Settings)) Icons.Default.Settings else Icons.Outlined.Settings,
                        label = Res.string.settings,
                        badge = { if (updateCheck()) Badge { Text("") } }
                    )
                }
            }
        }

        multipleActions?.let {
            MultipleActions(
                state = multipleBarState,
                middleNavItem = middleNavItem,
                multipleActions = it,
                navigationActions = navActions
            )
        }
    }
}

/** The app window while the shell decides its size in Full Space. */
private val ShellWindowSize = DpSize(1080.dp, 700.dp)

/** The rail beside [content]. In Full Space the rail floats outside the window instead. */
@Composable
internal fun ShellRow(
    navActions: NavigationActions,
    showNavBar: Boolean,
    navType: NavigationBarType,
    content: @Composable () -> Unit,
) {
    val spatialLayout = LocalSpatialLayout.current
    // Stays before the content: the latest registration wins, and a screen's has to win over the shell's
    if (spatialLayout != null) {
        ShellSpatial(spatialLayout, showNavBar) { FloatingRail(navActions) }
    }
    Row(Modifier.fillMaxSize()) {
        if (spatialLayout == null) {
            Rail(
                navActions = navActions,
                showNavBar = showNavBar,
                navType = navType,
            )
        }
        content()
    }
}

/** What the shell floats around the window in Full Space, for every screen that doesn't bring its own. */
@Composable
internal fun ShellSpatial(layout: SpatialLayout, showNavBar: Boolean, rail: @Composable () -> Unit) {
    layout.Panels(main = ShellWindowSize)
    // Empty, because whatever holds the top edge gets the space switch
    layout.FloatingBar(SpatialEdge.Top) {}
    if (showNavBar) layout.FloatingBar(SpatialEdge.Start, rail)
}

/** The keys [RailContent] shows, top to bottom. Keep in step with its items. */
private val railKeys: List<NavKey> = listOf(
    Screen.RecentScreen,
    Screen.NotificationScreen,
    Screen.CustomListScreen,
    Screen.GlobalSearchScreen(),
    Screen.FavoriteScreen,
    Screen.ExtensionListScreen,
    Screen.Settings,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Rail(
    navActions: NavigationActions,
    showNavBar: Boolean,
    navType: NavigationBarType,
) {
    AnimatedVisibility(
        visible = showNavBar && navType == NavigationBarType.Rail,
        enter = slideInHorizontally { it / 2 } + expandHorizontally() + fadeIn(),
        exit = slideOutHorizontally { it / 2 } + shrinkHorizontally() + fadeOut(),
    ) {
        val spaceController = LocalSpaceController.current
        RailContent(
            navActions = navActions,
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            if (spaceController != null) {
                Spacer(Modifier.weight(1f))
                SpaceSwitch(spaceController, Modifier.padding(bottom = 8.dp), compact = true)
            }
        }
    }
}

/** The rail as a bar of its own: as tall as its items, with the bar's color behind it. */
@Composable
private fun FloatingRail(navActions: NavigationActions) {
    RailContent(
        navActions = navActions,
        containerColor = Color.Transparent,
        // The smallest text that reads well at a headset's distance
        labelStyle = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .heightIn(max = ShellWindowSize.height)
            .verticalScroll(rememberScrollState())
    )
}

@Composable
private fun RailContent(
    navActions: NavigationActions,
    modifier: Modifier = Modifier,
    containerColor: Color = NavigationRailDefaults.ContainerColor,
    labelStyle: TextStyle? = null,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    NavigationRail(
        header = {
            Image(
                painterLogo(),
                null,
                modifier = Modifier.size(64.dp)
            )
        },
        containerColor = containerColor,
        modifier = modifier
    ) {
        NavigationRailItem(
            imageVector = Icons.Default.Explore,
            label = stringResource(Res.string.browse),
            screen = Screen.RecentScreen,
            navigationActions = navActions,
            labelStyle = labelStyle,
        )

        NavigationRailItem(
            imageVector = Icons.Default.Notifications,
            label = stringResource(Res.string.notifications),
            screen = Screen.NotificationScreen,
            navigationActions = navActions,
            labelStyle = labelStyle,
        )

        NavigationRailItem(
            imageVector = Icons.AutoMirrored.Default.List,
            label = stringResource(Res.string.custom_lists_title),
            screen = Screen.CustomListScreen,
            navigationActions = navActions,
            labelStyle = labelStyle,
        )

        NavigationRailItem(
            imageVector = Icons.Default.Search,
            label = stringResource(Res.string.global_search),
            screen = Screen.GlobalSearchScreen(),
            navigationActions = navActions,
            labelStyle = labelStyle,
        )

        NavigationRailItem(
            imageVector = Icons.Default.Star,
            label = stringResource(Res.string.viewFavoritesMenu),
            screen = Screen.FavoriteScreen,
            navigationActions = navActions,
            labelStyle = labelStyle,
        )

        NavigationRailItem(
            imageVector = Icons.Default.Extension,
            label = stringResource(Res.string.extensions),
            screen = Screen.ExtensionListScreen,
            navigationActions = navActions,
            labelStyle = labelStyle,
        )

        NavigationRailItem(
            icon = {
                BadgedBox(
                    badge = { if (updateCheck()) Badge { Text("") } }
                ) { Icon(Icons.Default.Settings, null) }
            },
            label = { Text(stringResource(Res.string.settings), style = labelStyle ?: LocalTextStyle.current) },
            selected = navActions.currentDestination(Screen.Settings),
            onClick = { navActions.homeScreenNavigate(Screen.Settings) }
        )

        footer()
    }
}

@Composable
private fun NavigationRailItem(
    imageVector: ImageVector,
    label: String,
    screen: Screen,
    navigationActions: NavigationActions,
    labelStyle: TextStyle? = null,
    onClick: () -> Unit = { navigationActions.homeScreenNavigate(screen) },
) {
    NavigationRailItem(
        icon = { Icon(imageVector, null) },
        label = { Text(label, style = labelStyle ?: LocalTextStyle.current) },
        selected = navigationActions.currentDestination(screen),
        onClick = onClick
    )
}

@Composable
fun updateCheck(): Boolean = koinInject<AppUpdateRepository>()
    .promptedUpdate
    .collectAsStateWithLifecycle(null)
    .value != null

private fun NavDestination?.isTopLevelDestinationInHierarchy(destination: Screen) = isTopLevelDestinationInHierarchy(destination.route)

private fun NavDestination?.isTopLevelDestinationInHierarchy(destination: String) = this?.hierarchy?.any {
    it.route?.contains(destination, true) == true
} == true


enum class NavigationBarType { Rail, Bottom }

@OptIn(ExperimentalMaterial3Api::class)
private suspend fun settleAppBarBottom(
    state: BottomAppBarState,
    velocity: Float,
    flingAnimationSpec: DecayAnimationSpec<Float>?,
    snapAnimationSpec: AnimationSpec<Float>?,
): Velocity {
    // Check if the app bar is completely collapsed/expanded. If so, no need to settle the app bar,
    // and just return Zero Velocity.
    // Note that we don't check for 0f due to float precision with the collapsedFraction
    // calculation.
    if (state.collapsedFraction < 0.01f || state.collapsedFraction == 1f) {
        return Velocity.Zero
    }
    var remainingVelocity = velocity
    // In case there is an initial velocity that was left after a previous user fling, animate to
    // continue the motion to expand or collapse the app bar.
    if (flingAnimationSpec != null && abs(velocity) > 1f) {
        var lastValue = 0f
        AnimationState(
            initialValue = 0f,
            initialVelocity = velocity,
        )
            .animateDecay(flingAnimationSpec) {
                val delta = value - lastValue
                val initialHeightOffset = state.heightOffset
                state.heightOffset = initialHeightOffset + delta
                val consumed = abs(initialHeightOffset - state.heightOffset)
                lastValue = value
                remainingVelocity = this.velocity
                // avoid rounding errors and stop if anything is unconsumed
                if (abs(delta - consumed) > 0.5f) this.cancelAnimation()
            }
    }
    // Snap if animation specs were provided.
    if (snapAnimationSpec != null) {
        if (state.heightOffset < 0 && state.heightOffset > state.heightOffsetLimit) {
            AnimationState(initialValue = state.heightOffset).animateTo(
                if (state.collapsedFraction < 0.5f) {
                    0f
                } else {
                    state.heightOffsetLimit
                },
                animationSpec = snapAnimationSpec
            ) {
                state.heightOffset = value
            }
        }
    }

    return Velocity(0f, remainingVelocity)
}
