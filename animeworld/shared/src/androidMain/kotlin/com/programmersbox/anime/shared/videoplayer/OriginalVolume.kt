package com.programmersbox.anime.shared.videoplayer

import android.media.AudioManager

/**
 * Gives back the volume from before a player opened. A player that takes the place of another one keeps the volume, and
 * gives back what the first one found. One for each player, and for the main thread only.
 */
internal class OriginalVolume(private val audioManager: AudioManager) {

    /** The player is on screen. A recreated activity calls it again without [leave] in between. */
    fun enter() {
        if (this in open) return
        if (open.isEmpty()) original = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        open += this
    }

    /** A player also stops when it is left or replaced, before the next one enters. That waits for [leave]. */
    fun stop(appIsAway: Boolean) {
        if (appIsAway && open.lastOrNull() === this) set()
    }

    fun leave() {
        if (open.remove(this) && open.isEmpty()) set()
    }

    private fun set() = audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0)

    private companion object {
        /** The players on screen, the last one opened at the end. There are two while they change. */
        val open = mutableListOf<OriginalVolume>()
        var original = 0
    }
}
