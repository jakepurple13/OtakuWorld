package com.programmersbox.manga.shared.downloads

import androidx.compose.ui.state.ToggleableState
import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadSelectionTest {

    private val manga = listOf("a/1", "a/2", "a/3")

    private fun chapters(vararg folders: String) = folders.associateWith { emptyList<DownloadedChapters>() }

    private val downloaded = mapOf(
        "a" to chapters("a/1", "a/2", "a/3"),
        "b" to chapters("b/1"),
    )

    @Test
    fun `manga state follows its chapters`() {
        assertEquals(ToggleableState.Off, emptySet<String>().mangaState(manga))
        assertEquals(ToggleableState.Indeterminate, setOf("a/2").mangaState(manga))
        assertEquals(ToggleableState.On, manga.toSet().mangaState(manga))
    }

    @Test
    fun `toggling a partly selected manga selects all of it`() {
        assertEquals(manga.toSet(), setOf("a/2").toggleManga(manga))
    }

    @Test
    fun `toggling a fully selected manga clears it and keeps others`() {
        assertEquals(setOf("b/1"), (manga + "b/1").toSet().toggleManga(manga))
    }

    @Test
    fun `toggle chapter adds and removes`() {
        assertEquals(setOf("a/1"), emptySet<String>().toggleChapter("a/1"))
        assertEquals(emptySet(), setOf("a/1").toggleChapter("a/1"))
    }

    @Test
    fun `keepOnly drops deleted chapters`() {
        assertEquals(setOf("a/1"), setOf("a/1", "gone/1").keepOnly(downloaded))
    }

    @Test
    fun `mangaCount counts manga with any selected chapter`() {
        assertEquals(2, setOf("a/2", "b/1").mangaCount(downloaded))
        assertEquals(0, emptySet<String>().mangaCount(downloaded))
    }
}
