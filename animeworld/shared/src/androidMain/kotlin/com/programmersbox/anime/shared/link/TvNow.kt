package com.programmersbox.anime.shared.link

import android.util.Log
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.CastUiState
import com.programmersbox.anime.shared.cast.PlaybackTargets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import org.koin.compose.koinInject

/** What a linked TV plays for this phone. Null if it plays nothing, or can't be reached. */
@Composable
internal fun PlaybackTargets.playingOnTv(): Pair<String, CastUiState>? {
    val tvId by chosenTv.collectAsStateWithLifecycle()
    val state by tvState.collectAsStateWithLifecycle()
    val isPlaying = state.connection == CastConnection.Connected && !state.isLost && state.durationMs > 0
    return tvId?.takeIf { isPlaying }?.let { it to state }
}

internal fun LinkedTvs.orNone(): Flow<List<LinkedTv>> = tvs.catch {
    Log.w("LinkedTvs", "The linked TVs can't be read", it)
    emit(emptyList())
}.flowOn(Dispatchers.IO)

/** The TV to show first: the one this phone is busy with, then one that is open, then the one used last. */
internal fun mainTv(tvs: List<LinkedTv>, busyWith: List<String?>, openTvs: List<LinkedTv>): LinkedTv? =
    (busyWith.filterNotNull() + openTvs.map { it.deviceId }).firstNotNullOfOrNull { id -> tvs.find { it.deviceId == id } }
        ?: tvs.firstOrNull()

internal fun CastUiState.nowPlaying(): String {
    val title = episodeName ?: showTitle ?: "an episode"
    return if (playing) "Playing $title" else "Paused: $title"
}

/** The line below "TV" in the settings. */
internal fun tvSummary(tv: LinkedTv?, status: LinkStatus, openTvs: List<LinkedTv>, playing: CastUiState?): String = when {
    tv == null -> "Link a TV to set it up, play and type on it"
    playing != null -> playing.nowPlaying()
    isUnknownTo(tv, status) -> "Scan the code of ${tv.name} again"
    isOpen(tv, status, openTvs) -> "${tv.name} is open"
    else -> "${tv.name} isn't open on this Wi-Fi"
}

@Composable
fun TvSummary(
    link: TvLink = koinInject(),
    linkedTvs: LinkedTvs = koinInject(),
    targets: PlaybackTargets = koinInject(),
) {
    // Null until they are read
    val tvs by remember(linkedTvs) { linkedTvs.orNone() }.collectAsStateWithLifecycle(null)
    val status by remember(link) { link.status.calm() }.collectAsStateWithLifecycle(link.status.value)
    // These need no search, which would go on for as long as the settings are open
    val openTvs by link.knownTvs.collectAsStateWithLifecycle()
    val playing = targets.playingOnTv()
    val tv = mainTv(tvs.orEmpty(), listOf(playing?.first, status.tv?.deviceId), openTvs)
    Text(
        if (tvs == null) "" else tvSummary(tv, status, openTvs, playing?.second?.takeIf { playing.first == tv?.deviceId }),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
