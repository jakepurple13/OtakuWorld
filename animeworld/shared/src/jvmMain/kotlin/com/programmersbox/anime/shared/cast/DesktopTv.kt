package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.logWarning
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

private const val TAG = "DesktopTv"
private val FOCUS_GRACE = 1.seconds
private val STOP_PATIENCE = 1.seconds

/**
 * The one place that the desktop's UI asks about TVs.
 *
 * @param player only used here and by the remote
 * @param scope of the main thread, for as long as the app runs
 */
open class DesktopTv(
    val link: TvLink,
    val player: TvLinkPlayer,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<CastUiState> = player.state

    /** Whether the TV can be reached and has an episode, also a paused one. The next one plays there too. */
    open val isCasting: Boolean
        get() = state.value.let {
            it.connection == CastConnection.Connected && !it.isLost &&
                (it.playing || it.durationMs > 0 || it.showTitle != null || it.episodeName != null)
        }

    private val isStarting = AtomicBoolean(false)
    private val focusedWindows = mutableSetOf<Any>()
    private var leaving: Job? = null

    init {
        scope.launch { player.playbackErrors.collect { notifier.error(it) } }
    }

    /**
     * Plays on this TV, or on the one in use. True once the TV has it. Says why if not. A second call while one is under way
     * does nothing. It goes on if the caller goes away.
     */
    suspend fun play(tvId: String?, request: CastRequest): Boolean = play(tvId) { request }

    /** As above, with a [request] that takes a moment to make, on the main thread. */
    open suspend fun play(tvId: String?, request: suspend () -> CastRequest): Boolean {
        if (!isStarting.compareAndSet(false, true)) return false
        return scope.async {
            val progress = notifier.progress("Casting…")
            try {
                val prepared = try {
                    request()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Its message can name the file
                    logWarning(TAG, "An episode couldn't be prepared: ${e::class.simpleName}")
                    null
                }
                if (prepared == null) notifier.error(NOT_PLAYED)
                prepared != null && start(tvId, prepared)
            } finally {
                progress.dismiss()
                isStarting.set(false)
            }
        }.await()
    }

    private suspend fun start(tvId: String?, request: CastRequest): Boolean {
        val current = link.chosen.value.takeIf { state.value.connection != CastConnection.Disconnected }
        val target = tvId ?: current ?: (link.status.value as? LinkStatus.Connected)?.tv?.deviceId
        if (target == null) {
            notifier.error(NOT_PLAYED, NOT_CONNECTED)
            return false
        }
        if (target != current) {
            // Otherwise it plays on, and quitting stops only the new one
            if (player.hasOwn) stopTheTv()
            player.choose(target)
        }
        // The player says why it couldn't connect
        if (state.first { it.connection != CastConnection.Connecting }.connection == CastConnection.Disconnected) return false
        val result = player.play(request)
        if (result == CastResult.Started) return true
        // The user didn't get what the TV was chosen for, so the next episode opens here
        if (target != current && link.chosen.value == target) player.leave()
        result.reason()?.let { notifier.error(NOT_PLAYED, it) }
        return false
    }

    private fun CastResult.reason(): String? = when (this) {
        CastResult.Started, CastResult.Cancelled -> null
        CastResult.Unsupported -> errorMessage()
        CastResult.NoWifi -> "Connect this computer to the same network as your TV."
        is CastResult.Failed -> message
    }

    /** Each window tells whether it has the focus, on the main thread. Without any the link ends, but not between two windows. */
    fun windowFocus(window: Any, focused: Boolean) {
        if (focused) focusedWindows += window else focusedWindows -= window
        leaving?.cancel()
        if (focusedWindows.isNotEmpty()) {
            link.setForeground(true)
        } else {
            leaving = scope.launch {
                delay(FOCUS_GRACE)
                link.setForeground(false)
            }
        }
    }

    /** For the shutdown hook: Stop to the TV, 1 s at most. Nothing if the TV has no episode from here. */
    fun stopOnQuit() {
        if (player.hasOwn) runBlocking { stopTheTv() }
    }

    /** Until the TV has stopped, or for 1 s. */
    private suspend fun stopTheTv() {
        // Somewhere else, because a message on its way can't be cancelled. When quitting, the main thread is gone.
        val stopping = CoroutineScope(Dispatchers.IO).async {
            val stopped = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first { it is PlayerState && it.state == null } }
            // It is only sent for sure once the TV has answered
            if (link.send(Control(LinkAction.Stop))) stopped.await() else stopped.cancel()
        }
        withTimeoutOrNull(STOP_PATIENCE) { stopping.await() }
        stopping.cancel()
    }
}
