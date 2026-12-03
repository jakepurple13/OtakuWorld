package com.programmersbox.kmpuiviews.theme.peel

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ColorKeyTest {
    @Test
    fun equalColorsGiveEqualKeys() {
        val a = lightColorScheme().copy(surface = Color.Red)
        val b = lightColorScheme().copy(surface = Color.Red)
        assertEquals(a.colorKey(), b.colorKey())
    }

    @Test
    fun oneChangedFieldChangesKey() {
        val a = lightColorScheme()
        val b = a.copy(surface = Color.Red)
        assertNotEquals(a.colorKey(), b.colorKey())
    }
}
