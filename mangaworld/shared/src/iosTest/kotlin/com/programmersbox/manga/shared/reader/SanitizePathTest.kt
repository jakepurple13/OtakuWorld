package com.programmersbox.manga.shared.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class SanitizePathTest {
    @Test
    fun charactersWithAMeaningInUrlsAreEscaped() {
        assertEquals("file:///manga/100%25%20%231%3F/001.png", sanitizePath("/manga/100% #1?/001.png"))
    }

    @Test
    fun aFileUrlStaysAsItIs() {
        assertEquals("file:///manga/a%20b.png", sanitizePath("file:///manga/a%20b.png"))
    }
}
