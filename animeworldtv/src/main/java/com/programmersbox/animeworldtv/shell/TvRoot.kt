package com.programmersbox.animeworldtv.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.tv.material3.MaterialTheme
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.isWatching
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.link.LinkQuestionHost
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkTyping
import com.programmersbox.animeworldtv.link.LocalLinkTyping
import com.programmersbox.animeworldtv.player.LoadingHost
import com.programmersbox.animeworldtv.player.rememberLoadingHostState
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.ui.ColorVisionBox
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.LocalTvFocusTracker
import com.programmersbox.animeworldtv.ui.LookSweepHost
import com.programmersbox.animeworldtv.ui.OkKeys
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.notifier.InAppBannerHost
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.KmpLocalCompositionSetup
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import androidx.compose.material3.MaterialTheme as PhoneMaterialTheme

/** Where Back ends up, and what the app starts on. */
private val Home = TvDestination.Home

/** The remote's keys that act on a page. */
private val PageKeys = OkKeys + setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

private const val FULL_SCREEN = "tvFullScreen"

/** For entries that hide the side menu: `navigation<Key>(metadata = FullScreenMetadata) { ... }`. */
val FullScreenMetadata: Map<String, Any> = mapOf(FULL_SCREEN to true)

enum class TvBackAction { Pop, GoHome, OpenMenu, LeaveApp }

/**
 * What Back does when no panel is open.
 *
 * @param stackSize the current top-level screen and the pages above it
 * @param atHome whether that top-level screen is the home screen
 */
fun tvBackAction(stackSize: Int, atHome: Boolean, menuOpen: Boolean): TvBackAction = when {
    stackSize > 1 -> TvBackAction.Pop
    !atHome -> TvBackAction.GoHome
    menuOpen -> TvBackAction.LeaveApp
    else -> TvBackAction.OpenMenu
}

/** Goes back to [key] if it is on the stack, or else opens it as a menu page, where Back goes home, unless [open] is given. */
fun Navigation3Actions.goToMenuPage(key: NavKey, open: () -> Unit = { homeScreenNavigate(key) }) {
    // Never adds it again, because a page may be on the stack only once
    if (key in backStack) popBackStack(key, inclusive = false) else open()
}

/** Opens the details of [title] on top. When they are open further down, that page moves up, because it may be there only once. */
fun Navigation3Actions.goToDetails(title: KmpItemModel, from: String) = openOnce { details(title, from) }

/** As `replaceDetails`, but on top as [goToDetails] does. */
fun Navigation3Actions.goToOtherDetails(title: KmpItemModel, from: String) = openOnce { replaceDetails(title, from) }

/** Opens the list with this [uuid] on top, as [goToDetails] does. */
fun Navigation3Actions.goToList(uuid: String) = openOnce { navigate(Screen.CustomListScreen.CustomListItem(uuid)) }

/** Opens the errors of the last check on top, as [goToDetails] does. */
fun Navigation3Actions.goToUpdateErrors() = openOnce { navigate(Screen.UpdateCheckErrors) }

/** Opens the overview of the day before on top, as [goToDetails] does. Always the same key, so it is found again. */
fun Navigation3Actions.goToDailyOverview() = openOnce { navigate(Screen.DailyOverview()) }

/** Opens the update of the app on top, as [goToDetails] does. */
fun Navigation3Actions.goToAppUpdate() = openOnce { navigate(Screen.AppUpdate(startDownload = false)) }

/** Opens Extensions on top, as [goToDetails] does. */
fun Navigation3Actions.goToExtensions() = openOnce { extensionList() }

private fun Navigation3Actions.openOnce(open: () -> Unit) {
    open()
    val key = backStack.last()
    if (backStack.indexOf(key) != backStack.lastIndex) {
        // From every part of the menu. None of them starts with such a page, so none is left empty.
        remove(key)
        navigate(key)
    }
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class, KoinExperimentalAPI::class)
@Composable
fun TvRoot() {
    val actions = koinInject<Navigation3Actions>()
    val episodeLoader = koinInject<GenericAnimeTv>().episodeLoader
    val front = koinInject<TvFront>()
    val isReady by koinInject<SetupPages>().isReady.collectAsState()
    val window = LocalWindowInfo.current.containerDpSize
    KmpLocalCompositionSetup(actions) {
        CompositionLocalProvider(
            LocalNav3Actions provides actions,
            LocalLinkTyping provides koinInject<LinkTyping>(),
            // Shared code adds the space its app's navigation bar takes. The TV has none.
            LocalNavHostPadding provides PaddingValues(),
            LocalWindowSizeClass provides remember(window) { WindowSizeClass.calculateFromSize(window) },
        ) {
            val entryProvider = koinEntryProvider<NavKey>()
            val appearance = koinInject<TvAppearance>()
            TvTheme(appearance.colors, appearance.cardSize, appearance.colorVision) {
                if (!isReady || !appearance.isKnown) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                    return@TvTheme
                }
                if (LocalTvFocusTracker.current.textPanels > 0) {
                    DisposableEffect(front) {
                        front.textPanels++
                        onDispose { front.textPanels-- }
                    }
                }
                ColorVisionBox(overVideo = false) {
                    // Inside the effect, or the picture of the old look would be corrected twice
                    LookSweepHost(
                        canSweep = { !episodeLoader.isWatching(actions.backStack.lastOrNull()) && !appearance.colorVision.hasVideo }
                    ) {
                        LinkQuestionHost(koinInject<LinkServer>().question, front, koinInject<LinkTyping>()) {
                            TvShell(actions, episodeLoader) { key ->
                                // Shared code can open pages that only the other apps have
                                try {
                                    entryProvider(key)
                                } catch (_: IllegalStateException) {
                                    missingPageEntry(key)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The pages of [actions], with the side menu, what [episodeLoader] is doing and the banners over them. */
@Composable
internal fun TvShell(actions: Navigation3Actions, episodeLoader: EpisodeLoader, entryProvider: (NavKey) -> NavEntry<NavKey>) {
    val menu = rememberSideMenuState()
    val loading = rememberLoadingHostState(episodeLoader) { actions.backStack.last() }
    val backStack = actions.backStack
    val page = backStack.last()

    fun backAction(): TvBackAction {
        val topLevel = actions.navBackStack.topLevelKey
        return tvBackAction(
            stackSize = backStack.size - backStack.lastIndexOf(topLevel),
            atHome = topLevel == Home.key,
            menuOpen = menu.isOpen,
        )
    }

    fun onBack() = when (backAction()) {
        TvBackAction.Pop -> actions.popBackStack()
        TvBackAction.GoHome -> actions.homeScreenNavigate(Home.key)
        TvBackAction.OpenMenu -> menu.open()
        TvBackAction.LeaveApp -> Unit
    }

    fun choose(destination: TvDestination) {
        // Not `page`: Compose sees every `::choose` as equal, so the menu keeps the first one with its first page
        if (destination.key == backStack.last()) menu.returnToPage() else actions.goToMenuPage(destination.key)
    }

    // Only for home. NavDisplay handles Back whenever there is a page below, and a panel comes before both because it is
    // added later. With the menu open nothing handles it, so the system leaves the app.
    MenuBackHandler(enabled = { backAction() == TvBackAction.OpenMenu }, onBack = ::onBack)
    LaunchedEffect(page) { menu.onPageChanged() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Only around the pages, so that a flying cover stays under the menu and the banners
        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedElementScope provides this) {
                NavDisplay(
                    backStack = backStack,
                    onBack = ::onBack,
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                        rememberLeavingPageDecorator {
                            // While an episode loads, that is on top of every page
                            if (loading.coversPages) null else entryProvider(backStack.last()).contentKey
                        },
                    ),
                    entryProvider = entryProvider,
                    transitionSpec = { pageTransform() },
                    popTransitionSpec = { pageTransform() },
                    predictivePopTransitionSpec = { pageTransform() },
                    // A group, so that a key press looks through the whole page before the menu
                    modifier = Modifier.fillMaxSize().focusGroup(),
                )
            }
        }
        // A video can still be on the page below
        ColorVisionBox(overVideo = true, modifier = Modifier.fillMaxSize()) {
            SideMenu(
                state = menu,
                current = backStack.asReversed().firstNotNullOfOrNull { key -> TvDestination.entries.find { it.key == key } } ?: Home,
                // The first run has no page of the menu, but it opens some that are also used without it
                visible = WelcomeKey !in backStack && FULL_SCREEN !in remember(page, entryProvider) { entryProvider(page).metadata },
                onChoose = ::choose,
            )
            LoadingHost(loading)
            TvBanners()
        }
    }
}

/**
 * Makes every page but the top one refuse focus and the remote. A page stays composed while it fades out, and its cover
 * keeps focus until the new page has something to focus.
 */
@Composable
private fun rememberLeavingPageDecorator(topContentKey: () -> Any?): NavEntryDecorator<NavKey> {
    val currentTopContentKey by rememberUpdatedState(topContentKey)
    return remember {
        NavEntryDecorator { entry ->
            val isTopPage = remember(entry.contentKey) { { currentTopContentKey() == entry.contentKey } }
            CompositionLocalProvider(
                LocalIsTopPage provides isTopPage,
                // For the covers that fly between the pages
                LocalNavigationAnimatedScope provides LocalNavAnimatedContentScope.current,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Not Back, which the page above needs
                        .onPreviewKeyEvent { it.key in PageKeys && !isTopPage() }
                        .focusProperties { onEnter = { if (!isTopPage()) cancelFocusChange() } }
                        .focusGroup()
                ) {
                    entry.Content()
                }
            }
        }
    }
}

/** On its own, so that opening the menu doesn't recompose the pages. */
@Composable
private fun MenuBackHandler(enabled: () -> Boolean, onBack: () -> Unit) = BackHandler(enabled(), onBack)

/** The page rises a little while it fades in. */
private fun pageTransform(): ContentTransform {
    val easing = CubicBezierEasing(.2f, 0f, 0f, 1f)
    return (fadeIn(tween(380, easing = easing)) + slideInVertically(tween(380, easing = easing)) { it / 40 }) togetherWith
        fadeOut(tween(120))
}

/** The banners the other apps show, in the TV's colors. They can't be focused, so they go away by themselves. */
@Composable
private fun TvBanners() {
    val colors = MaterialTheme.colorScheme
    PhoneMaterialTheme(
        colorScheme = remember(colors) {
            darkColorScheme(
                primary = colors.primary,
                primaryContainer = colors.primaryContainer,
                onPrimaryContainer = colors.onPrimaryContainer,
                surface = colors.surface,
                onSurface = colors.onSurface,
                inverseSurface = colors.inverseSurface,
                inverseOnSurface = colors.inverseOnSurface,
            )
        }
    ) {
        InAppBannerHost(
            topEnd = true,
            modifier = Modifier
                // The host adds 16 dp itself
                .padding(top = TvSizes.SafeY - 16.dp, end = TvSizes.SafeX - 16.dp)
                .focusProperties { onEnter = { cancelFocusChange() } }
                .focusGroup(),
        )
    }
}
