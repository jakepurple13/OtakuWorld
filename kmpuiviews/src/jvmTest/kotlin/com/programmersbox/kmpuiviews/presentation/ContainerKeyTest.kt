package com.programmersbox.kmpuiviews.presentation

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import com.programmersbox.kmpuiviews.presentation.dictionary.dictionarySharedKey
import com.programmersbox.kmpuiviews.presentation.settings.lists.customListSharedKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ContainerKeyTest {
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

    @Test
    fun customListKeyCompact() {
        val key = customListSharedKey("abc", WindowWidthSizeClass.Compact)
        assertNotNull(key)
        assertEquals("abc", key.item.url)
    }

    @Test
    fun customListKeyExpandedIsNull() {
        assertNull(customListSharedKey("abc", WindowWidthSizeClass.Expanded))
    }
}
