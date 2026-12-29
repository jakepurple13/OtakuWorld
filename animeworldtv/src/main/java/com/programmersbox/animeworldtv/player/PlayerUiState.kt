package com.programmersbox.animeworldtv.player

import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A held key jumps this often. The remote repeats it faster than anyone can follow. */
private const val HELD_JUMP_MILLIS = 150L

/** The player gets the target once there was no other jump for this long. */
private const val SETTLE_MILLIS = 300L

private const val BADGE_MILLIS = 800L

/** Where a jump goes that the player doesn't know yet. The view model has it, so that it can't forget it when it saves. */
class PendingJump {
    internal var targetMs: Long? = null

    /** Does the jump now. A video that ended meanwhile stays at its end. */
    fun finish(player: Player) {
        targetMs?.takeIf { player.playbackState != Player.STATE_ENDED }?.let(player::seekTo)
        targetMs = null
    }
}

/**
 * What the player page shows about [player], and what its keys and buttons do to it. Nothing works while that is null.
 *
 * @param onJump runs for each jump of 10 seconds
 */
@Stable
@OptIn(UnstableApi::class)
internal class PlayerUiState(
    private val player: Player?,
    private val pending: PendingJump,
    private val heldKey: HeldKey,
    private val scope: CoroutineScope,
    private val onJump: () -> Unit = {},
) {
    /** Whether the button in the middle offers to pause. Also true while it loads and will play after that. */
    var wantsToPlay by mutableStateOf(true)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isWaiting by mutableStateOf(true)
        private set
    /** The video is over. It isn't playing then, although nobody paused it. */
    var hasEnded by mutableStateOf(false)
        private set
    val keepsScreenOn get() = player != null && wantsToPlay

    /** Changes twice a second, so read this only where it is shown. It is the target of a jump that the player doesn't know yet. */
    var positionMs by mutableLongStateOf(0)
        private set

    /** 0 or less means unknown. */
    var durationMs by mutableLongStateOf(C.TIME_UNSET)
        private set
    var isLive by mutableStateOf(false)
        private set

    /** Whether it is time to offer the next episode. Changes rarely, but reads the position. */
    val isNearEnd get() = !isLive && (hasEnded || isUpNext(positionMs, durationMs))

    /** Whether nobody paused or stopped the video. */
    val goesOn get() = wantsToPlay || hasEnded

    /** The jumps just made, for when the timeline isn't on screen. */
    var badge by mutableStateOf<JumpBadge?>(null)
        private set

    private val tenSeconds = JumpSeeker()
    private val skip = JumpSeeker(stepMs = 90_000)
    private var lastJumpMs = 0L
    private var settling: Job? = null
    private var hidingBadge: Job? = null

    init {
        update()
    }

    /** Follows the player until the returned function is called. */
    fun observe(): () -> Unit {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = update()

            // onEvents comes a little later. A video that is stopped for another episode must not close the page or offer the
            // next one until then.
            override fun onPlaybackStateChanged(playbackState: Int) = update()
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()
        }
        player?.addListener(listener)
        update()
        // Of the player that this one took the place of
        if (player != null && pending.targetMs != null) settle(player)
        return {
            player?.removeListener(listener)
            // Its jump would take the target of the next player. One that still waits is left to that.
            settling?.cancel()
        }
    }

    private fun update() {
        if (player == null) return
        wantsToPlay = !Util.shouldShowPlayButton(player)
        hasEnded = player.playbackState == Player.STATE_ENDED
        isPlaying = player.isPlaying
        isWaiting = wantsToPlay && player.playbackState == Player.STATE_BUFFERING
        updatePosition()
    }

    fun updatePosition() {
        if (player == null) return
        // In a live stream it can be before the start
        positionMs = pending.targetMs ?: player.currentPosition.coerceAtLeast(0)
        durationMs = player.duration
        isLive = player.isCurrentMediaItemLive
    }

    // These also start a stopped player again
    fun play() {
        Util.handlePlayButtonAction(player ?: return)
    }

    fun pause() {
        Util.handlePauseButtonAction(player ?: return)
    }

    fun togglePause() = if (wantsToPlay) pause() else play()

    /**
     * Jumps 10 seconds.
     *
     * @param direction -1 or 1
     * @param held the key is held down, so this is one of many
     */
    fun jump(direction: Int, nowMs: Long, held: Boolean = false) {
        jump(tenSeconds, direction, nowMs, held)
        onJump()
    }

    fun skip(nowMs: Long) = jump(skip, direction = 1, nowMs, held = false)

    private fun jump(seeker: JumpSeeker, direction: Int, nowMs: Long, held: Boolean) {
        if (player == null || !player.isCurrentMediaItemSeekable) return
        if (held && nowMs - lastJumpMs < HELD_JUMP_MILLIS) return
        lastJumpMs = nowMs
        val from = pending.targetMs ?: player.currentPosition.coerceAtLeast(0)
        val jump = seeker.press(direction, from, player.duration, nowMs)
        showBadge(JumpBadge(direction, jump.totalSeconds))
        if (jump.targetMs != from || pending.targetMs != null) seekTo(player, jump.targetMs)
    }

    /**
     * The first jump is done at once. Those that follow it soon wait, because each seek makes the player load again. One
     * to the end always waits, so that the other direction can still correct it.
     */
    private fun seekTo(player: Player, targetMs: Long) {
        val isEnd = player.duration > 0 && targetMs >= player.duration - END_MARGIN_MS
        if (settling?.isActive == true || isEnd) pending.targetMs = targetMs else player.seekTo(targetMs)
        positionMs = targetMs
        settle(player)
    }

    private fun settle(player: Player) {
        settling?.cancel()
        settling = scope.launch {
            delay(SETTLE_MILLIS)
            // Or the video could end under a held key
            heldKey.awaitRelease()
            pending.finish(player)
        }
    }

    /** Does a jump that waits now. Nothing more will be added to it. */
    fun finishJump() {
        settling?.cancel()
        pending.finish(player ?: return)
        updatePosition()
    }

    /** Returns once no key is held and the player knows about every jump. */
    suspend fun awaitJump() {
        heldKey.awaitRelease()
        // Another jump may take the place of this one
        while (settling?.isActive == true) settling?.join()
    }

    private fun showBadge(badge: JumpBadge) {
        this.badge = badge.takeIf { it.seconds > 0 }
        hidingBadge?.cancel()
        hidingBadge = scope.launch {
            delay(BADGE_MILLIS)
            this@PlayerUiState.badge = null
        }
    }
}

/** @param direction -1 or 1 */
internal data class JumpBadge(val direction: Int, val seconds: Int)
