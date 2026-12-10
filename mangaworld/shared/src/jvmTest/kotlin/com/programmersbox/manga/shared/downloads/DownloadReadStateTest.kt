package com.programmersbox.manga.shared.downloads

import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.manga.shared.downloads.ChapterReadState.Read
import com.programmersbox.manga.shared.downloads.ChapterReadState.Unread
import com.programmersbox.manga.shared.downloads.ChapterReadState.Untracked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadReadStateTest {

    private fun sc(url: String) = DownloadSidecar(chapterUrl = url, chapterName = url, itemUrl = "item", source = "src")

    private fun chapters(vararg folders: String) = folders.associateWith { emptyList<DownloadedChapters>() }

    @Test
    fun `sidecar url in read set is Read`() {
        assertEquals(
            mapOf("a/1" to Read, "a/2" to Unread, "a/3" to Untracked),
            readStates(mapOf("a/1" to sc("u1"), "a/2" to sc("u2"), "a/3" to null), setOf("u1"))
        )
    }

    @Test
    fun `duplicate chapter url shares state`() {
        assertEquals(
            mapOf("a/1" to Read, "a/1b" to Read),
            readStates(mapOf("a/1" to sc("u1"), "a/1b" to sc("u1")), setOf("u1"))
        )
    }

    @Test
    fun `filter keeps`() {
        assertTrue(DownloadFilter.All.keeps(Untracked))
        assertTrue(DownloadFilter.All.keeps(null))
        assertTrue(DownloadFilter.Unread.keeps(Unread))
        assertFalse(DownloadFilter.Unread.keeps(Untracked))
        assertFalse(DownloadFilter.Unread.keeps(null))
        assertTrue(DownloadFilter.Read.keeps(Read))
        assertFalse(DownloadFilter.Read.keeps(Unread))
    }

    @Test
    fun `unread filter drops fully read manga`() {
        val downloaded = mapOf("a" to chapters("a/1", "a/2"), "b" to chapters("b/1"))
        val states = mapOf("a/1" to Read, "a/2" to Unread, "b/1" to Read)
        assertEquals(mapOf("a" to chapters("a/2")), downloaded.filteredBy(DownloadFilter.Unread, states))
    }

    @Test
    fun `all filter returns input unchanged`() {
        val downloaded = mapOf("a" to chapters("a/1", "a/2"), "b" to chapters("b/1"))
        val states = mapOf("a/1" to Read, "a/2" to Untracked)
        assertEquals(downloaded, downloaded.filteredBy(DownloadFilter.All, states))
    }

    @Test
    fun `selecting a manga under a filter only takes its visible chapters`() {
        val folders = listOf("a/1", "a/2", "a/3")
        val states = mapOf("a/1" to Read, "a/2" to Unread, "a/3" to Untracked)
        val visible = DownloadFilter.Unread.visibleFolders(folders, states)
        assertEquals(listOf("a/2"), visible)
        assertEquals(setOf("a/2"), emptySet<String>().toggleManga(visible))
        assertEquals(folders, DownloadFilter.All.visibleFolders(folders, states))
    }

    @Test
    fun `thumbnail sample size halves until the page fits twice the slot`() {
        assertEquals(1, thumbnailSampleSize(width = 100, height = 150, targetWidth = 100, targetHeight = 150))
        assertEquals(4, thumbnailSampleSize(width = 800, height = 1200, targetWidth = 100, targetHeight = 140))
        assertEquals(8, thumbnailSampleSize(width = 1600, height = 2400, targetWidth = 100, targetHeight = 140))
        assertEquals(1, thumbnailSampleSize(width = 0, height = 0, targetWidth = 100, targetHeight = 140))
    }

    @Test
    fun `bulk mark read changes only tracked unread chapters and counts untracked as skipped`() {
        val states = mapOf("a/1" to Read, "a/2" to Unread, "a/3" to Untracked, "b/1" to Unread)
        assertEquals(BulkRead(toChange = listOf("a/2", "b/1"), skipped = 1), bulkRead(listOf("a/1", "a/2", "a/3", "b/1"), states, read = true))
        assertEquals(BulkRead(toChange = listOf("a/1"), skipped = 1), bulkRead(listOf("a/1", "a/2", "a/3", "b/1"), states, read = false))
    }

    @Test
    fun `bulk mark read of an all-read selection changes nothing`() {
        val states = mapOf("a/1" to Read, "a/2" to Read)
        assertEquals(BulkRead(toChange = emptyList(), skipped = 0), bulkRead(listOf("a/1", "a/2"), states, read = true))
    }

    @Test
    fun `toChapterWatched maps fields`() {
        val watched = DownloadSidecar(chapterUrl = "c-url", chapterName = "Chapter 3", itemUrl = "i-url", source = "src").toChapterWatched()
        assertEquals("c-url", watched.url)
        assertEquals("Chapter 3", watched.name)
        assertEquals("i-url", watched.favoriteUrl)
    }

    @Test
    fun `mixed folder counts only tracked`() {
        val folders = listOf("a/1", "a/2", "a/3")
        val states = mapOf("a/1" to Unread, "a/2" to Untracked, "a/3" to Read)
        assertEquals(1, unreadCount(folders, states))
        assertTrue(hasUntracked(folders, states))
        assertFalse(hasUntracked(listOf("a/1", "a/3"), states))
    }
}
