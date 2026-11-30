package com.programmersbox.anime.shared.videoplayer

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PictureSizePopoverTest {
    private val presets = PicturePreset.entries
    private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    @Test
    fun presetClickReportsPreset() = runComposeUiTest {
        var reported: PictureSize? = null
        setContent {
            MaterialTheme {
                PictureSizePanel(PictureSize.Default, 1f, presets, false, "hint", { reported = it }, {})
            }
        }
        onNodeWithText("Fill").performClick()
        assertEquals(PictureSize(PicturePreset.Fill), reported)
    }

    @Test
    fun sliderDisabledForStretch() = runComposeUiTest {
        setContent {
            MaterialTheme {
                PictureSizePanel(PictureSize(PicturePreset.Stretch), 1f, presets, false, "hint", {}, {})
            }
        }
        onNode(slider).assertIsNotEnabled()
    }

    @Test
    fun sliderEnabledForFit() = runComposeUiTest {
        setContent { MaterialTheme { PictureSizePanel(PictureSize.Default, 1f, presets, false, "hint", {}, {}) } }
        onNode(slider).assertIsEnabled()
    }

    @Test
    fun resetReportsDefault() = runComposeUiTest {
        var reported: PictureSize? = null
        setContent {
            MaterialTheme {
                PictureSizePanel(PictureSize(PicturePreset.Fill, 2f), 2.5f, presets, false, "hint", { reported = it }, {})
            }
        }
        onNodeWithText("Reset to Fit").performClick()
        assertEquals(PictureSize.Default, reported)
    }

    @Test
    fun hidesRememberSwitchWithoutShow() = runComposeUiTest {
        setContent { MaterialTheme { PictureSizePanel(PictureSize.Default, 1f, presets, null, "hint", {}, {}) } }
        onAllNodes(hasText("Remember for this show")).assertCountEquals(0)
    }

    @Test
    fun showsRememberSwitchAndReports() = runComposeUiTest {
        var reported: Boolean? = null
        setContent {
            MaterialTheme {
                PictureSizePanel(PictureSize.Default, 1f, presets, false, "hint", {}, { reported = it })
            }
        }
        onNodeWithText("Remember for this show").performClick()
        assertEquals(true, reported)
    }

    @Test
    fun buttonTogglesPopupClosed() = runComposeUiTest {
        val opens = mutableListOf<Boolean>()
        setContent {
            MaterialTheme {
                PictureSizeButton(PictureSize.Default, 1f, presets, false, "hint", {}, {}, { opens += it })
            }
        }
        onNodeWithContentDescription("Picture size").performClick()
        waitForIdle()
        onNodeWithText("Reset to Fit").assertExists()
        onNodeWithContentDescription("Picture size").performClick()
        waitForIdle()
        onAllNodes(hasText("Reset to Fit")).assertCountEquals(0)
        assertEquals(listOf(true, false), opens)
    }

    @Test
    fun showsZoomPercent() = runComposeUiTest {
        setContent {
            MaterialTheme {
                PictureSizePanel(PictureSize(PicturePreset.Fit, 1.5f), 1.5f, presets, false, "hint", {}, {})
            }
        }
        onNodeWithText("150%").assertExists()
    }

    @Test
    fun sliderShowsTheDrawnLevelNotThePresetZoom() = runComposeUiTest {
        setContent {
            MaterialTheme {
                // Fill on a wide screen draws at 150% of Fit while its zoom is still 1.
                PictureSizePanel(PictureSize(PicturePreset.Fill), 1.5f, presets, false, "hint", {}, {})
            }
        }
        onNodeWithContentDescription("Zoom").assert(hasProgress(150f))
    }

    private fun hasProgress(value: Float) = SemanticsMatcher("progress = $value") {
        it.config[SemanticsProperties.ProgressBarRangeInfo].current == value
    }
}
