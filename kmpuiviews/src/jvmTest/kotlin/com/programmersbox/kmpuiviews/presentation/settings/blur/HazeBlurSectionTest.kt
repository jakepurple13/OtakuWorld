package com.programmersbox.kmpuiviews.presentation.settings.blur

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.BlurKind
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeBlurOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeOptionsInfo
import com.programmersbox.kmpuiviews.presentation.settings.general.BlurSettingsContent
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.HazeBlurSection
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.LiquidGlassValues
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.NativeBlurValues
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class HazeBlurSectionTest {

    @Test
    fun familyTapSelectsDefault() = runComposeUiTest {
        var options by mutableStateOf(HazeBlurOptionsInfo())
        setContent {
            MaterialTheme {
                HazeBlurSection(
                    options = options,
                    progressive = true,
                    moreExpanded = false,
                    onOptions = { options = it },
                    onProgressive = {},
                    onToggleMore = {},
                )
            }
        }
        onNodeWithText("Cupertino").performClick()
        waitForIdle()
        assertEquals("Cupertino.Regular", options.materialId)
        assertEquals(24f, options.blurRadius)
        assertEquals(0.82f, options.tint)
    }

    @Test
    fun editedHintAppears() = runComposeUiTest {
        var options by mutableStateOf(HazeBlurOptionsInfo().withMaterial("Haze.Thin"))
        var onOptions: (HazeBlurOptionsInfo) -> Unit = {}
        setContent {
            MaterialTheme {
                onOptions = { options = it }
                HazeBlurSection(
                    options = options,
                    progressive = true,
                    moreExpanded = true,
                    onOptions = onOptions,
                    onProgressive = {},
                    onToggleMore = {},
                )
            }
        }
        onNodeWithText("Edited in More options.", substring = true).assertDoesNotExist()
        runOnIdle { onOptions(options.copy(tint = 0.3f)) }
        waitForIdle()
        onNodeWithText("Edited in More options.", substring = true).assertExists()
    }

    @Test
    fun fadeRowsOnlyWhenProgressive() = runComposeUiTest {
        var progressive by mutableStateOf(false)
        setContent {
            MaterialTheme {
                HazeBlurSection(
                    options = HazeBlurOptionsInfo(),
                    progressive = progressive,
                    moreExpanded = true,
                    onOptions = {},
                    onProgressive = { progressive = it },
                    onToggleMore = {},
                )
            }
        }
        onNodeWithText("Fade length").assertDoesNotExist()
        onNodeWithText("Fewer options (4)").assertExists()
        progressive = true
        waitForIdle()
        onNodeWithText("Fade length").assertExists()
        onNodeWithText("Fewer options (6)").assertExists()
    }

    @Test
    fun moreOptionsSurvivesResetAllAndShowBlur() = runComposeUiTest {
        var showBlur by mutableStateOf(true)
        var haze by mutableStateOf(HazeBlurOptionsInfo().withMaterial("Fluent.Mica").copy(noise = 0.3f))
        var progressive by mutableStateOf(false)
        setContent {
            MaterialTheme {
                BlurSettingsContent(
                    showBlur = showBlur,
                    onShowBlur = { showBlur = it },
                    blurKind = BlurKind.Haze,
                    onBlurKind = {},
                    native = NativeBlurValues.Default,
                    onNative = {},
                    haze = haze,
                    onHaze = { haze = it },
                    progressive = progressive,
                    onProgressive = { progressive = it },
                    hazeGlass = HazeOptionsInfo(),
                    onHazeGlass = {},
                    liquidGlass = LiquidGlassValues.Default,
                    onLiquidGlass = {},
                    preview = { Spacer(it.height(40.dp)) },
                )
            }
        }
        onNodeWithText("More options (4)").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Fewer options (4)").assertExists()

        onNodeWithText("Reset all").performScrollTo().performClick()
        waitForIdle()
        assertEquals(HazeBlurOptionsInfo(), haze)
        assertTrue(progressive)
        onNodeWithText("Fewer options (6)").assertExists()

        // The hero scrolled out of the lazy list; the outer LazyColumn is the first scrollable node.
        onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey("hero")
        onNode(isToggleable()).performClick()
        waitForIdle()
        assertEquals(false, showBlur)
        onNodeWithText("Fewer options", substring = true).assertDoesNotExist()
        onNode(isToggleable()).performClick()
        waitForIdle()
        onNodeWithText("Fewer options (6)").assertExists()
    }
}
