package com.programmersbox.kmpuiviews.presentation.settings.appearance

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.sharedtools.SearchRegistryItem
import com.programmersbox.sharedtools.SettingSearchItem

/** Settings search entries for the "XR headset" group in Appearance. */
class XrSearchItems(private val isXrDevice: Boolean) : SearchRegistryItem {
    override fun addSearchItems(): List<SettingSearchItem> = if (!isXrDevice) emptyList() else listOf(
        item("Space", listOf("xr", "headset", "home space", "full space"), "xr_space"),
        item("Open in", listOf("xr", "headset", "home space", "full space", "launch", "startup"), "xr_open_in"),
        item("Surroundings", listOf("xr", "headset", "full space", "passthrough", "my room", "virtual"), "xr_surroundings"),
    )

    private fun item(name: String, keywords: List<String>, highlightKey: String) = SettingSearchItem(
        // A result shows its name and "Appearance", so the name has to say the rest.
        displayName = "XR headset: $name (Experimental)",
        keywords = keywords,
        breadcrumb = listOf(Screen.Settings.Appearance),
        targetScreen = Screen.Settings.Appearance,
        highlightKey = highlightKey,
    )
}
