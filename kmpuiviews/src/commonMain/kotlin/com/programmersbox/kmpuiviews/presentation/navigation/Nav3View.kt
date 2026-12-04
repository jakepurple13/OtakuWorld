package com.programmersbox.kmpuiviews.presentation.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.DialogSceneStrategy
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.TabSwitch
import com.programmersbox.kmpuiviews.presentation.navactions.TopLevelBackStack
import com.programmersbox.kmpuiviews.presentation.navigation.scenestrategy.BottomSheetSceneStrategy
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.CrashReporter
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun Nav3(
    genericInfo: KmpGenericInfo,
    windowSize: WindowSizeClass,
    customPreferences: ComposeSettingsDsl,
    navigation3Actions: Navigation3Actions = koinInject(),
    /**
     * Owns the entries' ViewModelStores when set. The default provider clears every entry's store
     * once this NavDisplay leaves composition; a provider held outside composition keeps them.
     */
    viewModelStoreProvider: ViewModelStoreProvider? = null,
    analytics: Analytics = koinInject(),
    crashReporter: CrashReporter = koinInject(),
    /**
     * Shown for a key with no registered entry instead of throwing, when set. Null (the default, and Android) keeps
     * the entry provider's own behavior.
     */
    unknownKeyEntry: ((NavKey) -> NavEntry<NavKey>)? = null,
) {
    val backStack = navigation3Actions.backStack
    LaunchedEffect(Unit) {
        // Read the top entry, not the list itself: the list instance never changes, so it would emit once
        snapshotFlow { backStack.lastOrNull() }
            .collect { screen ->
                val name = screen.analyticsName()
                crashReporter.log("nav → $name")
                analytics.screen(name)
            }
    }

    val sharedEntryInSceneNavEntryDecorator = SharedElementNavDecorator<NavKey>(
        onPop = {},
        decorate = { entry ->
            val animatedScope = LocalNavAnimatedContentScope.current
            if (animatedScope == null) {
                entry.Content()
                return@SharedElementNavDecorator
            }
            with(LocalSharedElementScope.current!!) {
                Box(
                    Modifier.sharedElement(
                        rememberSharedContentState(entry.contentKey),
                        animatedVisibilityScope = animatedScope,
                    ),
                ) {
                    entry.Content()
                }
            }
        }
    )

    // Lets customSharedElement find the entry's AnimatedContentScope
    val navigationAnimatedScopeDecorator = remember {
        SharedElementNavDecorator<NavKey>(
            onPop = {},
            decorate = { entry ->
                CompositionLocalProvider(LocalNavigationAnimatedScope provides LocalNavAnimatedContentScope.current) {
                    entry.Content()
                }
            }
        )
    }

    val motion = MaterialTheme.motionScheme
    val tabMotion = LocalTabMotion.current
    val tabAxis = tabMotion?.axis ?: TabAxis.Horizontal
    val tabStack = navigation3Actions.navBackStack

    CompositionLocalProvider(LocalNav3Actions provides navigation3Actions) {
        NavDisplay(
            backStack = backStack,
            //onBack = { backStack.removeLastOrNull() },
            sceneStrategies = listOf(
                rememberListDetailSceneStrategy<NavKey>(),
                DialogSceneStrategy(),
                BottomSheetSceneStrategy()
            ),
            onBack = { navigation3Actions.popBackStack() },
            entryDecorators = listOf(
                //sharedEntryInSceneNavEntryDecorator,
                navigationAnimatedScopeDecorator,
                rememberSaveableStateHolderNavEntryDecorator(),
                if (viewModelStoreProvider != null) {
                    rememberViewModelStoreNavEntryDecorator(viewModelStoreProvider)
                } else {
                    rememberViewModelStoreNavEntryDecorator()
                }
            ),
            entryProvider = koinEntryProvider<NavKey>().let { provider ->
                if (unknownKeyEntry == null) provider
                else { key -> try { provider(key) } catch (e: IllegalStateException) { unknownKeyEntry(key) } }
            },
            // Read the back stack inside each spec: the tab switch changes on every navigation.
            // Push and pop use it only when the top entry changed, so a scene re-pick (resize, rotation) right after a
            // tab switch does not replay the pager.
            transitionSpec = {
                selectMotion(
                    tabDirection = tabDirection(tabSwitchIfTopChanged(tabStack), tabMotion?.order),
                    isPop = false,
                    entering = targetState.navMotionKind(),
                    leaving = initialState.navMotionKind(),
                ).contentTransform(this, motion, tabAxis, pop = false)
            },
            popTransitionSpec = {
                selectMotion(
                    tabDirection = tabDirection(tabSwitchIfTopChanged(tabStack), tabMotion?.order, isPop = true),
                    isPop = true,
                    entering = targetState.navMotionKind(),
                    leaving = initialState.navMotionKind(),
                ).contentTransform(this, motion, tabAxis, pop = true)
            },
            predictivePopTransitionSpec = {
                selectMotion(
                    tabDirection = tabDirection(tabStack.peekBackTabSwitch(), tabMotion?.order, isPop = true),
                    isPop = true,
                    entering = targetState.navMotionKind(),
                    leaving = initialState.navMotionKind(),
                ).predictiveTransform(this, motion, tabAxis)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun AnimatedContentTransitionScope<Scene<NavKey>>.tabSwitchIfTopChanged(stack: TopLevelBackStack<NavKey>): TabSwitch? =
    stack.lastTabSwitch.takeIf {
        initialState.entries.lastOrNull()?.contentKey != targetState.entries.lastOrNull()?.contentKey
    }

private class SharedElementNavDecorator<T : Any>(
    onPop: (key: Any) -> Unit,
    decorate: @Composable ((entry: NavEntry<T>) -> Unit),
) : NavEntryDecorator<T>(onPop, decorate)