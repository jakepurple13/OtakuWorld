package com.programmersbox.kmpuiviews.presentation.settings.search

import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.Screen

// TODO: compile after Task 5 — Screen.Settings.* keys (Appearance, Library, etc.) are added there
object SettingsScreenDisplayNames {

    fun displayNameFor(screen: NavKey): String = when (screen) {
        // Existing screens
        Screen.ThemeSettings -> "Theme & Colors"
        Screen.DetailsSettings -> "Content & Reading"
        Screen.NotificationsSettings -> "Notifications"
        Screen.SecuritySettings -> "App lock"
        Screen.MoreSettings -> "Backup & Restore"
        Screen.AccountInfo -> "Account"
        Screen.WorkerInfoScreen -> "Background work"
        Screen.ExceptionScreen -> "Exceptions"
        Screen.PrereleaseScreen -> "Pre-release Builds"
        Screen.ColorHelper -> "Color Helper"
        Screen.TipsScreen -> "Tips & Gestures"
        Screen.IncognitoScreen -> "Incognito Sources"
        Screen.UpdateSourcesSettings -> "Update Sources"
        Screen.DebugScreen -> "Debug Menu"
        Screen.DebugScreen.NavMap -> "Navigation map"
        Screen.OtherSettings -> "Content & Reading"
        Screen.DailyOverview.Settings -> "Daily overview"
        // New Screen.Settings.* keys — added in Task 5
        Screen.Settings -> "Settings"
        Screen.Settings.Library -> "Library"
        Screen.Settings.Discover -> "Discover"
        Screen.Settings.Sources -> "Sources & Extensions"
        Screen.Settings.Integrations -> "Integrations"
        Screen.Settings.Translation -> "Translation"
        Screen.Settings.Appearance -> "Appearance"
        Screen.Settings.Colors -> "Theme & Colors"
        Screen.Settings.Behavior -> "Behavior"
        Screen.Settings.Layout -> "Layout"
        Screen.Settings.ContentReading -> "Content & Reading"
        Screen.Settings.PrivacySecurity -> "Privacy & Security"
        Screen.Settings.Data -> "Data Management"
        Screen.Settings.About -> "About"
        Screen.Settings.Diagnostics -> "Diagnostics"
        Screen.Settings.Developer -> "Developer"
        else -> screen::class.simpleName ?: "Unknown"
    }

    fun breadcrumbText(breadcrumb: List<NavKey>): String =
        breadcrumb.joinToString(" > ") { displayNameFor(it) }
}
