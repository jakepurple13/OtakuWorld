package com.programmersbox.kmpuiviews.presentation.dictionary

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DictionaryContainerKeyTest {
    @Test
    fun dictionaryKeyCompact() {
        val key = dictionarySharedKey(7L, WindowWidthSizeClass.Compact)
        assertNotNull(key)
        assertEquals("7", key.item.url)
    }

    @Test
    fun dictionaryKeyExpandedIsNull() {
        assertNull(dictionarySharedKey(7L, WindowWidthSizeClass.Expanded))
    }
}
