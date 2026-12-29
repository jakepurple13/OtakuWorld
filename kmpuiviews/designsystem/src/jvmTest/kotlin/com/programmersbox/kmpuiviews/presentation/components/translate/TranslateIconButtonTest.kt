package com.programmersbox.kmpuiviews.presentation.components.translate

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TranslateIconButtonTest {

    @Test
    fun `a hold calls onHold and not onClick`() = runComposeUiTest {
        var clicks = 0
        var holds = 0
        setContent { TranslateIconButton(on = false, onClick = { clicks++ }, description = "Translate", onHold = { holds++ }) }
        // longClick presses past the long-press timeout and lifts.
        onNodeWithContentDescription("Translate").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(1, holds)
        assertEquals(0, clicks)
    }

    @Test
    fun `a short press clicks`() = runComposeUiTest {
        var clicks = 0
        var holds = 0
        setContent { TranslateIconButton(on = true, onClick = { clicks++ }, description = "Translate", onHold = { holds++ }) }
        onNodeWithContentDescription("Translate").performClick()
        waitForIdle()
        assertEquals(0, holds)
        assertEquals(1, clicks)
    }
}
