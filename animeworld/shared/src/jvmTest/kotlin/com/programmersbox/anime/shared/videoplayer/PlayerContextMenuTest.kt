package com.programmersbox.anime.shared.videoplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PlayerContextMenuTest {
    private fun ComposeUiTest.show(support: UpscalingSupport, onCast: () -> Unit = {}, onUpscaling: (Upscaling) -> Unit = {}) =
        setContent {
            MaterialTheme {
                PlayerContextMenu(
                    expanded = true,
                    offset = DpOffset(0.dp, 0.dp),
                    playing = true,
                    upscaling = Upscaling.Off,
                    support = support,
                    onDismiss = {},
                    onPlayPause = {},
                    onFullscreen = {},
                    onPictureSize = {},
                    onUpscaling = onUpscaling,
                    onCast = onCast,
                    onSubtitles = {},
                    onShortcuts = {},
                )
            }
        }

    @Test
    fun upscalingSubmenuPicks() = runComposeUiTest {
        var picked: Upscaling? = null
        show(UpscalingSupport.Full) { picked = it }
        onNodeWithText("Upscaling").performClick()
        onNodeWithText("Anime4K").performClick()
        assertEquals(Upscaling.Anime4k, picked)
    }

    @Test
    fun playOnTvIsInTheMenu() = runComposeUiTest {
        var presses = 0
        show(UpscalingSupport.None, onCast = { presses++ })
        onNodeWithText("Play on TV…").performClick()
        assertEquals(1, presses)
    }

    @Test
    fun anime4kDisabledWhenFsrOnly() = runComposeUiTest {
        show(UpscalingSupport.FsrOnly)
        onNodeWithText("Upscaling").performClick()
        onNodeWithText("Anime4K").assertIsNotEnabled()
    }

    @Test
    fun rowsStayOneLineHigh() = runComposeUiTest {
        show(UpscalingSupport.Full)
        // Shortcut hints must not wrap a row onto two lines.
        listOf("Pause", "Fullscreen", "Picture size", "Upscaling", "Play on TV…", "Subtitles…", "Keyboard shortcuts")
            .forEach { onNodeWithText(it).assertHeightIsEqualTo(48.dp) }
    }

    @Test
    fun opensAtCursorAndSubmenuBesideRow() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Box(Modifier.size(800.dp)) {
                    PlayerContextMenu(
                        expanded = true,
                        offset = DpOffset(200.dp, 150.dp),
                        playing = true,
                        upscaling = Upscaling.Off,
                        support = UpscalingSupport.Full,
                        onDismiss = {},
                        onPlayPause = {},
                        onFullscreen = {},
                        onPictureSize = {},
                        onUpscaling = {},
                        onCast = {},
                        onSubtitles = {},
                        onShortcuts = {},
                    )
                }
            }
        }
        val px = density.run { 1.dp.toPx() }
        val pause = onNodeWithText("Pause").fetchSemanticsNode().boundsInWindow
        // Menu top-left sits at the click point (plus the item padding), not above or centred on it.
        assertTrue(pause.left >= 200 * px && pause.left < 240 * px, "left=${pause.left / px}dp")
        assertTrue(pause.top >= 150 * px && pause.top < 190 * px, "top=${pause.top / px}dp")

        onNodeWithText("Upscaling").performClick()
        val row = onNodeWithText("Upscaling").fetchSemanticsNode().boundsInWindow
        val first = onNodeWithText("Off").fetchSemanticsNode().boundsInWindow
        assertTrue(first.left >= row.right - 1, "submenu left=${first.left / px}dp row right=${row.right / px}dp")
        assertTrue(first.top >= row.top - 1 && first.top < row.bottom, "submenu top=${first.top / px}dp row=${row.top / px}..${row.bottom / px}")
    }

    @Test
    fun noUpscalingItemWhenUnsupported() = runComposeUiTest {
        show(UpscalingSupport.None)
        onAllNodesWithText("Upscaling").assertCountEquals(0)
    }

    @Test
    fun shortcutListsU() {
        assertTrue(PlayerShortcuts.any { it.keys == listOf("U") && it.label == "Change upscaling" })
    }
}
