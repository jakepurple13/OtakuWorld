package com.programmersbox.anime.shared.videoplayer

import androidx.compose.material3.MaterialTheme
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
    private fun ComposeUiTest.show(support: UpscalingSupport, onUpscaling: (Upscaling) -> Unit = {}) =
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
    fun anime4kDisabledWhenFsrOnly() = runComposeUiTest {
        show(UpscalingSupport.FsrOnly)
        onNodeWithText("Upscaling").performClick()
        onNodeWithText("Anime4K").assertIsNotEnabled()
    }

    @Test
    fun rowsStayOneLineHigh() = runComposeUiTest {
        show(UpscalingSupport.Full)
        // The submenu offset assumes 48 dp rows; a wrapped shortcut would break the alignment.
        listOf("Pause", "Fullscreen", "Picture size", "Upscaling", "Subtitles…", "Keyboard shortcuts")
            .forEach { onNodeWithText(it).assertHeightIsEqualTo(48.dp) }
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
