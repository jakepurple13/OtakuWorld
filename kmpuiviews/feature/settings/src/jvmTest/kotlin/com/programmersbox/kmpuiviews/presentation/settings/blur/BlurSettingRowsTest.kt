package com.programmersbox.kmpuiviews.presentation.settings.blur

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurSegmentedRow
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurSliderRow
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.MoreOptionsSection
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class)
class BlurSettingRowsTest {
    @Test
    fun resetHiddenAtDefaultShownWhenChanged() = runComposeUiTest {
        val value = mutableFloatStateOf(20f)
        var received: Float? = null
        setContent {
            BlurSliderRow(
                label = "Blur radius",
                value = value.floatValue,
                default = 20f,
                range = 0f..40f,
                step = 1f,
                format = { "${it.roundToInt()} dp" },
                onValueChange = { received = it },
            )
        }
        onNodeWithContentDescription("Reset Blur radius").assertDoesNotExist()
        value.floatValue = 30f
        waitForIdle()
        onNodeWithContentDescription("Reset Blur radius").assertExists()
        onNodeWithContentDescription("Reset Blur radius").performClick()
        assertEquals(20f, received)
    }

    @Test
    fun valueTextUsesFormat() = runComposeUiTest {
        setContent {
            BlurSliderRow(
                label = "Blur radius",
                value = 24f,
                default = 20f,
                range = 0f..40f,
                step = 1f,
                format = { "${it.roundToInt()} dp" },
                onValueChange = {},
            )
        }
        onNodeWithText("24 dp").assertExists()
    }

    @Test
    fun moreOptionsTogglesContent() = runComposeUiTest {
        var toggled = 0
        setContent {
            MoreOptionsSection(expanded = false, count = 6, onToggle = { toggled++ }) { Text("child") }
        }
        onNodeWithText("More options (6)").assertExists()
        onNodeWithText("child").assertDoesNotExist()
        onNodeWithText("More options (6)").performClick()
        assertEquals(1, toggled)
    }

    @Test
    fun moreOptionsExpandedShowsContent() = runComposeUiTest {
        setContent {
            MoreOptionsSection(expanded = true, count = 6, onToggle = {}) { Text("child") }
        }
        onNodeWithText("child").assertExists()
        onNodeWithText("Fewer options (6)").assertExists()
    }

    @Test
    fun segmentedWarningShown() = runComposeUiTest {
        val warning = "Performance quality draws these as circular. Pick Balanced or Quality to see them."
        setContent {
            Column {
                BlurSegmentedRow(
                    label = "Edge",
                    options = listOf(1 to "One", 2 to "Two"),
                    selected = 1,
                    default = 1,
                    onSelect = {},
                    warning = warning,
                )
            }
        }
        onNodeWithText(warning).assertExists()
    }
}
