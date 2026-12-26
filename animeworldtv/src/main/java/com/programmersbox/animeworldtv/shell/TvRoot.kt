package com.programmersbox.animeworldtv.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.tv.material3.MaterialTheme
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.kmpuiviews.notifier.InAppBannerHost
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.KmpLocalCompositionSetup
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import androidx.compose.material3.MaterialTheme as PhoneMaterialTheme

/** Where Back ends up, and what the app starts on. */
private val Home = TvDestination.Browse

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

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class, KoinExperimentalAPI::class)
@Composable
fun TvRoot() {
    val actions = koinInject<Navigation3Actions>()
    val window = LocalWindowInfo.current.containerDpSize
    KmpLocalCompositionSetup(actions) {
        CompositionLocalProvider(
            LocalNav3Actions provides actions,
            LocalWindowSizeClass provides remember(window) { WindowSizeClass.calculateFromSize(window) },
        ) {
            TvTheme { TvShell(actions, koinEntryProvider()) }
        }
    }
}

/** The pages of [actions], with the side menu and the banners over them. */
@Composable
internal fun TvShell(actions: Navigation3Actions, entryProvider: (NavKey) -> NavEntry<NavKey>) {
    val menu = rememberSideMenuState()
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
        when (destination.key) {
            page -> menu.returnToPage()
            // Goes back to it instead of adding it again, because a page may be on the stack only once
            in backStack -> actions.popBackStack(destination.key, inclusive = false)
            else -> actions.homeScreenNavigate(destination.key)
        }
    }

    // Only for home. NavDisplay handles Back whenever there is a page below, and a panel comes before both because it is
    // added later. With the menu open nothing handles it, so the system leaves the app.
    MenuBackHandler(enabled = { backAction() == TvBackAction.OpenMenu }, onBack = ::onBack)
    LaunchedEffect(page) { menu.close() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavDisplay(
            backStack = backStack,
            onBack = ::onBack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider,
            transitionSpec = { pageTransform() },
            popTransitionSpec = { pageTransform() },
            predictivePopTransitionSpec = { pageTransform() },
            // A group, so that a key press looks through the whole page before the menu
            modifier = Modifier.fillMaxSize().focusGroup(),
        )
        SideMenu(
            state = menu,
            current = backStack.asReversed().firstNotNullOf { key -> TvDestination.entries.find { it.key == key } },
            visible = FULL_SCREEN !in remember(page, entryProvider) { entryProvider(page).metadata },
            onChoose = ::choose,
        )
        TvBanners()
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
