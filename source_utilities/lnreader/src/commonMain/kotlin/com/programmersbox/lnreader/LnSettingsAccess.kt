package com.programmersbox.lnreader

import kotlinx.serialization.json.JsonElement

/** Reads and changes the settings of installed plugins, by the `serviceName` of their source. */
interface LnSettingsAccess {
    /** The settings with their current values. Null when the source is not an installed, trusted plugin. */
    fun settings(serviceName: String): List<LnPluginSetting>?

    /** Saves [value] for a setting that the plugin declares. The plugin's next call sees it. */
    suspend fun save(serviceName: String, key: String, value: JsonElement)
}
