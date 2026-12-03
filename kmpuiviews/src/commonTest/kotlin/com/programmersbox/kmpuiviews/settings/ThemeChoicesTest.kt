package com.programmersbox.kmpuiviews.settings

import com.programmersbox.datastore.ThemeColor
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.themeChoices
import com.programmersbox.kmpuiviews.presentation.settings.general.theme.themeLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ThemeChoicesTest {
    @Test
    fun choicesSkipCustomAndStartWithDynamic() {
        assertEquals(9, themeChoices.size)
        assertFalse(ThemeColor.Custom in themeChoices)
        assertEquals(ThemeColor.Dynamic, themeChoices.first())
    }

    @Test
    fun dynamicIsWallpaper() = assertEquals("Wallpaper", themeLabel(ThemeColor.Dynamic))

    @Test
    fun myEyesIsSpaced() = assertEquals("My eyes", themeLabel(ThemeColor.MyEyes))

    @Test
    fun othersUseName() = assertEquals("Blue", themeLabel(ThemeColor.Blue))
}
