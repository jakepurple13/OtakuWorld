package com.programmersbox.animeworldtv.player.styles

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.BarKeys
import com.programmersbox.animeworldtv.player.CONTROLS_TAG
import com.programmersbox.animeworldtv.player.HeldKey
import com.programmersbox.animeworldtv.player.PLAY
import com.programmersbox.animeworldtv.player.PendingJump
import com.programmersbox.animeworldtv.player.PlayerBars
import com.programmersbox.animeworldtv.player.PlayerContent
import com.programmersbox.animeworldtv.player.PlayerUiState
import com.programmersbox.animeworldtv.player.SUBTITLES_TAG
import com.programmersbox.animeworldtv.player.TestPlayer
import com.programmersbox.animeworldtv.player.TvPictureSize
import com.programmersbox.animeworldtv.player.UP_NEXT_TAG
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvColorVision
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.tvColors
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import kotlinx.coroutines.MainScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What has focus grows a little into the edge, as everywhere. */
private val Growth = 3.dp

private const val LONG = "The very long name of an episode or a show that never seems to end, however wide the screen may be, and then goes on"

/** Only the bars, over a picture as bright as it gets. */
@Composable
private fun BarsOverWhite(style: PlayerStyle, visible: Boolean = true) {
    val ui = remember { PlayerUiState(TestPlayer().also { it.positionMs = 270_000 }, PendingJump(), HeldKey(), MainScope()) }
    val memory = rememberTvFocusMemory()
    TvTheme {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            PlayerBars(style, ui, visible, "Part 1", "Lantern Road", memory, {}, {}, {})
        }
        RestoreFocus(memory, BarKeys, PLAY)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayerStylesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var style by mutableStateOf(PlayerStyle.Classic)
    private var fontScale by mutableStateOf(1f)
    private var upNext by mutableStateOf<String?>(null)
    private var stays = 0
    private val colorVision = TvColorVision()
    private var colors by mutableStateOf(TvColors)
    private val player = TestPlayer().also { it.positionMs = 270_000 }

    private fun show(episode: String = "Part 1", show: String = "Lantern Road") {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                TvTheme(colors, colorVision = colorVision) {
                    PlayerContent(
                        player = player,
                        pendingJump = remember { PendingJump() },
                        heldKey = remember { HeldKey() },
                        style = style,
                        episode = episode,
                        show = show,
                        subtitleSettings = InMemorySubtitleSettingsRepository(),
                        pictureSize = TvPictureSize.Fit,
                        panelOpen = false,
                        onOpenPanel = {},
                        onLeave = {},
                        onPrevious = {},
                        onNext = {},
                        upNext = upNext,
                        onPlayUpNext = {},
                        onStay = {
                            stays++
                            upNext = null
                        },
                        panels = {},
                    )
                }
            }
        }
        // The OK that opened the player doesn't count
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    private fun change(to: PlayerStyle) {
        style = to
        compose.waitForIdle()
    }

    private fun button(description: String) = compose.onNodeWithContentDescription(description)

    private fun focusedLabel() = compose.onNode(isFocused()).fetchSemanticsNode().config.run {
        getOrNull(SemanticsProperties.ContentDescription)?.single() ?: getOrNull(SemanticsProperties.Text)?.single()?.text
    }

    @Test
    fun every_style_has_every_control() {
        show()
        val row = listOf(
            "Episodes", "Previous episode", "Back 10 seconds", "Pause", "Forward 10 seconds", "Skip +1:30", "Next episode", "Subtitles",
            "Picture and speed",
        )
        PlayerStyle.entries.forEach { style ->
            change(style)
            listOf("Part 1", "Lantern Road", "4:30", "10:00").forEach { compose.onNodeWithText(it).assertExists() }
            compose.press(Key.DirectionLeft, times = row.size)
            assertEquals("$style", row, row.map { focusedLabel().also { compose.press(Key.DirectionRight) } })
            compose.press(Key.DirectionUp)
            assertEquals("$style", "Timeline", focusedLabel())
            compose.press(Key.DirectionDown)
            assertEquals("$style", "Pause", focusedLabel())
        }
    }

    @Test
    fun changes_while_playing() {
        show()
        compose.press(Key.DirectionRight, times = 2)
        val classic = button("Episodes").getBoundsInRoot()

        PlayerStyle.entries.reversed().forEach {
            change(it)
            compose.onNodeWithText("Skip +1:30").assertIsFocused()
        }
        assertEquals(classic, button("Episodes").getBoundsInRoot())
        change(PlayerStyle.Floating)
        assertTrue(button("Episodes").getBoundsInRoot().left > classic.left)
        assertEquals(emptyList<String>(), player.calls)

        // Hidden bars stay hidden
        compose.pressBack()
        change(PlayerStyle.Theater)
        button("Episodes").assertDoesNotExist()
        button("Video").assertIsFocused()
        assertEquals(emptyList<String>(), player.calls)
    }

    @Test
    fun up_next_fits_all() {
        compose.mainClock.autoAdvance = false
        fontScale = 1.3f
        player.positionMs = 575_000
        upNext = LONG
        show()
        PlayerStyle.entries.forEach {
            style = it
            compose.passTime(500)
            compose.onNodeWithText("Play now").assertIsFocused()
            compose.onNodeWithTag(UP_NEXT_TAG).getBoundsInRoot().assertInSafeArea("$it")
            compose.onNodeWithTag(CONTROLS_TAG).assertDoesNotExist()
        }
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        compose.passTime(500)
        assertEquals(1, stays)
        compose.onNodeWithTag(UP_NEXT_TAG).assertDoesNotExist()
        button("Video").assertIsFocused()
    }

    /** The functions of the bars that are composed while [action] runs. */
    @OptIn(InternalComposeTracingApi::class)
    private fun composedDuring(action: () -> Unit): Set<String> {
        val composed = mutableSetOf<String>()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventEnd() = Unit
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                if ("(PlayerBars.kt" in info) composed += info.substringBefore(" (").substringAfterLast(".")
            }
        })
        try {
            action()
        } finally {
            // Nothing else can take it away again
            Composer.setTracer(object : CompositionTracer {
                override fun isTraceInProgress() = false
                override fun traceEventEnd() = Unit
                override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) = Unit
            })
        }
        return composed
    }

    @Test
    fun a_tick_of_the_time_composes_only_the_time() {
        show()
        fun playTo(positionMs: Long) {
            player.positionMs = positionMs
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
        }
        PlayerStyle.entries.forEachIndexed { index, style ->
            // This also shows that the functions are found by their names
            assertTrue(index == 0 || "PlayerBars" in composedDuring { change(style) })
            val start = 280_000L + index * 10_000
            playTo(start)
            assertEquals("$style", emptySet<String>(), composedDuring { playTo(start + 400) })
            assertEquals("$style", setOf("TimeText"), composedDuring { playTo(start + 1_200) })
            compose.press(Key.DirectionRight)
        }
    }

    private fun DpRect.assertInSafeArea(what: String) {
        assertTrue("$what: $this", left >= TvSizes.SafeX - Growth && right <= 960.dp - TvSizes.SafeX + Growth)
        assertTrue("$what: $this", top >= TvSizes.SafeY - Growth && bottom <= 540.dp - TvSizes.SafeY + Growth)
    }

    @Test
    fun everything_is_in_the_safe_area_and_the_subtitles_are_above_the_bars() {
        show(episode = LONG, show = "$LONG $LONG")
        listOf(1f, 1.3f).forEach { scale ->
            fontScale = scale
            PlayerStyle.entries.forEach { style ->
                change(style)
                val buttons = compose.onAllNodes(hasClickAction())
                val count = buttons.fetchSemanticsNodes().size
                assertEquals(10, count)
                val controls = (0 until count).map { buttons[it] } +
                    listOf(LONG, "$LONG $LONG", "4:30", "10:00").map { compose.onNodeWithText(it) }
                controls.forEach { it.getBoundsInRoot().assertInSafeArea("$style at $scale") }

                val subtitles = compose.onNodeWithTag(SUBTITLES_TAG).getBoundsInRoot()
                val bar = compose.onNodeWithTag(CONTROLS_TAG).getBoundsInRoot()
                assertTrue("$style at $scale: $subtitles, $bar", subtitles.bottom <= bar.top)
            }
        }
    }

    private fun PixelMap.at(x: Dp, y: Dp) = compose.density.run { get(x.roundToPx(), y.roundToPx()) }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + .05f) / (dark + .05f)
    }

    /** Between the text and what is right before it. */
    private fun PixelMap.contrastOf(text: SemanticsNodeInteraction): Float {
        val bounds = text.getBoundsInRoot()
        val behind = at(bounds.left - 3.dp, (bounds.top + bounds.bottom) / 2)
        val lightest = compose.density.run {
            (bounds.left.roundToPx() until bounds.right.roundToPx()).flatMap { x ->
                (bounds.top.roundToPx() until bounds.bottom.roundToPx()).map { y -> this@contrastOf[x, y] }
            }
        }.maxBy { it.luminance() }
        return contrast(behind, lightest)
    }

    @Test
    fun the_floating_bars_have_the_color_of_the_panels() {
        style = PlayerStyle.Floating
        for (theme in listOf(TvThemeColor.Crimson, TvThemeColor.Green)) {
            colors = tvColors(theme, Color.Black, amoled = false)
            if (theme == TvThemeColor.Crimson) show() else compose.waitForIdle()
            val title = compose.onNodeWithText("Part 1").getBoundsInRoot()
            val expected = colors.surface.copy(alpha = .9f).compositeOver(Color.Black)
            val shown = compose.onRoot().captureToImage().toPixelMap().at(title.left - 10.dp, title.bottom)
            // Rounding of the picture
            listOf(expected.red - shown.red, expected.green - shown.green, expected.blue - shown.blue).forEach {
                assertEquals("$theme: $shown", 0f, it, .01f)
            }
        }
    }

    @Test
    fun color_vision_changes_the_bars_and_leaves_the_video_out() {
        show()
        fun picture() = compose.onRoot().captureToImage().toPixelMap().buffer.toList()
        val before = picture()
        colorVision.update(ColorBlindnessType.Protanopia, ColorVisionMode.Simulate, 1f)
        compose.waitForIdle()
        assertNotEquals(before, picture())
        // What the box around the whole app gets. It has the video in it.
        assertNull(colorVision.effectFor(overVideo = false))
    }

    @Test
    fun everything_can_be_read_over_a_white_picture() {
        compose.setContent { BarsOverWhite(style) }
        PlayerStyle.entries.forEach { style ->
            change(style)
            button("Pause").assertIsFocused()
            val picture = compose.onRoot().captureToImage().toPixelMap()
            listOf("Part 1", "Lantern Road", "4:30", "10:00").forEach {
                val contrast = picture.contrastOf(compose.onNodeWithText(it))
                assertTrue("$style, $it: $contrast", contrast >= 4.5f)
            }
            // What has focus, beside what is behind it
            val pause = button("Pause").getBoundsInRoot()
            val middle = (pause.top + pause.bottom) / 2
            val contrast = contrast(picture.at(pause.left - 6.dp, middle), picture.at(pause.left + 4.dp, middle))
            assertTrue("$style, focus: $contrast", contrast >= 4.5f)
            // The rest of the picture is untouched
            assertEquals("$style", Color.White, picture.at(480.dp, 270.dp))
        }
    }
}

/** The user has turned animations off. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayerStylesWithoutAnimationsTest {

    private object NoAnimations : MotionDurationScale {
        override val scaleFactor = 0f
    }

    @get:Rule
    val compose: ComposeContentTestRule = createAndroidComposeRule<ComponentActivity>(ComposeUiTestConfig(effectContext = NoAnimations))

    @Test
    fun the_bars_just_appear() {
        var style by mutableStateOf(PlayerStyle.Classic)
        var visible by mutableStateOf(true)
        compose.setContent { BarsOverWhite(style, visible) }
        fun controls() = compose.onNodeWithTag(CONTROLS_TAG)

        PlayerStyle.entries.forEach {
            style = it
            compose.waitForIdle()
            val place = controls().getBoundsInRoot()
            compose.mainClock.autoAdvance = false
            visible = false
            // Less than half of any of the animations
            compose.passTime(80)
            controls().assertDoesNotExist()
            visible = true
            compose.passTime(80)
            assertEquals("$it", place, controls().getBoundsInRoot())
            compose.mainClock.autoAdvance = true
        }
    }
}
