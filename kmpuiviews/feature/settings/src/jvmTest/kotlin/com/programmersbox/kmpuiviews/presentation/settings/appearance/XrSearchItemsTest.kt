package com.programmersbox.kmpuiviews.presentation.settings.appearance

import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class XrSearchItemsTest {

    @Test
    fun search_items_are_empty_on_phones() {
        assertTrue(XrSearchItems(isXrDevice = false).addSearchItems().isEmpty())
    }

    @Test
    fun search_finds_xr_settings_on_a_headset() {
        val items = XrSearchItems(isXrDevice = true).addSearchItems()
        // Matched as SettingsSearchViewModel matches.
        fun search(query: String) = items
            .filter { item ->
                item.displayName.contains(query, ignoreCase = true) ||
                        item.keywords.any { it.contains(query, ignoreCase = true) }
            }
            .map { it.highlightKey }

        assertEquals(listOf("xr_space", "xr_open_in", "xr_surroundings"), search("headset"))
        assertEquals(listOf("xr_space", "xr_open_in", "xr_surroundings"), search("full space"))
        assertEquals(listOf("xr_surroundings"), search("passthrough"))
        assertTrue(items.all { it.targetScreen == Screen.Settings.Appearance })
    }

    @Test
    fun results_say_they_are_experimental_xr_headset_settings() {
        val names = XrSearchItems(isXrDevice = true).addSearchItems().map { it.displayName }

        assertTrue(names.all { "XR headset" in it && "Experimental" in it }, "$names")
        assertEquals(names.size, names.toSet().size)
    }
}
