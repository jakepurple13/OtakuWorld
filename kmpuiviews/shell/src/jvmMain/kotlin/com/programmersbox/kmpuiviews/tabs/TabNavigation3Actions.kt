package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.TabSwitch

/**
 * A desktop tab's navigation. Every navigation goes into [history], and the back stack shown is
 * rebuilt from it, so back and forward step through visited pages like a browser.
 */
class TabNavigation3Actions(start: NavKey, railKeys: Set<NavKey> = setOf(start)) : Navigation3Actions(start) {
    val history = TabHistory(start)

    // Pages opened from the home rail, for the rail highlight. Seeded so the start page highlights at launch.
    private val railKeys = railKeys.toMutableSet()

    /** The rail page the current history position sits under, the one the rail highlights. */
    private fun railPage(): NavKey? = history.entries.take(history.index + 1).lastOrNull { it in railKeys }

    /** Rebuilds the back stack; a change of [railPage] since [before] is passed on as the tab switch. */
    private fun sync(before: NavKey?) {
        val after = railPage()
        val switch = if (before != null && after != null && before != after) TabSwitch(before, after) else null
        navBackStack.replaceStack(history.backStack(), switch)
    }

    private inline fun change(block: () -> Unit) {
        val before = railPage()
        block()
        sync(before)
    }

    override fun push(key: NavKey) {
        record(key)
    }

    override fun replaceTop(key: NavKey) {
        if (interceptor?.intercept(this, key) == true) return
        change { history.replaceCurrent(key) }
    }

    /**
     * Returns false when the interceptor handled [key] and nothing was recorded. [rail] marks [key] as a rail page
     * before the back stack is rebuilt, so the switch to it is seen.
     */
    private fun record(key: NavKey, rail: Boolean = false): Boolean {
        if (interceptor?.intercept(this, key) == true) return false
        change {
            if (rail) railKeys += key
            history.push(key)
        }
        return true
    }

    fun forward() = change { history.forward() }

    fun jumpTo(index: Int) = change { history.jumpTo(index) }

    fun restoreHistory(entries: List<NavKey>, index: Int) = change { history.restore(entries, index) }

    override fun recent() = push(Screen.RecentScreen)

    override fun settings() = push(Screen.Settings)

    override fun <T : Any> homeScreenNavigate(nav: T) {
        if (nav is NavKey) record(nav, rail = true)
    }

    override fun toOnboarding() = push(Screen.OnboardingScreen)

    override fun <T : Any> clearBackStack(nav: T) {
        if (nav is NavKey) push(nav)
    }

    override fun onboardingToRecent() = change { history.reset(Screen.RecentScreen) }

    override fun popBackStack() = change { history.back() }

    override fun popBackStack(route: Any, inclusive: Boolean) {
        if (route !is NavKey) return
        change { history.popTo(route, inclusive) }
    }

    override fun remove(route: NavKey) = change { history.remove(route) }

    @Composable
    override fun currentDestination(screen: Screen): Boolean =
        screen == history.entries.take(history.index + 1).lastOrNull { it in railKeys }
}
