package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandlerObject

enum class Space { Home, Full }

enum class Surroundings { MyRoom, Virtual }

/** The headset's space and surroundings. */
@Stable
interface SpaceController {
    val space: Space
    val surroundings: Surroundings
    val switching: Boolean
    fun enterFullSpace()
    fun exitFullSpace()

    // An implementation can't back surroundings with a property setter: it would clash with this on the JVM.
    fun setSurroundings(value: Surroundings)
}

/** Null without XR. */
val LocalSpaceController = staticCompositionLocalOf<SpaceController?> { null }

/** The space asked for at launch. */
val xrOpenIn = DataStoreHandlerObject(
    key = stringPreferencesKey("xr_open_in"),
    defaultValue = Space.Home,
    mapToType = { name -> Space.entries.firstOrNull { it.name == name } },
    mapToKey = { it.name },
)

val xrSurroundings = DataStoreHandlerObject(
    key = stringPreferencesKey("xr_surroundings"),
    defaultValue = Surroundings.MyRoom,
    mapToType = { name -> Surroundings.entries.firstOrNull { it.name == name } },
    mapToKey = { it.name },
)

/**
 * Whether "My room" gets darker while an episode plays. Only [applySurroundings] goes by it, and only AnimeWorld has it in
 * its settings.
 */
val xrDimWhileWatching = DataStoreHandlerObject(
    key = booleanPreferencesKey("xr_dim_while_watching"),
    defaultValue = true,
    mapToType = { it },
    mapToKey = { it },
)
