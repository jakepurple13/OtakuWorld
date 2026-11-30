package com.programmersbox.kmpuiviews.updates

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadyBannerTextTest {
    @Test
    fun titleIsShortAndVersionIsInSubtitle() {
        val text = readyBannerText(appName = "MangaWorld", version = "99.0.0")
        assertEquals("Update ready", text.title)
        assertEquals("MangaWorld 99.0.0 · downloaded in the background", text.subtitle)
    }
}
