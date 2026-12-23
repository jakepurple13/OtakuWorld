package com.programmersbox.kmpuiviews.presentation.components.ai

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AiPausedCardTest {
    private val line = "AI is paused because a model closed the app."

    @Test
    fun `is announced and turns AI on again with a tap`() = runComposeUiTest {
        var taps = 0
        setContent { MaterialTheme { AiPausedCard(onTurnOn = { taps++ }) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(line).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        onNodeWithText("Turn on again").assertTouchHeightIsEqualTo(48.dp).performClick()
        assertEquals(1, taps)
    }

    @Test
    fun `fits a narrow screen with large text`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                MaterialTheme { AiPausedCard(onTurnOn = {}, modifier = Modifier.width(288.dp)) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(line).assertIsDisplayed()
        onNodeWithText("Turn on again").assertIsDisplayed()
    }
}
