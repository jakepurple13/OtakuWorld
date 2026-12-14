package com.programmersbox.manga.shared.translate

import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterTranslateRequestsTest {
    private val koEn = ChapterPair(source = "ko", target = "en", style = LetterStyle())

    /** The scopes [requests] made, cancelled after each test. */
    private val scopes = mutableListOf<CoroutineScope>()

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also { scopes += it }

    private fun requests(setup: FakeChapterSetup, queue: FakeChapterQueue) = ChapterTranslateRequests(
        queue = queue,
        setup = setup,
        notifier = DefaultInAppNotifier(scope()),
        scope = scope(),
        io = Dispatchers.Unconfined,
    )

    @AfterTest
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    @Test
    fun promptBlocksUncoveredLanguage() {
        val queue = FakeChapterQueue()
        val requests = requests(FakeChapterSetup(pair = koEn, noReader = setOf("ko")), queue)
        requests.request(listOf(chapter(1)), "M", "https://m")

        val prompt = assertNotNull(requests.prompt.value)
        assertEquals("ko", prompt.noReader)
        assertFalse(prompt.ready)
        requests.confirm()
        assertTrue(queue.enqueued.isEmpty())
        assertNotNull(requests.prompt.value)
    }

    @Test
    fun pickingACoveredFrom_clearsNoReader() {
        val requests = requests(FakeChapterSetup(pair = koEn, noReader = setOf("ko")), FakeChapterQueue())
        requests.request(listOf(chapter(1)), "M", "https://m")
        requests.setLanguages(null, "en")

        val prompt = assertNotNull(requests.prompt.value)
        assertNull(prompt.noReader)
        assertTrue(prompt.ready)
    }

    /** The chapters' shared stated language goes to [ChapterTranslateSetup.defaultPair], which decides the From. */
    @Test
    fun request_passesTheStatedLanguage() {
        val setup = FakeChapterSetup(pair = koEn)
        val queue = FakeChapterQueue()
        requests(setup, queue).request(listOf(chapterIn("ko-KR", 1)), "M", "https://m")

        assertEquals(listOf<String?>("ko"), setup.stated)
        assertEquals(listOf(listOf("https://m/1") to koEn), queue.enqueued)
    }

    @Test
    fun readerFilesMissing_isFlagged() {
        val setup = FakeChapterSetup(pair = koEn, noReader = setOf("ko"), filesMissing = true)
        val requests = requests(setup, FakeChapterQueue())
        requests.request(listOf(chapter(1)), "M", "https://m")

        val prompt = assertNotNull(requests.prompt.value)
        assertEquals("ko", prompt.noReader)
        assertTrue(prompt.readerFilesMissing)
        assertFalse(prompt.ready)
    }

    @Test
    fun statedSource_isTheSharedLanguageOnly() {
        assertEquals("ko", listOf(ChapterGroup(listOf(chapterIn("ko", 1), chapterIn("ko-KR", 2)), "M", "u")).statedSource())
        assertEquals("tl", listOf(ChapterGroup(listOf(chapterIn("fil", 1)), "M", "u")).statedSource())
        assertEquals("no", listOf(ChapterGroup(listOf(chapterIn("nb", 1), chapterIn("nn", 2)), "M", "u")).statedSource())
        assertNull(listOf(ChapterGroup(listOf(chapterIn("ko", 1), chapterIn("ja", 2)), "M", "u")).statedSource())
        assertNull(listOf(ChapterGroup(listOf(chapterIn("all", 1)), "M", "u")).statedSource())
        assertNull(listOf(ChapterGroup(listOf(chapter(1)), "M", "u")).statedSource())
    }

    @Test
    fun prompt_carriesTheFromRows() {
        val setup = FakeChapterSetup(seen = false)
        val requests = requests(setup, FakeChapterQueue())
        requests.request(listOf(chapter(1)), "M", "https://m")
        assertEquals(setup.rows, assertNotNull(requests.prompt.value).fromRows)
    }
}
