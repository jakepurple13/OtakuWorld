package com.programmersbox.kmpuiviews.presentation.settings.appearance

import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.AppConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class XrSearchItemsTest {

    private fun items(isXrDevice: Boolean = true, appName: String = "AnimeWorld") =
        XrSearchItems(isXrDevice, AppConfig(appName, BuildType.NoFirebase, isDebug = false)).addSearchItems()

    @Test
    fun search_items_are_empty_on_phones() {
        assertTrue(items(isXrDevice = false).isEmpty())
    }

    @Test
    fun search_finds_xr_settings_on_a_headset() {
        val items = items()
        // Matched as SettingsSearchViewModel matches.
        fun search(query: String) = items
            .filter { item ->
                item.displayName.contains(query, ignoreCase = true) ||
                        item.keywords.any { it.contains(query, ignoreCase = true) }
            }
            .map { it.highlightKey }

        val all = listOf("xr_space", "xr_open_in", "xr_surroundings", "xr_dim_while_watching")
        assertEquals(all, search("headset"))
        assertEquals(all, search("full space"))
        assertEquals(listOf("xr_surroundings", "xr_dim_while_watching"), search("passthrough"))
        assertEquals(listOf("xr_dim_while_watching"), search("dim the room"))
        assertTrue(items.all { it.targetScreen == Screen.Settings.Appearance })
    }

    @Test
    fun only_animeworld_finds_the_dimmed_room() {
        listOf("MangaWorld", "NovelWorld").forEach { app ->
            assertEquals(listOf("xr_space", "xr_open_in", "xr_surroundings"), items(appName = app).map { it.highlightKey })
        }
    }

    @Test
    fun results_say_they_are_experimental_xr_headset_settings() {
        val names = items().map { it.displayName }

        assertTrue(names.all { "XR headset" in it && "Experimental" in it }, "$names")
        assertEquals(names.size, names.toSet().size)
    }
}
