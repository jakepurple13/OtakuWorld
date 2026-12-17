package com.programmersbox.kmpuiviews.settings

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.settings.search.DefaultSettingsItems
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsSearchRegistryTargetsTest {

    private val items = DefaultSettingsItems().addSearchItems()

    @Test
    fun everyEntryHasADestinationAndBreadcrumb() {
        assertTrue(items.isNotEmpty())
        val broken = items.filter { it.displayName.isBlank() || it.breadcrumb.isEmpty() }.map { it.displayName }
        assertTrue(broken.isEmpty(), "Entries missing a name or breadcrumb: $broken")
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

    @Test
    fun detailsErrorAutoSearchTargetsBehavior() {
        val entry = items.single { it.highlightKey == "details_error_auto_search" }
        assertEquals(Screen.Settings.Behavior, entry.targetScreen)
        assertEquals(listOf(Screen.Settings.Behavior), entry.breadcrumb)
    }
}
