package com.programmersbox.animeworldtv.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.isWatching
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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

    /** An episode plays, or is about to. */
    private val isWatching: Boolean get() = loader.isWatching(navigation.backStack.lastOrNull())

    /** [isWatching] as it changes. */
    val watching: Flow<Boolean> = snapshotFlow { isWatching }

    /** No page may open by itself now. */
    val isBusy: Boolean get() = isWatching || textPanels > 0

    /** A page of Android may open now: this app is in front, and the user isn't busy. On any thread. */
    val isFree: Boolean get() = isFreeUnless { isBusy }

    /** As [isFree], for what has another idea of [isBusy]. */
    internal fun isFreeUnless(isBusy: () -> Boolean): Boolean {
        // All of one moment, or a page that goes meanwhile could be read after it is gone
        val now = Snapshot.takeSnapshot()
        return try {
            now.enter { isResumed.value && !isBusy() }
        } finally {
            now.dispose()
        }
    }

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

    /** Suspends while the user types something. An episode ends that. */
    suspend fun awaitTyped() {
        snapshotFlow { textPanels == 0 || isWatching }.first { it }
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
