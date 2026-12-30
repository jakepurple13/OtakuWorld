package com.programmersbox.anime.shared.episodeload

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * How long a load beside a player stays out of the app window. A source that answers within it switches episodes without
 * the window ever changing. The list of episodes shows that something loads meanwhile.
 */
internal val QuickLoad = 500.milliseconds

/** Whether a load that started beside a player has to show in the app window by now: it takes long, or it asks the user. */
@Composable
fun EpisodeLoader.needsWindow(): Boolean {
    var waited by remember(loadNumber) { mutableStateOf(false) }
    val shows = showsInWindow
    LaunchedEffect(loadNumber, shows) {
        if (!shows) return@LaunchedEffect
        delay(QuickLoad)
        waited = true
    }
    return shows && (waited || asksUser)
}
