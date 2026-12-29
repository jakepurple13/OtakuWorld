package com.programmersbox.animeworldtv.player

import android.app.Application
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.media3.common.C
import androidx.media3.common.Player
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** In each of the styles, which change nothing about any of this. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayerScreenTest(private val style: PlayerStyle) {

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun styles() = PlayerStyle.entries
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var current by mutableStateOf<Player?>(null)
    private val panels = mutableListOf<PlayerPanel>()
    private var left = 0

    /** Null is an episode that isn't there. */
    private var onPrevious: (() -> Unit)? = null
    private var onNext: (() -> Unit)? = null

    private fun start(player: TestPlayer?) {
        show(player)
        // The OK that opened the player doesn't count
        compose.mainClock.advanceTimeBy(500)
    }

    private fun show(player: TestPlayer?) {
        current = player
        compose.setContent {
            TvTheme {
                PlayerContent(
                    player = current,
                    pendingJump = pendingJump,
                    heldKey = remember { HeldKey() },
                    style = style,
                    episode = "Part 1",
                    show = "Lantern Road",
                    subtitleSettings = InMemorySubtitleSettingsRepository(),
                    pictureSize = TvPictureSize.Fit,
                    panelOpen = false,
                    onOpenPanel = { panels += it },
                    onLeave = { left++ },
                    onPrevious = onPrevious,
                    onNext = onNext,
                    upNext = null,
                    onPlayUpNext = {},
                    onStay = {},
                    panels = {},
                )
            }
        }
    }

    private val pendingJump = PendingJump()

    private fun playerAt(positionMs: Long, player: TestPlayer = TestPlayer()) = player.also { it.positionMs = positionMs }

    private fun button(description: String) = compose.onNodeWithContentDescription(description)
    private fun assertBarsShown() = button("Episodes").assertExists()
    private fun assertBarsHidden() = button("Episodes").assertDoesNotExist()
    private fun assertShown(text: String) = compose.onNodeWithText(text).assertExists()

    private fun hideBars() {
        compose.pressBack()
        assertBarsHidden()
    }

    @Test
    fun the_bars_show_at_the_start_with_pause_focused() {
        start(playerAt(62_000))

        button("Pause").assertIsFocused()
        listOf("Part 1", "Lantern Road", "1:02", "10:00", "Skip +1:30").forEach(::assertShown)
        listOf("Back 10 seconds", "Forward 10 seconds", "Subtitles", "Picture and speed").forEach { button(it).assertExists() }
    }

    @Test
    fun something_has_focus_while_there_is_no_player_yet() {
        start(null)
        button("Pause").assertIsFocused()
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
        // Nothing to act on
        compose.press(Key.DirectionCenter)
        compose.press(Key.MediaFastForward)

        hideBars()
        button("Video").assertIsFocused()

        current = TestPlayer()
        compose.waitForIdle()
        button("Video").assertIsFocused()
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
    }

    @Test
    fun everything_works_once_the_player_is_there() {
        start(null)
        val player = playerAt(62_000)
        current = player
        compose.waitForIdle()
        assertShown("1:02")
        assertShown("10:00")

        compose.press(Key.MediaPause)
        button("Play").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("pause", "play"), player.calls)
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight)
        assertShown("1:12")

        hideBars()
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionLeft)
        compose.pressBack()
        assertEquals(52_000L, player.positionMs)
    }

    @Test
    fun a_stall_shows_the_ring_but_not_while_paused() {
        val player = TestPlayer()
        val ring = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)
        start(player)
        compose.onNode(ring).assertDoesNotExist()

        compose.runOnIdle { player.changeTo(Player.STATE_BUFFERING) }
        compose.onNode(ring).assertExists()

        compose.press(Key.MediaPause)
        compose.onNode(ring).assertDoesNotExist()
    }

    @Test
    fun the_bars_hide_after_5_seconds_without_a_key() {
        start(TestPlayer())
        compose.mainClock.advanceTimeBy(4_000)
        compose.press(Key.DirectionRight)
        button("Forward 10 seconds").assertIsFocused()
        compose.mainClock.advanceTimeBy(4_500)
        assertBarsShown()

        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()

        assertBarsHidden()
        button("Video").assertIsFocused()
    }

    @Test
    fun the_bars_stay_while_paused() {
        start(TestPlayer())
        compose.press(Key.DirectionCenter)
        button("Play").assertIsFocused()
        compose.mainClock.advanceTimeBy(20_000)
        assertBarsShown()

        compose.press(Key.DirectionCenter)
        button("Pause").assertIsFocused()
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        assertBarsHidden()
    }

    @Test
    fun the_bars_stay_while_nothing_plays_yet() {
        val player = TestPlayer().apply { changeTo(Player.STATE_BUFFERING) }
        start(player)
        compose.mainClock.advanceTimeBy(20_000)
        assertBarsShown()

        compose.runOnIdle { player.changeTo(Player.STATE_READY) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        assertBarsHidden()
    }

    @Test
    fun another_app_that_pauses_the_video_brings_the_bars_back() {
        val player = TestPlayer()
        start(player)
        hideBars()

        compose.runOnIdle { player.pause() }
        compose.waitForIdle()

        button("Play").assertIsFocused()
    }

    @Test
    fun up_shows_the_bars_with_pause_focused() {
        start(TestPlayer())
        compose.press(Key.DirectionRight, times = 2)
        hideBars()

        compose.press(Key.DirectionUp)

        button("Pause").assertIsFocused()
    }

    @Test
    fun ok_on_the_video_pauses_and_shows_the_bars() {
        val player = TestPlayer()
        start(player)
        hideBars()

        compose.press(Key.DirectionCenter)

        // Once: the key-up must not press the button that has focus by then
        assertEquals(listOf("pause"), player.calls)
        button("Play").assertIsFocused()
    }

    @Test
    fun holding_ok_on_the_video_pauses_once() {
        val player = TestPlayer()
        start(player)
        hideBars()

        holdFor(Key.DirectionCenter, 2_000)

        assertEquals(listOf("pause"), player.calls)
    }

    @Test
    fun the_ok_that_opened_the_player_does_not_pause_it() {
        val player = TestPlayer()
        show(player)
        compose.press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), player.calls)

        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("pause"), player.calls)
    }

    @Test
    fun presses_of_right_add_up() {
        val player = playerAt(60_000)
        start(player)
        hideBars()

        compose.press(Key.DirectionRight, times = 3)

        assertShown("30 s")
        assertBarsHidden()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithText("30 s").assertDoesNotExist()
        assertEquals(90_000L, player.positionMs)
    }

    private fun holdFor(key: Key, millis: Long) {
        compose.onNode(isRoot()).performKeyInput {
            keyDown(key)
            advanceEventTime(millis)
            keyUp(key)
        }
        compose.waitForIdle()
    }

    @Test
    fun holding_right_jumps_steadily_with_few_seeks() {
        val player = playerAt(0, TestPlayer(durationMs = 7_200_000))
        start(player)
        hideBars()

        holdFor(Key.DirectionRight, 3_000)
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()

        // 10 seconds at once, and then every 150 ms from half a second on
        assertTrue("${player.positionMs}", player.positionMs in 140_000..190_000)
        // The first press, and where it was let go
        assertEquals(listOf(10_000L, player.positionMs), player.seeks)
        assertBarsHidden()
    }

    /** Holds the key without letting go. */
    private fun keepHolding(key: Key, millis: Long) {
        compose.onNode(isRoot()).performKeyInput {
            keyDown(key)
            advanceEventTime(millis)
        }
        compose.waitForIdle()
    }

    private fun letGo(key: Key) {
        compose.onNode(isRoot()).performKeyInput { keyUp(key) }
        compose.waitForIdle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
    }

    // At the end the video would finish, and the held key would go on in Details
    @Test
    fun holding_right_past_the_end_goes_there_only_after_letting_go() {
        val player = playerAt(500_000)
        start(player)
        hideBars()

        keepHolding(Key.DirectionRight, 5_000)
        assertFalse("${player.seeks}", 599_000L in player.seeks)

        letGo(Key.DirectionRight)
        settle()
        assertEquals(listOf(510_000L, 599_000L), player.seeks)
    }

    @Test
    fun a_first_press_that_reaches_the_end_waits_too() {
        val player = playerAt(595_000)
        start(player)
        compose.press(Key.DirectionUp)

        keepHolding(Key.DirectionRight, 5_000)
        assertEquals(emptyList<Long>(), player.seeks)
        assertShown("9:59")

        letGo(Key.DirectionRight)
        settle()
        assertEquals(listOf(599_000L), player.seeks)
    }

    @Test
    fun quick_presses_at_the_end_wait_for_the_last_one() {
        val player = playerAt(595_000)
        start(player)
        hideBars()

        compose.press(Key.DirectionRight, times = 5)
        assertEquals(emptyList<Long>(), player.seeks)

        settle()
        assertEquals(listOf(599_000L), player.seeks)
    }

    @Test
    fun left_corrects_a_jump_to_the_end() {
        val player = playerAt(500_000)
        start(player)
        hideBars()
        holdFor(Key.DirectionRight, 5_000)

        compose.press(Key.DirectionLeft)
        settle()

        assertEquals(listOf(510_000L, 589_000L), player.seeks)
    }

    @Test
    fun holding_left_past_the_start_seeks_there_once() {
        val player = playerAt(100_000)
        start(player)
        hideBars()

        keepHolding(Key.DirectionLeft, 5_000)
        assertEquals(listOf(90_000L), player.seeks)

        letGo(Key.DirectionLeft)
        settle()
        assertEquals(listOf(90_000L, 0L), player.seeks)
    }

    @Test
    fun the_shown_position_is_the_target_before_the_player_gets_it() {
        val player = playerAt(60_000)
        start(player)
        compose.press(Key.DirectionUp)
        button("Timeline").assertIsFocused()

        compose.press(Key.DirectionRight, times = 3)

        assertShown("1:30")
        assertEquals(listOf(70_000L), player.seeks)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertShown("1:30")
        assertEquals(listOf(70_000L, 90_000L), player.seeks)
    }

    @Test
    fun the_timeline_moves_in_both_directions() {
        val player = playerAt(60_000)
        start(player)
        compose.press(Key.DirectionUp)

        compose.press(Key.DirectionLeft)
        assertShown("0:50")
        button("Timeline").assertIsFocused()
        compose.press(Key.DirectionRight)
        assertShown("1:00")

        compose.press(Key.DirectionDown)
        button("Pause").assertIsFocused()
    }

    @Test
    fun the_position_moves_on_while_it_plays() {
        val player = playerAt(60_000)
        start(player)
        player.positionMs = 63_000
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        assertShown("1:03")
    }

    @Test
    fun the_buttons_jump() {
        val player = playerAt(60_000)
        start(player)
        compose.press(Key.DirectionLeft)
        button("Back 10 seconds").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals(50_000L, player.positionMs)

        compose.press(Key.DirectionRight, times = 3)
        compose.press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertEquals(140_000L, player.positionMs)
    }

    @Test
    fun skipping_never_reaches_the_end() {
        val player = playerAt(550_000)
        start(player)
        compose.press(Key.DirectionRight, times = 2)
        compose.press(Key.DirectionCenter)

        settle()
        assertEquals(599_000L, player.positionMs)
    }

    @Test
    fun back_hides_the_bars_first_and_leaves_second() {
        start(TestPlayer())
        compose.pressBack()
        assertBarsHidden()
        assertEquals(0, left)

        compose.pressBack()
        assertEquals(1, left)
    }

    @Test
    fun down_and_the_buttons_ask_for_their_panels() {
        start(TestPlayer())
        compose.press(Key.DirectionLeft, times = 2)
        button("Episodes").assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight, times = 5)
        button("Subtitles").assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        hideBars()
        compose.press(Key.DirectionDown)

        assertEquals(listOf(PlayerPanel.Episodes, PlayerPanel.Subtitles, PlayerPanel.Picture, PlayerPanel.Episodes), panels)
        assertBarsHidden()
        button("Video").assertIsFocused()
    }

    // The shown time would stay on the target while the old spot plays on
    @Test
    fun opening_a_panel_finishes_a_waiting_jump() {
        val player = playerAt(60_000)
        start(player)
        hideBars()

        // In one go, so that the jump has no time to settle. Down stays held.
        compose.onNode(isRoot()).performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            keyDown(Key.DirectionDown)
        }

        assertEquals(listOf(PlayerPanel.Episodes), panels)
        assertEquals(listOf(70_000L, 80_000L), player.seeks)
    }

    @Test
    fun media_keys_work_with_and_without_the_bars() {
        val player = playerAt(60_000)
        start(player)
        compose.press(Key.MediaPause)
        button("Play").assertIsFocused()
        compose.press(Key.MediaPause)
        compose.press(Key.MediaPlay)
        hideBars()
        compose.press(Key.MediaRewind)
        compose.press(Key.MediaPlayPause)
        assertEquals(listOf("pause", "pause", "play", "seek 50000", "pause"), player.calls)

        compose.press(Key.MediaStop)
        assertEquals(1, left)
    }

    @Test
    fun previous_and_next_stand_beside_episodes_and_subtitles() {
        onPrevious = {}
        onNext = {}
        start(TestPlayer())

        val row = listOf(
            "Episodes", "Previous episode", "Back 10 seconds", "Pause", "Forward 10 seconds", null, "Next episode", "Subtitles", "Picture and speed",
        )
        compose.press(Key.DirectionLeft, times = 3)
        row.forEach {
            if (it == null) compose.onNodeWithText("Skip +1:30").assertIsFocused() else button(it).assertIsFocused()
            compose.press(Key.DirectionRight)
        }
    }

    @Test
    fun an_episode_that_isnt_there_has_no_button_and_its_key_does_nothing() {
        val player = TestPlayer()
        start(player)
        button("Previous episode").assertDoesNotExist()
        button("Next episode").assertDoesNotExist()
        hideBars()

        compose.press(Key.MediaNext)
        compose.press(Key.MediaPrevious)

        assertBarsHidden()
        assertEquals(emptyList<String>(), player.calls)
        button("Video").assertIsFocused()
    }

    @Test
    fun holding_a_media_key_changes_the_episode_once() {
        val switches = mutableListOf<String>()
        onPrevious = { switches += "previous" }
        onNext = { switches += "next" }
        start(TestPlayer())

        holdFor(Key.MediaNext, 3_000)
        hideBars()
        holdFor(Key.MediaPrevious, 3_000)

        assertEquals(listOf("next", "previous"), switches)
    }

    // It would skip the episode that just opened
    @Test
    fun a_second_press_of_next_does_nothing_in_the_episode_it_opened() {
        var switches = 0
        onNext = { switches++ }
        show(TestPlayer())
        compose.press(Key.MediaNext)
        assertEquals(0, switches)

        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.MediaNext)
        assertEquals(1, switches)
    }

    // What the page leaves goes to the app that played something last
    @Test
    fun no_other_app_gets_the_media_keys() {
        start(TestPlayer())
        val taken = compose.runOnUiThread {
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map {
                compose.activity.window.decorView.dispatchKeyEvent(KeyEvent(it, KeyEvent.KEYCODE_MEDIA_PAUSE))
            }
        }
        assertEquals(listOf(true, true), taken)
    }

    @Test
    fun play_continues_after_the_player_was_stopped() {
        val player = TestPlayer().apply { changeTo(Player.STATE_IDLE) }
        start(player)

        compose.press(Key.MediaPlay)

        assertTrue("prepare" in player.calls)
        button("Pause").assertExists()
    }

    @Test
    fun a_live_stream_without_a_length_is_calm() {
        val player = playerAt(-3_000, TestPlayer(durationMs = C.TIME_UNSET, live = true))
        start(player)
        assertShown("0:00")
        assertShown("Live")

        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionLeft)
        assertShown("0:00")
    }

    @Test
    fun an_unknown_length_says_so() {
        start(playerAt(60_000, TestPlayer(durationMs = C.TIME_UNSET)))
        assertShown("--:--")

        compose.press(Key.MediaFastForward)
        assertShown("1:10")
    }

    @Test
    fun a_video_that_cannot_seek_stays_where_it_is() {
        val player = playerAt(60_000, TestPlayer(seekable = false))
        start(player)
        compose.press(Key.MediaFastForward)

        assertEquals(emptyList<Long>(), player.seeks)
        assertShown("1:00")
    }

    @Test
    fun subtitles_rise_above_the_bars() {
        start(TestPlayer())
        val raised = compose.onNodeWithTag(SUBTITLES_TAG).getBoundsInRoot()
        assertEquals(540.dp - 158.dp, raised.bottom)

        hideBars()

        val low = compose.onNodeWithTag(SUBTITLES_TAG).getBoundsInRoot()
        assertEquals(540.dp - 44.dp, low.bottom)
        // The size of the text comes from this
        assertEquals(raised.height, low.height)
    }

    @Test
    fun the_screen_stays_on_only_while_it_plays() {
        val player = TestPlayer()
        start(player)
        assertTrue(compose.activity.window.decorView.staysOn())

        compose.press(Key.MediaPause)
        assertFalse(compose.activity.window.decorView.staysOn())

        compose.press(Key.MediaPlay)
        assertTrue(compose.activity.window.decorView.staysOn())

        current = null
        compose.waitForIdle()
        assertFalse(compose.activity.window.decorView.staysOn())
    }

    private fun View.staysOn(): Boolean =
        keepScreenOn || (this is ViewGroup && (0 until childCount).any { getChildAt(it).staysOn() })

    @Test
    fun the_bars_stay_inside_the_safe_area() {
        start(TestPlayer())

        // Those of a dock are further in
        val inset = if (style == PlayerStyle.Floating) 24.dp else 0.dp
        assertEquals(TvSizes.SafeX + inset, button("Episodes").getBoundsInRoot().left)
        assertEquals(960.dp - TvSizes.SafeX - inset, button("Picture and speed").getBoundsInRoot().right)
        assertTrue(compose.onNodeWithText("Part 1").getBoundsInRoot().top >= TvSizes.SafeY)
        assertTrue(button("Episodes").getBoundsInRoot().bottom <= 540.dp - TvSizes.SafeY)
    }
}
