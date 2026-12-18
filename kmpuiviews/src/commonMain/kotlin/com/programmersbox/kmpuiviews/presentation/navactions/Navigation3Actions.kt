package com.programmersbox.kmpuiviews.presentation.navactions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.sharedcomponents.Navigator
import net.thauvin.erik.urlencoder.UrlEncoderUtil

/**
 * Sees every push before it happens. Returning `true` means the interceptor handled the navigation
 * and nothing is pushed.
 */
fun interface NavInterceptor {
    fun intercept(from: Navigation3Actions, key: NavKey): Boolean
}

open class Navigation3Actions(startKey: NavKey = Screen.RecentScreen) : NavigationActions, Navigator {

    var interceptor: NavInterceptor? = null

    val navBackStack = TopLevelBackStack<NavKey>(
        startKey,
        linkedMapOf(
            startKey to mutableStateListOf(startKey),
        )
    )

    protected open fun push(key: NavKey) {
        if (interceptor?.intercept(this, key) == true) return
        navBackStack.add(key)
    }

    protected open fun replaceTop(key: NavKey) {
        if (interceptor?.intercept(this, key) == true) return
        navBackStack.removeLast()
        navBackStack.add(key)
    }

    val backStack by derivedStateOf { navBackStack.backStack }

    override fun recent() {
        navBackStack.addTopLevel(Screen.RecentScreen)
    }

    override fun details(
        title: String,
        description: String,
        url: String,
        imageUrl: String,
        source: String,
        from: String,
    ) {
        push(
            Screen.DetailsScreen.Details(
                title = title,
                description = description,
                url = UrlEncoderUtil.encode(url),
                imageUrl = UrlEncoderUtil.encode(imageUrl),
                source = source,
                from = from,
            )
        )
    }

    override fun details(model: KmpItemModel, from: String) {
        push(detailsKey(model, from))
    }

    override fun replaceDetails(model: KmpItemModel, from: String) {
        replaceTop(detailsKey(model, from))
    }

    private fun detailsKey(model: KmpItemModel, from: String) = Screen.DetailsScreen.Details(
        title = model.title.ifEmpty { "NA" },
        description = model.description.ifEmpty { "NA" },
        url = model.url.let { UrlEncoderUtil.encode(it) },
        imageUrl = model.imageUrl.let { UrlEncoderUtil.encode(it) },
        source = model.source.serviceName,
        from = from,
    )

    override fun onboarding() {
        push(Screen.OnboardingScreen)
    }

    override fun all() {
        push(Screen.AllScreen)
    }

    override fun scanQrCode() {
        push(Screen.ScanQrCodeScreen)
    }

    override fun webView(url: String) {
        push(Screen.WebViewScreen(url))
    }

    override fun incognito() {
        push(Screen.IncognitoScreen)
    }

    override fun extensionList() {
        push(Screen.ExtensionListScreen)
    }

    override fun settings() {
        navBackStack.addTopLevel(Screen.Settings)
    }

    override fun globalSearch(searchText: String?) {
        push(Screen.GlobalSearchScreen(searchText))
    }

    override fun sourceSearch(serviceName: String, query: String) {
        push(Screen.SourceSearchScreen(serviceName, query))
    }

    override fun customList() {
        push(Screen.CustomListScreen)
    }

    override fun customList(customList: CustomList) {
        push(Screen.CustomListScreen.CustomListItem(customList.item.uuid))
    }

    override fun history() {
        push(Screen.HistoryScreen)
    }

    override fun favorites() {
        push(Screen.FavoriteScreen)
    }

    override fun notifications() {
        push(Screen.NotificationScreen)
    }

    override fun debug() {
        push(Screen.DebugScreen)
    }

    override fun downloadInstall() {
        push(Screen.DownloadInstallScreen)
    }

    override fun order() {
        push(Screen.OrderScreen)
    }

    override fun general() {
        push(Screen.GeneralSettings)
    }

    override fun appUpdate(startDownload: Boolean) {
        push(Screen.AppUpdate(startDownload))
    }

    override fun whatsNewAfterUpdate() {
        push(Screen.WhatsNewAfterUpdate)
    }

    override fun moreInfo() {
        push(Screen.MoreInfoSettings)
    }

    override fun moreSettings() {
        push(Screen.MoreSettings)
    }

    override fun accountInfo() {
        push(Screen.AccountInfo)
    }

    override fun security() {
        push(Screen.SecuritySettings)
    }

    override fun prerelease() {
        push(Screen.PrereleaseScreen)
    }

    override fun notificationsSettings() {
        push(Screen.NotificationsSettings)
    }

    override fun otherSettings() {
        push(Screen.Settings.ContentReading)
    }

    override fun workerInfo() {
        push(Screen.WorkerInfoScreen)
    }

    override fun releaseNotes() {
        push(Screen.ReleaseNotesScreen)
    }

    override fun releaseNotesDetail(version: String) {
        val key = Screen.ReleaseNotesDetail(version)
        // Side-by-side shows the list beside the detail, so a version tap swaps the detail instead of stacking.
        if (navBackStack.backStack.lastOrNull() is Screen.ReleaseNotesDetail) replaceTop(key) else push(key)
    }

    override fun about() {
        push(Screen.AboutScreen)
    }

    override fun bookmarks() {
        push(Screen.BookmarkScreen)
    }

    override fun notes() {
        push(Screen.NotesScreen)
    }

    override fun noteDetail(itemUrl: String) {
        push(Screen.NotesScreen.Detail(itemUrl))
    }

    override fun dictionary() {
        push(Screen.DictionaryScreen)
    }

    override fun dictionaryDetail(id: Long) {
        push(Screen.DictionaryScreen.Detail(id))
    }

    override fun dictionaryForm(id: Long?) {
        push(Screen.DictionaryScreen.Form(id))
    }

    override fun library() = navigate(Screen.Settings.Library)
    override fun discover() = navigate(Screen.Settings.Discover)
    override fun sources() = navigate(Screen.Settings.Sources)
    override fun integrations() = navigate(Screen.Settings.Integrations)
    override fun translationSettings() = navigate(Screen.Settings.Translation)
    override fun translationModels() = navigate(Screen.Settings.TranslationModels)
    override fun appearance() = navigate(Screen.Settings.Appearance)
    override fun colors() = navigate(Screen.ThemeSettings)
    override fun behaviorSettings() = navigate(Screen.Settings.Behavior)
    override fun layout() = navigate(Screen.Settings.Layout)
    override fun contentReading() = navigate(Screen.Settings.ContentReading)
    override fun privacySecurity() = navigate(Screen.Settings.PrivacySecurity)
    override fun dataManagement() = navigate(Screen.Settings.Data)
    override fun aboutSettings() = navigate(Screen.Settings.About)
    override fun diagnostics() = navigate(Screen.Settings.Diagnostics)
    override fun developer() = navigate(Screen.Settings.Developer)

    override fun importList(uri: String) {
        push(Screen.ImportListScreen(uri = uri))
    }

    override fun importFullList(uri: String) {
        push(Screen.ImportFullListScreen(uri = uri))
    }

    override fun popBackStack() {
        navBackStack.removeLast()//removeLastOrNull()
    }

    override fun popBackStack(route: Any, inclusive: Boolean) {
        if (route is NavKey) navBackStack.popTo(route, inclusive)
    }

    override fun <T : Any> navigate(nav: T) {
        when (nav) {
            is NavKey -> push(nav)
        }
    }

    // Same destination type on top; route fields like `from` do not make it a different screen
    override fun isOnTop(key: NavKey): Boolean = navBackStack.backStack.lastOrNull()?.let { it::class == key::class } == true

    override fun onboardingToRecent() {
        navBackStack.removeTopLevel(Screen.OnboardingScreen)
        navBackStack.addTopLevel(Screen.RecentScreen)
    }

    override fun toOnboarding() {
        navBackStack.addTopLevel(Screen.OnboardingScreen)
    }

    override fun <T : Any> homeScreenNavigate(nav: T) {
        //navigate(nav)
        if (nav is NavKey) navBackStack.addTopLevel(nav)
    }

    override fun <T : Any> clearBackStack(nav: T) {
        if (nav is NavKey) {
            navBackStack.add(nav)
            val size = navBackStack.backStack.size - 1
            repeat(size) {
                if (navBackStack.backStack.size > 1) {
                    navBackStack.backStack.removeFirstOrNull()
                }
            }
            //push(nav)
        }
    }

    @Composable
    override fun currentDestination(screen: Screen): Boolean {
        //return navBackStack.lastOrNull() == screen
        return navBackStack.contains(screen)
    }

    override fun remove(route: NavKey) {
        navBackStack.removeFromAll(route)
    }

    override fun navigateTo(key: NavKey) {
        navigate(key)
    }

    override fun onBack() {
        popBackStack()
    }

    override fun toCustomList() {
        customList()
    }

    override fun toGlobalSearch(query: String) {
        globalSearch(query)
    }
}

/** A change of the top-level tab, from [from] to [to]. */
data class TabSwitch(val from: NavKey, val to: NavKey)

class TopLevelBackStack<T : NavKey>(
    private val startKey: T, // Added 'private val' so we can reference it
    startingKeys: LinkedHashMap<T, SnapshotStateList<T>>,
) {

    // Maintain a stack for each top level route
    private var topLevelStacks: LinkedHashMap<T, SnapshotStateList<T>> = startingKeys

    // Expose the current top level route for consumers
    var topLevelKey by mutableStateOf(startKey)
        private set

    // Expose the back stack so it can be rendered by the NavDisplay
    val backStack = mutableStateListOf(startKey)

    /**
     * The tab switch made by the latest change, or null when it stayed on one tab. Plain var, not
     * snapshot state: transition lambdas read it while the back stack change is being applied.
     */
    var lastTabSwitch: TabSwitch? = null
        private set

    /** The tab switch that popping the current page would make, or null when it would not switch. */
    fun peekBackTabSwitch(): TabSwitch? {
        if (topLevelKey == startKey || topLevelStacks[topLevelKey]?.size != 1) return null
        val keys = topLevelStacks.keys.toList()
        val previous = keys.getOrNull(keys.lastIndex - 1) ?: return null
        return TabSwitch(topLevelKey, previous)
    }

    private fun recordTabSwitch(before: T) {
        lastTabSwitch = if (before != topLevelKey) TabSwitch(before, topLevelKey) else null
    }

    fun contains(key: T) = topLevelStacks[topLevelKey]?.contains(key) == true || topLevelKey == key

    private fun updateBackStack() =
        backStack.apply {
            clear()
            addAll(topLevelStacks.flatMap { it.value })
        }

    fun addTopLevel(key: T) {
        val before = topLevelKey
        if (key == startKey) {
            // When returning to the home screen (root), clear all other top-level
            // histories so it acts as the absolute base of the navigation stack.
            topLevelStacks.clear()
            topLevelStacks[key] = mutableStateListOf(key)
        } else {
            // If the top level doesn't exist, add it
            if (topLevelStacks[key] == null) {
                topLevelStacks[key] = mutableStateListOf(key)
            } else {
                // Otherwise just move it to the end of the stacks
                topLevelStacks.apply {
                    remove(key)?.let { put(key, it) }
                }
            }
        }
        topLevelKey = key
        recordTabSwitch(before)
        updateBackStack()
    }

    /**
     * Replaces every stack with one stack under the start key holding [keys]. The caller tracks its own tabs, so it
     * passes the [switch] this change makes.
     */
    fun replaceStack(keys: List<T>, switch: TabSwitch? = null) {
        topLevelStacks.clear()
        topLevelStacks[startKey] = mutableStateListOf<T>().apply { addAll(keys) }
        topLevelKey = startKey
        lastTabSwitch = switch
        updateBackStack()
    }

    fun removeTopLevel(key: T) {
        val before = topLevelKey
        topLevelStacks.remove(key)
        recordTabSwitch(before)
        updateBackStack()
    }

    fun add(key: T) {
        topLevelStacks[topLevelKey]?.add(key)
        lastTabSwitch = null
        updateBackStack()
    }

    fun removeLast() {
        // Prevent popping the root if it's the last item left
        if (topLevelKey == startKey && topLevelStacks[topLevelKey]?.size == 1) {
            return
        }

        val before = topLevelKey
        val removedKey = topLevelStacks[topLevelKey]?.removeLastOrNull()

        // If the removed key was a top level key, remove the associated top level stack
        topLevelStacks.remove(removedKey)

        // Safety fallback: If the map somehow becomes completely empty, restore the root
        if (topLevelStacks.isEmpty()) {
            topLevelStacks[startKey] = mutableStateListOf(startKey)
        }

        topLevelKey = topLevelStacks.keys.last()
        recordTabSwitch(before)
        updateBackStack()
    }

    /**
     * Pops everything above the last [key], and [key] itself when [inclusive]. Top-level stacks
     * opened after the one holding [key] are dropped. Does nothing when [key] is not on the stack,
     * and never removes the root.
     */
    fun popTo(key: T, inclusive: Boolean) {
        val entries = topLevelStacks.entries.toList()
        val stackIndex = entries.indexOfLast { key in it.value }
        if (stackIndex == -1) return
        val before = topLevelKey
        val (stackKey, stack) = entries[stackIndex]
        var from = stack.lastIndexOf(key) + if (inclusive) 0 else 1
        if (stackKey == startKey) from = from.coerceAtLeast(1)

        entries.drop(stackIndex + 1).forEach { topLevelStacks.remove(it.key) }
        if (from == 0) {
            topLevelStacks.remove(stackKey)
        } else if (from < stack.size) {
            stack.removeRange(from, stack.size)
        }

        if (topLevelStacks.isEmpty()) {
            topLevelStacks[startKey] = mutableStateListOf(startKey)
        }

        topLevelKey = topLevelStacks.keys.last()
        recordTabSwitch(before)
        updateBackStack()
    }

    fun removeFromAll(navKey: NavKey) {
        topLevelStacks.forEach {
            it.value.removeAll { it == navKey }
        }
        lastTabSwitch = null
        updateBackStack()
    }
}
