package com.programmersbox.animeworldtv.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * What the user is busy with, for what opens by itself and mustn't cover it.
 *
 * @param patience how long this app may be behind another one, or in the background, until nobody is expected anymore
 */
class TvFront(
    private val navigation: Navigation3Actions,
    private val loader: EpisodeLoader,
    private val patience: Duration = 9.minutes,
) {
    private val isResumed = MutableStateFlow(false)

    /** How many text panels are open. */
    var textPanels by mutableIntStateOf(0)

    /** An episode plays, or is about to. A cancelled one can stay with the loader for a while. */
    private val isWatching: Boolean
        get() = navigation.backStack.lastOrNull() is VideoScreen ||
            loader.state?.action == EpisodeAction.Play && loader.loadNumber != loader.cancelledLoad

    /** No page may open by itself now. */
    val isBusy: Boolean get() = isWatching || textPanels > 0

    fun follow(lifecycle: Lifecycle) = lifecycle.addObserver(
        LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed.value = true
                Lifecycle.Event.ON_PAUSE -> isResumed.value = false
                else -> Unit
            }
        }
    )

    /** Suspends while [isBusy]. */
    suspend fun awaitFree() {
        snapshotFlow { isBusy }.first { !it }
    }

    /**
     * Returns when a prompt of Android may open: this app is in front, and no video plays. False if the app stays away for too
     * long. Only paused is away too: Android's settings open as a panel at the side, and the Back that is meant for them would
     * refuse what the prompt asks.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun awaitPrompt(): Boolean = combine(isResumed, snapshotFlow { isWatching }, ::Pair)
        .transformLatest { (isResumed, isWatching) ->
            if (!isResumed) {
                delay(patience)
                emit(false)
            } else if (!isWatching) {
                emit(true)
            }
        }
        .first()
}
