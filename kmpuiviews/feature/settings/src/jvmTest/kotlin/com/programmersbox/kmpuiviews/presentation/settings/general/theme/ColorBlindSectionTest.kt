package com.programmersbox.kmpuiviews.presentation.settings.general.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.kmpuiviews.theme.colorvision.ColorVisionMatrix
import com.programmersbox.kmpuiviews.theme.colorvision.LocalColorVisionMatrix
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ColorBlindSectionTest {

    @Test
    fun splitShownInCorrectMode() = runComposeUiTest {
        val matrix = ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Correct, 0.7f)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalColorVisionMatrix provides matrix) {
                    ColorBlindSection(
                        type = ColorBlindnessType.Deuteranopia,
                        onTypeChange = {},
                        mode = ColorVisionMode.Correct,
                        onModeChange = {},
                        strength = 0.7f,
                        onStrengthChange = {},
                    )
                }
            }
        }

        onNodeWithTag("cv_split_handle").assertExists()
        onNodeWithText("Original").assertIsDisplayed()
    }

    @Test
    fun splitHiddenInSimulateMode() = runComposeUiTest {
        val matrix = ColorVisionMatrix.of(ColorBlindnessType.Deuteranopia, ColorVisionMode.Simulate, 0.7f)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalColorVisionMatrix provides matrix) {
                    ColorBlindSection(
                        type = ColorBlindnessType.Deuteranopia,
                        onTypeChange = {},
                        mode = ColorVisionMode.Simulate,
                        onModeChange = {},
                        strength = 0.7f,
                        onStrengthChange = {},
                    )
                }
            }
        }

        onNodeWithTag("cv_split_handle").assertDoesNotExist()
        onNodeWithText("Original").assertDoesNotExist()
        onNodeWithText("Simulated").assertIsDisplayed()
    }

    @Test
    fun sliderDisabledWhenNone() = runComposeUiTest {
        setContent {
            MaterialTheme {
                ColorBlindSection(
                    type = ColorBlindnessType.None,
                    onTypeChange = {},
                    mode = ColorVisionMode.Correct,
                    onModeChange = {},
                    strength = 0.7f,
                    onStrengthChange = {},
                )
            }
        }

        onNodeWithTag("cv_strength").assertIsNotEnabled()
    }

    @Test
    fun modeChangeCallsBack() = runComposeUiTest {
        val calls = mutableListOf<ColorVisionMode>()
        setContent {
            MaterialTheme {
                ColorBlindSection(
                    type = ColorBlindnessType.Deuteranopia,
                    onTypeChange = {},
                    mode = ColorVisionMode.Correct,
                    onModeChange = { calls += it },
                    strength = 0.7f,
                    onStrengthChange = {},
                )
            }
        }

        onNodeWithText("Simulate").performClick()
        assertEquals(listOf(ColorVisionMode.Simulate), calls)
    }

    @Test
    fun strengthSetCallsBack() = runComposeUiTest {
        val calls = mutableListOf<Float>()
        setContent {
            MaterialTheme {
                ColorBlindSection(
                    type = ColorBlindnessType.Deuteranopia,
                    onTypeChange = {},
                    mode = ColorVisionMode.Correct,
                    onModeChange = {},
                    strength = 0.7f,
                    onStrengthChange = { calls += it },
                )
            }
        }

        onNodeWithTag("cv_strength").performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }
        waitForIdle()
        assertEquals(0.4f, calls.last())
        onNodeWithText("40%").assertIsDisplayed()
    }
}
