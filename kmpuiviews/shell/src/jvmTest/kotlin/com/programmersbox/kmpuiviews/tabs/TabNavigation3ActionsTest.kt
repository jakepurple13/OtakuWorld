package com.programmersbox.kmpuiviews.tabs

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.di.navigationModule
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.NavInterceptor
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.navactions.TabSwitch
import com.programmersbox.telemetry.events.OpenedFrom
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TabNavigation3ActionsTest {
    private val r = Screen.RecentScreen
    private val nav = TabNavigation3Actions(r)

    private fun title(name: String) = Screen.DetailsScreen.Details(
        title = name,
        description = "d",
        url = "url-$name",
        imageUrl = "img-$name",
        source = "src",
    )

    @Test
    fun replaceDetailsSwapsTopOfBackStack() {
        val service = FakeApiService()
        fun model(name: String) = KmpItemModel(name, "d", "url-$name", "img-$name", service)
        nav.details(model("A"))
        nav.replaceDetails(model("B"))
        assertEquals(
            listOf(r, Screen.DetailsScreen.Details("B", "d", "url-B", "img-B", service.serviceName, OpenedFrom.OTHER)),
            nav.backStack.toList()
        )
    }

    @Test
    fun pushRecordsAndRebuildsBackStack() {
        nav.navigate(Screen.HistoryScreen)
        assertEquals(listOf(r, Screen.HistoryScreen), nav.history.entries)
        assertEquals(listOf(r, Screen.HistoryScreen), nav.backStack.toList())
    }

    @Test
    fun popBackStackStepsBackAndKeepsForward() {
        nav.navigate(Screen.HistoryScreen)
        nav.popBackStack()
        assertEquals(listOf(r), nav.backStack.toList())
        assertTrue(nav.history.canGoForward)
        nav.forward()
        assertEquals(listOf(r, Screen.HistoryScreen), nav.backStack.toList())
    }

    @Test
    fun settingsAndRecentNavigateInPlace() {
        nav.settings()
        nav.recent()
        assertEquals(listOf(r, Screen.Settings, r), nav.history.entries)
        nav.popBackStack()
        assertEquals(Screen.Settings, nav.history.current)
    }

    @Test
    fun navigatingBackToEarlierPageDoesNotDuplicateStackKeys() {
        nav.settings()
        nav.recent()
        assertEquals(listOf(Screen.Settings, r), nav.backStack.toList())
    }

    @Test
    fun interceptedPushRecordsNothing() {
        nav.interceptor = NavInterceptor { _, _ -> true }
        nav.navigate(Screen.FavoriteScreen)
        assertEquals(listOf(r), nav.history.entries)
    }

    @Test
    fun popToRouteJumps() {
        val a = title("A")
        val b = title("B")
        nav.navigate(a)
        nav.navigate(b)
        nav.popBackStack(a, inclusive = false)
        assertEquals(a, nav.history.current)
    }

    @Test
    fun homeRailSwitchesAreHistoryAndHighlightLatestRailPage() = runComposeUiTest {
        nav.homeScreenNavigate(r)
        nav.homeScreenNavigate(Screen.FavoriteScreen)
        nav.navigate(title("X"))
        assertEquals(listOf(r, Screen.FavoriteScreen, title("X")), nav.history.entries)
        var favorite: Boolean? = null
        var recent: Boolean? = null
        setContent {
            favorite = nav.currentDestination(Screen.FavoriteScreen)
            recent = nav.currentDestination(r)
        }
        waitForIdle()
        assertEquals(true, favorite)
        assertEquals(false, recent)
    }

    private val railKeys = setOf(r, Screen.FavoriteScreen, Screen.ExtensionListScreen)

    @Test
    fun freshHomeHighlightsRecent() = runComposeUiTest {
        var recent: Boolean? = null
        setContent { recent = nav.currentDestination(r) }
        waitForIdle()
        assertEquals(true, recent)
    }

    @Test
    fun restoredHistoryHighlightsRailPage() = runComposeUiTest {
        val home = TabNavigation3Actions(r, railKeys = railKeys)
        home.restoreHistory(listOf(r, Screen.FavoriteScreen, title("X")), 2)
        var favorite: Boolean? = null
        setContent { favorite = home.currentDestination(Screen.FavoriteScreen) }
        waitForIdle()
        assertEquals(true, favorite)
    }

    @Test
    fun onboardingToRecentKeepsRecentHighlighted() = runComposeUiTest {
        nav.toOnboarding()
        nav.onboardingToRecent()
        var recent: Boolean? = null
        setContent { recent = nav.currentDestination(r) }
        waitForIdle()
        assertEquals(true, recent)
    }

    @Test
    fun interceptedRailClickIsNotARailPage() = runComposeUiTest {
        // Favorites is in history but was not opened from the rail; an intercepted rail click must not make it one.
        nav.navigate(Screen.FavoriteScreen)
        nav.interceptor = NavInterceptor { _, _ -> true }
        nav.homeScreenNavigate(Screen.FavoriteScreen)
        var x: Boolean? = null
        setContent { x = nav.currentDestination(Screen.FavoriteScreen) }
        waitForIdle()
        assertEquals(false, x)
    }

    @Test
    fun railClickRecordsTabSwitch() {
        nav.homeScreenNavigate(Screen.FavoriteScreen)
        assertEquals(TabSwitch(r, Screen.FavoriteScreen), nav.navBackStack.lastTabSwitch)
        nav.navigate(title("X"))
        assertNull(nav.navBackStack.lastTabSwitch)
    }

    @Test
    fun backAndForwardAcrossRailPagesRecordTabSwitch() {
        nav.homeScreenNavigate(Screen.FavoriteScreen)
        nav.navigate(title("X"))
        nav.popBackStack()
        assertNull(nav.navBackStack.lastTabSwitch)
        nav.popBackStack()
        assertEquals(TabSwitch(Screen.FavoriteScreen, r), nav.navBackStack.lastTabSwitch)
        nav.forward()
        assertEquals(TabSwitch(r, Screen.FavoriteScreen), nav.navBackStack.lastTabSwitch)
        nav.jumpTo(0)
        assertEquals(TabSwitch(Screen.FavoriteScreen, r), nav.navBackStack.lastTabSwitch)
    }

    @Test
    fun onboardingToRecentResetsHistory() {
        nav.toOnboarding()
        nav.onboardingToRecent()
        assertEquals(listOf(r), nav.history.entries)
        assertFalse(nav.history.canGoBack)
    }

    @Test
    fun koinHomeNavIsTabNavigation() {
        val koin = koinApplication { modules(navigationModule, tabNavigationModule) }.koin
        assertTrue(koin.get<Navigation3Actions>() is TabNavigation3Actions)
        assertSame(koin.get<Navigation3Actions>(), koin.get<NavigationActions>())
    }
}
