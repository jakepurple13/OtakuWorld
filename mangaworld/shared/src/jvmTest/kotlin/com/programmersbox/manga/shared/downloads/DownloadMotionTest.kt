package com.programmersbox.manga.shared.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadMotionTest {

    @Test
    fun `digitAt reads each place and stops past the leading digit`() {
        assertEquals(7, 107.digitAt(0))
        assertEquals(0, 107.digitAt(1))
        assertEquals(1, 107.digitAt(2))
        assertNull(107.digitAt(3))
    }

    @Test
    fun `digitAt keeps a lone zero`() {
        assertEquals(0, 0.digitAt(0))
        assertNull(0.digitAt(1))
    }

    private fun chapters(vararg folders: String) = folders.associateWith { emptyList<DownloadedChapters>() }

    private val downloaded = mapOf(
        "a" to chapters("a/1", "a/2"),
        "b" to chapters("b/1", "b/2", "b/3"),
        "c" to chapters("c/1"),
    )

    @Test
    fun `whole manga dissolve as one block and partial ones by chapter, in list order`() {
        val order = setOf("a/1", "a/2", "b/3", "b/1").dissolveOrder(downloaded)
        assertEquals(mapOf(mangaDissolveKey("a") to 0, "b/1" to 1, "b/3" to 2), order)
    }

    @Test
    fun `nothing selected dissolves nothing`() {
        assertEquals(emptyMap(), emptySet<String>().dissolveOrder(downloaded))
    }

    @Test
    fun `dissolve ends after the last row's stagger and run`() {
        assertEquals(DISSOLVE_MS.toLong(), emptyMap<String, Int>().dissolveEndMillis())
        assertEquals(2L * DISSOLVE_STAGGER_MS + DISSOLVE_MS, mapOf("a" to 0, "b" to 2).dissolveEndMillis())
    }
}
