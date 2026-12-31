package com.programmersbox.kmpuiviews.translation

import kotlin.test.Test
import kotlin.test.assertEquals

class FileSizeTest {
    @Test
    fun fileSize_roundsToOneDecimal_orKilobytes() {
        assertEquals("10.5 MB", fileSize(10_502_045))
        assertEquals("49 KB", fileSize(48_538))
    }
}
