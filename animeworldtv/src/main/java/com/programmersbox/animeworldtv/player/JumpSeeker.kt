package com.programmersbox.animeworldtv.player

/** How close to the end a jump may go. At the end itself the player would close. */
internal const val END_MARGIN_MS = 1_000L

/** Works out where a jump goes. Presses in one direction, each within [windowMs] of the last, add up. */
class JumpSeeker(private val stepMs: Long = 10_000, private val windowMs: Long = 1_000) {

    /** @param totalSeconds how far all the presses that belong together went */
    data class Jump(val targetMs: Long, val totalSeconds: Int)

    private var lastDirection = 0
    private var lastPressMs = 0L
    private var totalMs = 0L

    /** [direction] is -1 or 1. [durationMs] <= 0 means unknown. */
    fun press(direction: Int, positionMs: Long, durationMs: Long, nowMs: Long): Jump {
        if (direction != lastDirection || nowMs - lastPressMs > windowMs) totalMs = 0
        lastDirection = direction
        lastPressMs = nowMs

        // Not before where it is already, or a jump forward could go back
        val last = if (durationMs > 0) maxOf(durationMs - END_MARGIN_MS, positionMs) else Long.MAX_VALUE
        val target = (positionMs + direction * stepMs).coerceAtMost(last).coerceAtLeast(0)
        if (target != positionMs) totalMs += stepMs
        return Jump(target, (totalMs / 1_000).toInt())
    }
}
