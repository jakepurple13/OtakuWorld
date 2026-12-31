package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.runtime.Stable
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.episodeload.EpisodeLoadState
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.isStopping
import com.programmersbox.kmpmodels.KmpChapterModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The show that is [playing], to pick another episode of it beside the screen.
 *
 * @param open opens an episode as Details does, and suspends until that is done
 */
@Stable
internal class PlayerEpisodes(
    val playing: NowPlaying,
    private val loader: EpisodeLoader,
    private val scope: CoroutineScope,
    private val open: suspend (KmpChapterModel) -> Unit,
) {
    val listState = episodeListState(playing.show, playing.episode)

    /** The episode that the loader is busy with, whoever asked for it. Another one can't load until then. */
    val loading: EpisodeLoadState? get() = loader.state

    /** Whether that one was cancelled. */
    val isStopping: Boolean get() = loader.isStopping

    private var job: Job? = null

    /** Does nothing while another one loads. */
    fun play(episode: KmpChapterModel) {
        // The loader is only busy a moment after the first of two quick picks
        if (loader.isBusy || job?.isActive == true) return
        job = scope.launch { open(episode) }
    }
}
