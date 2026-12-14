package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.presentation.components.SelectionTranslateMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChapterSelectionStateTest {

    private val service = ExampleService()

    private val chapters = List(10) {
        KmpChapterModel(
            name = "Chapter $it",
            url = "https://example.com/$it",
            uploaded = "",
            sourceUrl = "https://example.com/",
            source = service,
        )
    }

    private fun state(
        selected: List<KmpChapterModel>,
        readUrls: Set<String> = emptySet(),
        bookmarkedUrls: Set<String> = emptySet(),
        downloadStates: Map<String, ChapterDownloadUiState> = emptyMap(),
        canDownload: Boolean = true,
        supportsBatchDownload: Boolean = true,
        translationStates: Map<String, ChapterTranslationUiState> = emptyMap(),
        canTranslate: Boolean = true,
    ) = chapterSelectionUiState(
        selected = selected,
        totalChapters = chapters.size,
        readUrls = readUrls,
        bookmarkedUrls = bookmarkedUrls,
        downloadStates = downloadStates,
        canDownload = canDownload,
        supportsBatchDownload = supportsBatchDownload,
        translationStates = translationStates,
        canTranslate = canTranslate,
    )

    @Test
    fun `single selection shows single actions`() {
        val s = state(chapters.take(1))
        assertEquals(1, s.count)
        assertTrue(s.showSingleActions)
        assertTrue(s.selectAllEnabled)
        assertFalse(state(chapters.take(2)).showSingleActions)
    }

    @Test
    fun `all read flips to unread only when every selected is read`() {
        val picked = chapters.take(2)
        assertFalse(state(picked, readUrls = setOf(picked[0].url)).allRead)
        assertTrue(state(picked, readUrls = picked.map { it.url }.toSet()).allRead)
    }

    @Test
    fun `mixed bookmarks is not allBookmarked`() {
        val picked = chapters.take(2)
        assertFalse(state(picked, bookmarkedUrls = setOf(picked[0].url)).allBookmarked)
        assertTrue(state(picked, bookmarkedUrls = picked.map { it.url }.toSet()).allBookmarked)
    }

    @Test
    fun `download hidden when source cannot download`() {
        assertEquals(SelectionDownloadMode.Hidden, state(chapters.take(1), canDownload = false).downloadMode)
    }

    @Test
    fun `batch unsupported hides download for two or more`() {
        assertEquals(
            SelectionDownloadMode.Download,
            state(chapters.take(1), supportsBatchDownload = false).downloadMode
        )
        assertEquals(
            SelectionDownloadMode.Hidden,
            state(chapters.take(2), supportsBatchDownload = false).downloadMode
        )
        val picked = chapters.take(2)
        assertEquals(
            SelectionDownloadMode.Hidden,
            state(
                picked,
                downloadStates = picked.associate { it.url to ChapterDownloadUiState.Downloaded },
                supportsBatchDownload = false,
            ).downloadMode
        )
    }

    @Test
    fun `all downloaded shows delete`() {
        val picked = chapters.take(2)
        assertEquals(
            SelectionDownloadMode.Delete,
            state(picked, downloadStates = picked.associate { it.url to ChapterDownloadUiState.Downloaded }).downloadMode
        )
        assertEquals(
            SelectionDownloadMode.Delete,
            state(
                picked.take(1),
                downloadStates = mapOf(picked[0].url to ChapterDownloadUiState.Downloaded),
                supportsBatchDownload = false,
            ).downloadMode
        )
    }

    @Test
    fun `chaptersToDownload skips downloaded and queued`() {
        val (a, b, c, d) = chapters.take(4)
        val s = state(
            listOf(a, b, c, d),
            downloadStates = mapOf(
                a.url to ChapterDownloadUiState.Downloaded,
                b.url to ChapterDownloadUiState.Queued,
                c.url to ChapterDownloadUiState.None,
            ),
        )
        assertEquals(SelectionDownloadMode.Download, s.downloadMode)
        assertEquals(listOf(c, d), s.chaptersToDownload)
    }

    @Test
    fun `selectAll disabled when everything selected`() {
        assertFalse(state(chapters).selectAllEnabled)
    }

    @Test
    fun translateMode_hiddenWhenUnsupported() {
        assertEquals(SelectionTranslateMode.Hidden, state(chapters.take(1), canTranslate = false).translateMode)
        assertEquals(SelectionTranslateMode.Hidden, state(emptyList()).translateMode)
    }

    @Test
    fun translateMode_cancelWhenAllRunning() {
        val (a, b, c) = chapters.take(3)
        val s = state(
            listOf(a, b, c),
            translationStates = mapOf(
                a.url to ChapterTranslationUiState.Queued(downloading = true),
                b.url to ChapterTranslationUiState.WaitingForWifi(done = 6, total = 19),
                c.url to ChapterTranslationUiState.Translating(done = 7, total = 22),
            ),
        )
        assertEquals(SelectionTranslateMode.Cancel, s.translateMode)
    }

    @Test
    fun translateMode_translateOtherwise() {
        val (a, b) = chapters.take(2)
        val running = mapOf(a.url to ChapterTranslationUiState.Translating(done = 1, total = 5))
        assertEquals(SelectionTranslateMode.Translate, state(listOf(a, b), translationStates = running).translateMode)
        assertEquals(SelectionTranslateMode.Translate, state(listOf(b)).translateMode)
        listOf(
            ChapterTranslationUiState.Translated("en"),
            ChapterTranslationUiState.Failed("Network timeout"),
            ChapterTranslationUiState.None,
        ).forEach { done ->
            assertEquals(SelectionTranslateMode.Translate, state(listOf(a), translationStates = mapOf(a.url to done)).translateMode)
        }
    }

    @Test
    fun nextChaptersInReadingOrder_thisAndFourNewer_stopsAtEnd() {
        // Index 0 is the newest chapter, so reading order runs toward index 0.
        assertEquals(
            listOf(7, 6, 5, 4, 3).map(chapters::get),
            nextChaptersInReadingOrder(chapters, chapters[7]),
        )
        assertEquals(
            listOf(2, 1, 0).map(chapters::get),
            nextChaptersInReadingOrder(chapters, chapters[2]),
        )
        assertEquals(listOf(chapters[0]), nextChaptersInReadingOrder(chapters, chapters[0]))
        assertEquals(
            listOf(9, 8).map(chapters::get),
            nextChaptersInReadingOrder(chapters, chapters[9], count = 2),
        )
    }

    @Test
    fun nextChaptersInReadingOrder_unknownChapter_isEmpty() {
        val other = chapters[0].copy(url = "https://example.com/missing")
        assertEquals(emptyList(), nextChaptersInReadingOrder(chapters, other))
    }

    @Test
    fun nextChaptersToTranslate_dropsTranslated_withoutRefill() {
        val states = mapOf(
            chapters[5].url to ChapterTranslationUiState.Translated("en"),
            chapters[2].url to ChapterTranslationUiState.Translated("en"),
            chapters[6].url to ChapterTranslationUiState.Failed("timeout"),
        )
        // Window 7..3; 5 is dropped and 2 (outside the window) is not pulled in.
        assertEquals(
            listOf(7, 6, 4, 3).map(chapters::get),
            nextChaptersToTranslate(chapters, chapters[7], states),
        )
    }

    @Test
    fun nextChaptersToTranslate_allTranslated_isEmpty() {
        val states = (3..7).associate { chapters[it].url to ChapterTranslationUiState.Translated("en") }
        assertEquals(emptyList(), nextChaptersToTranslate(chapters, chapters[7], states))
    }
}
