package com.programmersbox.kmpuiviews.settings

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.settings.search.SettingsScreenDisplayNames
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsScreenDisplayNamesTest {

    @Test
    fun breadcrumbTextJoinsWithArrow() {
        val result = SettingsScreenDisplayNames.breadcrumbText(
            listOf(Screen.Settings.Appearance, Screen.ThemeSettings)
        )
        assertEquals("Appearance > Theme & Colors", result)
    }

    @Test
    fun breadcrumbTextSingleEntry() {
        val result = SettingsScreenDisplayNames.breadcrumbText(
            listOf(Screen.Settings.Appearance)
        )
        assertEquals("Appearance", result)
    }

    @Test
    fun breadcrumbTextEmpty() {
        assertEquals("", SettingsScreenDisplayNames.breadcrumbText(emptyList()))
    }

    @Test
    fun displayNameForKnownScreens() {
        assertEquals("Theme & Colors", SettingsScreenDisplayNames.displayNameFor(Screen.ThemeSettings))
        assertEquals("Notifications", SettingsScreenDisplayNames.displayNameFor(Screen.NotificationsSettings))
        assertEquals("Backup & Restore", SettingsScreenDisplayNames.displayNameFor(Screen.MoreSettings))
        assertEquals("Daily overview", SettingsScreenDisplayNames.displayNameFor(Screen.DailyOverview.Settings))
    }

    @Test
    fun displayNamesForMergedScreens() {
        assertEquals("Theme & Colors", SettingsScreenDisplayNames.displayNameFor(Screen.ThemeSettings))
        assertEquals("Theme & Colors", SettingsScreenDisplayNames.displayNameFor(Screen.Settings.Colors))
        assertEquals("Content & Reading", SettingsScreenDisplayNames.displayNameFor(Screen.DetailsSettings))
        assertEquals("Content & Reading", SettingsScreenDisplayNames.displayNameFor(Screen.OtherSettings))
    }
}
