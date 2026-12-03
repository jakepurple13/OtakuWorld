package com.programmersbox.kmpuiviews.settings

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.settings.search.DefaultSettingsItems
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsSearchRegistryTargetsTest {

    private val items = DefaultSettingsItems().addSearchItems()

    @Test
    fun noEntryTargetsMergedScreens() {
        val merged = setOf(Screen.DetailsSettings, Screen.OtherSettings, Screen.Settings.Colors)
        val offenders = items.filter { it.targetScreen in merged }.map { it.displayName }
        assertTrue(offenders.isEmpty(), "Entries still target merged screens: $offenders")
    }

    @Test
    fun colorEntriesTargetTheme() {
        val colorKeys = setOf("color_blindness", "use_palette", "swatch_type", "swatch_style")
        val colorEntries = items.filter { it.highlightKey in colorKeys }
        assertEquals(colorKeys, colorEntries.map { it.highlightKey }.toSet())
        colorEntries.forEach {
            assertEquals(Screen.ThemeSettings, it.targetScreen, it.displayName)
            assertEquals(listOf(Screen.Settings.Appearance, Screen.ThemeSettings), it.breadcrumb, it.displayName)
        }
    }
}
