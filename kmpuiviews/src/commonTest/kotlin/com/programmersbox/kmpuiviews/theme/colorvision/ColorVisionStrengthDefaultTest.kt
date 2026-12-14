package com.programmersbox.kmpuiviews.theme.colorvision

import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.datastore.Settings
import kotlin.test.Test
import kotlin.test.assertEquals

class ColorVisionStrengthDefaultTest {
    @Test
    fun missingStrengthReadsAs70Percent() {
        assertEquals(0.7f, Settings().colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT)
        // A stored message written before the field existed decodes with it unset.
        val stored = Settings.ADAPTER.decode(Settings().encode())
        assertEquals(0.7f, stored.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT)
    }
}
