package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandlerObject

/** How large the screen is in Full Space. */
enum class ScreenSize { Small, Medium, Large }

val playerScreenSize = DataStoreHandlerObject(
    key = stringPreferencesKey("player_screen_size"),
    defaultValue = ScreenSize.Medium,
    mapToType = { name -> ScreenSize.entries.firstOrNull { it.name == name } },
    mapToKey = { it.name },
)

/** Whether the episodes show beside the screen in Full Space. */
val playerSidePanel = DataStoreHandlerObject(
    key = booleanPreferencesKey("player_side_panel"),
    defaultValue = true,
    mapToType = { it },
    mapToKey = { it },
)
