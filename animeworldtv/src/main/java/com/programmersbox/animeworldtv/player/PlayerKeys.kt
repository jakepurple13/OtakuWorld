package com.programmersbox.animeworldtv.player

import androidx.compose.ui.input.key.Key
import com.programmersbox.animeworldtv.ui.OkKeys

enum class PlayerAction { JumpBack, JumpForward, TogglePause, Play, Pause, ShowBars, HideBars, OpenEpisodes, Next, Previous, Leave }

/** What a key of the remote does in the player. Null leaves the key to focus movement. */
fun playerAction(key: Key, barsVisible: Boolean): PlayerAction? = when (key) {
    Key.MediaPlayPause -> PlayerAction.TogglePause
    Key.MediaPlay -> PlayerAction.Play
    Key.MediaPause -> PlayerAction.Pause
    Key.MediaRewind -> PlayerAction.JumpBack
    Key.MediaFastForward -> PlayerAction.JumpForward
    Key.MediaNext -> PlayerAction.Next
    Key.MediaPrevious -> PlayerAction.Previous
    Key.MediaStop -> PlayerAction.Leave
    Key.Back -> if (barsVisible) PlayerAction.HideBars else PlayerAction.Leave
    else -> when {
        barsVisible -> null
        key == Key.DirectionLeft -> PlayerAction.JumpBack
        key == Key.DirectionRight -> PlayerAction.JumpForward
        key == Key.DirectionUp -> PlayerAction.ShowBars
        key == Key.DirectionDown -> PlayerAction.OpenEpisodes
        key in OkKeys -> PlayerAction.TogglePause
        else -> null
    }
}
