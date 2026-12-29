package com.programmersbox.animeworldtv.player

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerKeysTest {

    private fun assertActions(barsVisible: Boolean, vararg expected: Pair<Key, PlayerAction?>) =
        assertEquals(expected.toMap(), expected.associate { (key) -> key to playerAction(key, barsVisible) })

    @Test
    fun the_remote_controls_the_video_while_the_bars_are_hidden() = assertActions(
        barsVisible = false,
        Key.DirectionLeft to PlayerAction.JumpBack,
        Key.DirectionRight to PlayerAction.JumpForward,
        Key.DirectionCenter to PlayerAction.TogglePause,
        Key.Enter to PlayerAction.TogglePause,
        Key.NumPadEnter to PlayerAction.TogglePause,
        Key.DirectionUp to PlayerAction.ShowBars,
        Key.DirectionDown to PlayerAction.OpenEpisodes,
        Key.Back to PlayerAction.Leave,
        Key.A to null,
    )

    @Test
    fun the_remote_moves_focus_while_the_bars_are_shown() = assertActions(
        barsVisible = true,
        Key.DirectionLeft to null,
        Key.DirectionRight to null,
        Key.DirectionUp to null,
        Key.DirectionDown to null,
        Key.DirectionCenter to null,
        Key.Enter to null,
        Key.Back to PlayerAction.HideBars,
    )

    @Test
    fun media_keys_always_work() = listOf(true, false).forEach { barsVisible ->
        assertActions(
            barsVisible,
            Key.MediaPlayPause to PlayerAction.TogglePause,
            Key.MediaPlay to PlayerAction.Play,
            Key.MediaPause to PlayerAction.Pause,
            Key.MediaRewind to PlayerAction.JumpBack,
            Key.MediaFastForward to PlayerAction.JumpForward,
            Key.MediaNext to PlayerAction.Next,
            Key.MediaPrevious to PlayerAction.Previous,
            Key.MediaStop to PlayerAction.Leave,
        )
    }
}
