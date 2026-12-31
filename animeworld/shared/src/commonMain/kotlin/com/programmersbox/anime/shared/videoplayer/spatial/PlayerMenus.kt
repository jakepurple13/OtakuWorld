package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Long enough for the click that comes with a press outside a menu. */
private val DismissClickWindow = 300.milliseconds

internal enum class PlayerMenu { Upscaling, UpscalingSettings, Cast, Subtitles, ScreenSize }

/** The menus of the controls in Full Space, one open at a time. */
@Stable
internal class PlayerMenus(private val timeSource: TimeSource = TimeSource.Monotonic) {
    var open: PlayerMenu? by mutableStateOf(null)
        private set

    // A press on a button outside the menu also dismisses the menu, just before the button's click
    private var dismissed: PlayerMenu? = null
    private var dismissedAt: TimeMark? = null

    fun show(menu: PlayerMenu) {
        open = menu
    }

    /** For the button of [menu]. */
    fun toggle(menu: PlayerMenu) {
        val wasOpen = open == menu || (dismissed == menu && justDismissed())
        dismissed = null
        open = menu.takeUnless { wasOpen }
    }

    /** Does nothing if another menu is open by now. */
    fun dismiss(menu: PlayerMenu) {
        if (open != menu) return
        open = null
        dismissed = menu
        dismissedAt = timeSource.markNow()
    }

    /** Whether there was a menu to close, also if the press for this already closed it. */
    fun close(): Boolean {
        val wasOpen = open != null || (dismissed != null && justDismissed())
        dismissed = null
        open = null
        return wasOpen
    }

    private fun justDismissed() = dismissedAt?.let { it.elapsedNow() < DismissClickWindow } == true
}
