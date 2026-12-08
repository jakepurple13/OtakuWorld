package com.programmersbox.kmpuiviews.presentation.settings.blur

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.BlurKind
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurKindCarousel
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class BlurKindCardsTest {
    @Test
    fun selectingCardCallsOnSelect() = runComposeUiTest {
        var picked: BlurKind? = null
        setContent {
            MaterialTheme {
                BlurKindCarousel(selected = BlurKind.Native, onSelect = { picked = it })
            }
        }
        onNodeWithText("Haze Glass").assertExists()
        onNodeWithText("Haze Glass").performClick()
        assertEquals(BlurKind.HazeGlass, picked)
        onNode(isSelected() and hasText("Native")).assertIsSelected()
    }
}
