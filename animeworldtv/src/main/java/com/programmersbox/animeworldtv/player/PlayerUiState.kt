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

/** What the player page shows about [player], and what its keys and buttons do to it. Nothing works while that is null. */
@Stable
@OptIn(UnstableApi::class)
internal class PlayerUiState(private val player: Player?, private val scope: CoroutineScope) {

    /** Whether the button in the middle offers to pause. Also true while it loads and will play after that. */
    var wantsToPlay by mutableStateOf(true)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isWaiting by mutableStateOf(true)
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

    /** The jumps just made, for when the timeline isn't on screen. */
    var badge by mutableStateOf<JumpBadge?>(null)
        private set

    private val tenSeconds = JumpSeeker()
    private val skip = JumpSeeker(stepMs = 90_000)
    private var lastJumpMs = 0L
    private var pendingMs: Long? = null
    private var settling: Job? = null
    private var hidingBadge: Job? = null

    init {
        update()
    }

    /** Follows the player until the returned function is called. */
    fun observe(): () -> Unit {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = update()
        }
        player?.addListener(listener)
        update()
        return { player?.removeListener(listener) }
    }

    private fun update() {
        if (player == null) return
        wantsToPlay = !Util.shouldShowPlayButton(player)
        isPlaying = player.isPlaying
        isWaiting = wantsToPlay && player.playbackState == Player.STATE_BUFFERING
        updatePosition()
    }

    fun updatePosition() {
        if (player == null) return
        // In a live stream it can be before the start
        positionMs = pendingMs ?: player.currentPosition.coerceAtLeast(0)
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
    fun jump(direction: Int, nowMs: Long, held: Boolean = false) = jump(tenSeconds, direction, nowMs, held)

    fun skip(nowMs: Long) = jump(skip, direction = 1, nowMs, held = false)

    private fun jump(seeker: JumpSeeker, direction: Int, nowMs: Long, held: Boolean) {
        if (player == null || !player.isCurrentMediaItemSeekable) return
        if (held && nowMs - lastJumpMs < HELD_JUMP_MILLIS) return
        lastJumpMs = nowMs
        val from = pendingMs ?: player.currentPosition.coerceAtLeast(0)
        val jump = seeker.press(direction, from, player.duration, nowMs)
        showBadge(JumpBadge(direction, jump.totalSeconds))
        if (jump.targetMs != from) seekTo(player, jump.targetMs)
    }

    /** The first jump is done at once. Those that follow it soon wait, because each seek makes the player load again. */
    private fun seekTo(player: Player, targetMs: Long) {
        if (settling?.isActive == true) pendingMs = targetMs else player.seekTo(targetMs)
        positionMs = targetMs
        settling?.cancel()
        settling = scope.launch {
            delay(SETTLE_MILLIS)
            finishJump()
        }
    }

    /** Does what is left of a jump now. */
    fun finishJump() {
        val target = pendingMs ?: return
        pendingMs = null
        player?.seekTo(target)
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
