package com.programmersbox.kmpuiviews.blurkind

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.blurkind.glassShape
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import dev.chrisbanes.haze.glass.GlassDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GlassShapeTest {
    @Test
    fun glassShapeConvertsAndFallsBack() {
        assertIs<ContinuousRoundedCornerShape>(glassShape(RoundedCornerShape(12.dp), continuous = true))
        assertIs<RoundedCornerShape>(glassShape(RoundedCornerShape(12.dp), continuous = false))
        assertEquals(GlassDefaults.continuousShape, glassShape(RectangleShape, continuous = true))
    }
}
