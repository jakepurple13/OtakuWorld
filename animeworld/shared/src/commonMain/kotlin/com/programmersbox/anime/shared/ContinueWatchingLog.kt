package com.programmersbox.anime.shared

import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.time.Clock

sealed interface ContinueChange {
    data class Save(val row: ContinueWatching) : ContinueChange
    data class Remove(val itemUrl: String) : ContinueChange
}

/** Null when there is nothing to save, because the length is unknown. */
fun continueChange(playing: NowPlaying, positionMs: Long, durationMs: Long, nowMs: Long): ContinueChange? {
    if (durationMs <= 0) return null
    val (show, episode) = playing
    // The same 90% that marks an episode as watched
    val finished = positionMs * 10 >= durationMs * 9
    val toContinue = if (finished) show.nextEpisode(episode.url) ?: return ContinueChange.Remove(show.url) else episode
    return ContinueChange.Save(
        ContinueWatching(
            itemUrl = show.url,
            source = show.source.serviceName,
            title = show.title,
            imageUrl = show.imageUrl,
            episodeUrl = toContinue.url,
            episodeName = toContinue.name,
            positionMs = if (finished) 0 else positionMs,
            durationMs = if (finished) 0 else durationMs,
            time = nowMs,
        )
    )
}

/**
 * Keeps the episode to continue with for each show. Nothing in incognito.
 *
 * @param maxShows how many shows to keep, those that were watched last. Null for all.
 */
class ContinueWatchingLog(
    private val historyDao: HistoryDao,
    private val favoritesRepository: FavoritesRepository,
    private val maxShows: Int? = null,
) {
    private class Report(val playing: NowPlaying, val positionMs: Long, val durationMs: Long, val timeMs: Long)

    private val reports = Channel<Report>(Channel.UNLIMITED)

    init {
        // Its own scope, because the player is often gone before the last report is written
        CoroutineScope(Dispatchers.IO).launch {
            for (report in reports) {
                // One failed write must not stop the later ones
                runCatching { write(report) }.onFailure { if (it is CancellationException) throw it }
            }
        }
    }

    /** Saved in the order of the calls, also after the player is gone. */
    fun save(playing: NowPlaying, positionMs: Long, durationMs: Long) {
        reports.trySend(Report(playing, positionMs, durationMs, Clock.System.now().toEpochMilliseconds()))
    }

    private suspend fun write(report: Report) {
        val show = report.playing.show
        if (favoritesRepository.isIncognito(show.source.serviceName) || favoritesRepository.isIncognito(show.url)) return
        when (val change = continueChange(report.playing, report.positionMs, report.durationMs, report.timeMs)) {
            is ContinueChange.Save -> if (maxShows == null) {
                historyDao.saveContinueWatching(change.row)
            } else {
                historyDao.saveNewestContinueWatching(change.row, maxShows)
            }
            is ContinueChange.Remove -> historyDao.deleteContinueWatching(change.itemUrl)
            null -> Unit
        }
    }
}
