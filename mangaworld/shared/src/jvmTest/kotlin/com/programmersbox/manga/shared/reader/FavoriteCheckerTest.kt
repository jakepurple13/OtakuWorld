package com.programmersbox.manga.shared.reader

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoriteCheckerTest {

    @Test
    fun `asks after a few chapters`() {
        assertTrue(ReadViewModel.FavoriteChecker(hasShown = false, count = 3).shouldShow)
    }

    @Test
    fun `never asks once a downloaded chapter was read`() {
        assertFalse(ReadViewModel.FavoriteChecker(hasShown = false, count = 3, readDownloaded = true).shouldShow)
    }

    @Test
    fun `reading downloaded survives later count changes`() {
        val checker = ReadViewModel.FavoriteChecker(hasShown = false, count = 0, readDownloaded = true)
        assertFalse(checker.copy(count = 10).shouldShow)
    }
}
