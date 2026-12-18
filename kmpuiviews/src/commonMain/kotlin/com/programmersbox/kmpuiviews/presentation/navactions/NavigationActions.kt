package com.programmersbox.kmpuiviews.presentation.navactions

import androidx.compose.runtime.Composable
import com.programmersbox.telemetry.events.OpenedFrom
import androidx.navigation3.runtime.NavKey
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.Screen


interface NavigationActions {
    fun recent()
    fun details(
        title: String,
        description: String,
        url: String,
        imageUrl: String,
        source: String,
        from: String = OpenedFrom.OTHER,
    )

    fun details(model: KmpItemModel, from: String = OpenedFrom.OTHER)

    /** Opens [model]'s details in place of the current screen. */
    fun replaceDetails(model: KmpItemModel, from: String = OpenedFrom.OTHER) = details(model, from)

    fun onboarding()
    fun all()
    fun scanQrCode()
    fun webView(url: String)
    fun incognito()
    fun extensionList()
    fun settings()
    fun globalSearch(searchText: String? = null)
    fun sourceSearch(serviceName: String, query: String)
    fun customList()
    fun customList(customList: CustomList)
    fun history()
    fun favorites()
    fun notifications()
    fun debug()
    fun downloadInstall()
    fun order()
    fun general()
    fun moreInfo()
    fun appUpdate(startDownload: Boolean = false)
    fun whatsNewAfterUpdate()
    fun moreSettings()
    fun security()
    fun accountInfo()
    fun prerelease()
    fun notificationsSettings()
    fun otherSettings()
    fun workerInfo()
    fun releaseNotes()
    fun releaseNotesDetail(version: String)
    fun about()
    fun importList(uri: String)
    fun importFullList(uri: String)
    fun popBackStack()
    fun remove(route: NavKey)
    fun popBackStack(route: Any, inclusive: Boolean)
    fun <T : Any> navigate(nav: T)

    /** True when [key] is the entry on top of the back stack. */
    fun isOnTop(key: NavKey): Boolean = false
    fun <T : Any> clearBackStack(nav: T)

    fun <T : Any> homeScreenNavigate(nav: T)
    fun onboardingToRecent()
    fun toOnboarding()
    fun bookmarks()
    fun notes()
    fun noteDetail(itemUrl: String)
    fun dictionary()
    fun dictionaryDetail(id: Long)
    fun dictionaryForm(id: Long? = null)

    fun library()
    fun discover()
    fun sources()
    fun integrations()
    fun translationSettings()
    fun translationModels()
    fun navigateTo(key: NavKey)
    fun appearance()
    fun colors()
    fun behaviorSettings()
    fun layout()
    fun contentReading()
    fun privacySecurity()
    fun dataManagement()
    fun aboutSettings()
    fun diagnostics()
    fun developer()

    @Composable
    fun currentDestination(screen: Screen): Boolean
}