package com.programmersbox.kmpuiviews.presentation.components.settings

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SettingsTitleKeyTest {
    @Test
    fun compactGivesKey() {
        val key = settingsTitleKey(Screen.Settings.Appearance, WindowWidthSizeClass.Compact)
        assertNotNull(key)
        assertEquals(Screen.Settings.Appearance.route, key.item.url)
    }

    @Test
    fun expandedGivesNull() {
        assertNull(settingsTitleKey(Screen.Settings.Appearance, WindowWidthSizeClass.Expanded))
    }
}
