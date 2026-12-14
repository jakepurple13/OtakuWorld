package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TranslateActionButtonTest {

    @Test
    fun tap_callsOnClick() = runComposeUiTest {
        var clicks = 0
        var longClicks = 0
        setContent {
            TranslateActionButton(
                mode = SelectionTranslateMode.Translate,
                count = 2,
                onClick = { clicks++ },
                onLongClick = { longClicks++ },
            )
        }
        onNodeWithContentDescription("Translate 2 chapters").performClick()
        assertEquals(1, clicks)
        assertEquals(0, longClicks)
    }

    @Test
    fun longPress_callsOnLongClick() = runComposeUiTest {
        var clicks = 0
        var longClicks = 0
        setContent {
            TranslateActionButton(
                mode = SelectionTranslateMode.Translate,
                count = 1,
                onClick = { clicks++ },
                onLongClick = { longClicks++ },
            )
        }
        onNodeWithContentDescription("Translate chapter").performTouchInput { longClick() }
        assertEquals(0, clicks)
        assertEquals(1, longClicks)
    }

    @Test
    fun cancelMode_longPress_noop() = runComposeUiTest {
        var longClicks = 0
        setContent {
            TranslateActionButton(
                mode = SelectionTranslateMode.Cancel,
                count = 1,
                onClick = {},
                onLongClick = { longClicks++ },
            )
        }
        onNodeWithContentDescription("Cancel translation").performTouchInput { longClick() }
        assertEquals(0, longClicks)
    }
}
