package com.programmersbox.manga.shared.translate

import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterTranslateRequestsTest {
    private val koEn = ChapterPair(source = "ko", target = "en", style = LetterStyle())

    private fun requests(setup: FakeChapterSetup, queue: FakeChapterQueue) = ChapterTranslateRequests(
        queue = queue,
        setup = setup,
        notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        io = Dispatchers.Unconfined,
    )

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

    @Test
    fun prompt_carriesTheFromRows() {
        val setup = FakeChapterSetup(seen = false)
        val requests = requests(setup, FakeChapterQueue())
        requests.request(listOf(chapter(1)), "M", "https://m")
        assertEquals(setup.rows, assertNotNull(requests.prompt.value).fromRows)
    }
}
