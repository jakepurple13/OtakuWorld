package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkException
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.TvTextField
import com.programmersbox.anime.shared.link.TypeOnTv
import com.programmersbox.anime.shared.link.lanAddresses
import com.programmersbox.anime.shared.logWarning
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "DesktopTv"
private val FOCUS_GRACE = 1.seconds

/** Enough to copy a password from another app. */
private val TYPING_GRACE = 1.minutes
private val STOP_PATIENCE = 1.seconds

/**
 * The one place that the desktop's UI asks about TVs.
 *
 * @param player only used here and by the remote
 * @param scope of the main thread, for as long as the app runs
 * @param addresses this computer's in networks that can have a TV
 */
open class DesktopTv(
    val link: TvLink,
    val player: TvLinkPlayer,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope,
    val addresses: Flow<List<InetAddress>> = lanAddresses(),
) {
    val state: StateFlow<CastUiState> = player.state

    /** Whether the TV can be reached and has an episode, also a paused one. The next one plays there too. */
    open val isCasting: Boolean
        get() = state.value.let {
            it.connection == CastConnection.Connected && !it.isLost &&
                (it.playing || it.durationMs > 0 || it.showTitle != null || it.episodeName != null)
        }

    /** Whether the TV has an episode from this computer, also a paused one, and also while the TV can't be reached. */
    val isInUse: StateFlow<Boolean> = player.own

    /** Whether an episode can go to the TV without asking which one. */
    val isConnected: Boolean get() = link.status.value is LinkStatus.Connected

    private var matching: Job? = null

    /** Held until a try has hung up, because the TV takes one computer at a time. */
    private val onLine = Mutex()

    private val isStarting = AtomicBoolean(false)
    private val focusedWindows = mutableSetOf<Any>()
    private var lastFocused: Any? = null
    private var leaving: Job? = null

    /** Null while nobody types on the TV. */
    private var typing: StateFlow<TvTextField?> = MutableStateFlow(null)

    init {
        scope.launch { player.playbackErrors.collect { notifier.error(it) } }
    }

    /**
     * [TvLink.match], but cancelling it returns at once, and hanging up goes on here. Another try ends this one, and starts once
     * this one has hung up.
     */
    suspend fun match(tv: OpenTv, compare: suspend (number: String) -> Boolean): Result<LinkedTv> {
        matching?.cancel()
        val job = scope.async { onLine.withLock { link.match(tv, compare) } }
        matching = job
        return try {
            job.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            // By the panel of another window
            Result.failure(LinkException("The TV wasn't linked."))
        } finally {
            job.cancel()
        }
    }

    /**
     * As [play], for what the player here plays: that pauses first, and closes only when the TV has the episode. This also goes on
     * if the caller goes away. While another call is under way it does nothing, also to the player.
     */
    suspend fun takeOver(tvId: String?, pause: () -> Unit, close: () -> Unit, request: suspend () -> CastRequest): Boolean =
        scope.async {
            if (isStarting.get()) return@async false
            pause()
            play(tvId, request).also { if (it) close() }
        }.await()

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
        if (focused) {
            focusedWindows += window
            lastFocused = window
        } else if (!focusedWindows.remove(window) && leaving?.isActive == true) {
            // It had no focus to lose, so the time goes on
            return
        }
        leaving?.cancel()
        if (focusedWindows.isNotEmpty()) {
            link.setForeground(true)
        } else {
            leaving = scope.launch {
                delay(FOCUS_GRACE)
                withTimeoutOrNull(TYPING_GRACE - FOCUS_GRACE) { typing.first { it == null } }
                link.setForeground(false)
            }
        }
    }

    /** Whether the user is in this window of the app, or was in it last. That is the one that shows the banners. */
    fun isLastFocused(window: Any) = window === lastFocused

    /** [window] was closed, or doesn't show anything about the TV anymore. */
    fun windowGone(window: Any) {
        if (isLastFocused(window)) lastFocused = null
    }

    /**
     * While its panel is open, the link lasts longer without the focus, so that the user can look something up in another app.
     * It closes if there is no window to open it in.
     */
    fun follow(typeOnTv: TypeOnTv) {
        typing = typeOnTv.sheet
        scope.launch { typeOnTv.sheet.collect { if (it != null && lastFocused == null) typeOnTv.close() } }
    }

    /** If this TV plays for this computer: Stop to it, 1 s at most. */
    suspend fun stopOn(tvId: String) {
        if (player.hasOwn && link.chosen.value == tvId) stopTheTv()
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
