package com.programmersbox.lnreader

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpConfigurableApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.lnreader.repo.LnPluginEntry
import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnNovelItem
import com.programmersbox.lnreader.runtime.LnPluginCalls
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Collections
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PATH = "novel/foo"
private const val SITE = "https://site.com/"
private const val NOVEL_URL = "https://site.com/novel/foo#lnr=novel%2Ffoo"
private const val AGENT = "TestAgent/1.0"

class LnReaderApiServiceTest {
    private val dir = Files.createTempDirectory("lnservice").toFile()
    private val cache = LnChapterCache(dir)
    private val calls = FakeCalls()

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private class FakeCalls : LnPluginCalls {
        val lists: MutableList<Pair<Int, Boolean>> = Collections.synchronizedList(mutableListOf())
        val searches = mutableListOf<Pair<String, Int>>()
        val novelPaths = mutableListOf<String>()
        val chapterPaths = mutableListOf<String>()
        val pages: MutableList<String> = Collections.synchronizedList(mutableListOf())

        var items = listOf(LnNovelItem("Foo", PATH, "https://cdn.com/foo.jpg"))
        var novel: suspend () -> LnNovel = { LnNovel("Foo", PATH) }
        var page: suspend (page: Int) -> List<LnChapter> = { error("No pages") }
        var chapter: suspend () -> String = { "<p>Text</p>" }

        override suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> {
            lists += page to latest
            return items
        }

        override suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> {
            searches += term to page
            return items
        }

        override suspend fun parseNovel(path: String): LnNovel {
            novelPaths += path
            return novel()
        }

        override suspend fun parsePage(path: String, page: String): List<LnChapter> {
            assertEquals(PATH, path)
            pages += page
            return page(page.toInt())
        }

        override suspend fun parseChapter(path: String): String {
            chapterPaths += path
            return chapter()
        }
    }

    private fun plugin(
        site: String = SITE,
        lang: String = "English",
        imageHeaders: Map<String, String> = mapOf("Referer" to SITE),
        hasLatest: Boolean = true,
        hasParsePage: Boolean = true,
    ) = InstalledLnPlugin(
        repoKey = "github.com/a/b",
        entry = LnPluginEntry("foo", "Foo Site", SITE, lang, "1.0.0", "https://plugins.test/foo.js"),
        info = LnPluginInfo("foo", "Foo Site", site, "1.0.0", emptyMap(), imageHeaders, hasLatest, hasParsePage),
    )

    private fun service(plugin: InstalledLnPlugin = plugin()) = LnReaderApiService({ plugin }, calls, { cache }, AGENT)

    /** What the app makes from a favorite. */
    private fun KmpApiService.item(url: String = NOVEL_URL) = KmpItemModel("Saved title", "", url, "", this)

    private fun KmpApiService.chapter(url: String) = KmpChapterModel("Chapter", url, "", NOVEL_URL, this)

    private suspend fun chapterPaths(service: KmpApiService = service()) =
        service.itemInfo(service.item()).chapters.map { LnUrl.pathOf(it.url, SITE) }

    // Lists

    @Test
    fun `service identity`() {
        val service = service()
        assertEquals("lnreader:foo", service.serviceName)
        assertEquals("Foo Site (en)", service.displayName)
        assertEquals("en", service.language)
        assertEquals(SITE, service.baseUrl)
        assertTrue(service.canScroll)
        assertFalse(service.canDownload)
        assertFalse(service is KmpConfigurableApiService)
        assertIs<KmpConfigurableApiService>(ConfigurableLnReaderApiService({ plugin() }, calls, { cache }, AGENT))

        assertEquals("all", service(plugin(lang = "Multi")).language)
        val unknown = service(plugin(lang = "Klingon"))
        assertNull(unknown.language)
        assertEquals("Foo Site", unknown.displayName)
        assertEquals(SITE, service(plugin(site = "")).baseUrl)
        assertEquals("http://komga.local/", service(plugin(site = "http://komga.local/")).baseUrl)
        assertEquals(SITE, service(plugin().copy(info = null)).baseUrl)
    }

    @Test
    fun `recent asks for the latest and allList does not`() = runBlocking {
        service().recent(2)
        service().allList(3)

        assertEquals(listOf(2 to true, 3 to false), calls.lists.toList())
        assertEquals(SecondList.Popular, service().secondList)
        assertEquals(SecondList.SameAsRecent, service(plugin(hasLatest = false)).secondList)
    }

    @Test
    fun `items carry what the cover needs`() = runBlocking {
        calls.items = listOf(
            LnNovelItem("Foo", PATH, "https://cdn.com/foo.jpg"),
            LnNovelItem(" ", "novel/bar", "/covers/bar.jpg", "https://site.com/n/bar"),
            LnNovelItem("Baz", "novel/baz", "//cdn.com/baz.jpg"),
            LnNovelItem("None", "novel/none", null),
            LnNovelItem("Odd", "novel/odd", "file:///etc/hosts"),
        )
        val service = service()

        val items = service.search("foo", 2, emptyList())

        assertEquals(listOf("foo" to 2), calls.searches)
        assertEquals(listOf("Foo", "novel/bar", "Baz", "None", "Odd"), items.map { it.title })
        assertEquals(NOVEL_URL, items[0].url)
        assertEquals("https://site.com/n/bar#lnr=novel%2Fbar", items[1].url)
        assertEquals(
            listOf("https://cdn.com/foo.jpg", "https://site.com/covers/bar.jpg", "https://cdn.com/baz.jpg", "", ""),
            items.map { it.imageUrl },
        )
        items.forEach { assertEquals(mapOf<String, Any>("Referer" to SITE, "User-Agent" to AGENT), it.extras) }
    }

    @Test
    fun `the plugin's own user agent wins`() = runBlocking {
        val headers = mapOf("user-agent" to "Mine")
        assertEquals<Map<String, Any>>(headers, service(plugin(imageHeaders = headers)).recent(1).single().extras)
    }

    // Details

    @Test
    fun `a cover address that cannot be read is left out`() = runBlocking {
        val bad = "https://a:b:c/%zz"
        calls.items = listOf(LnNovelItem("Foo", PATH, bad))
        calls.novel = { LnNovel("Foo", PATH, cover = bad) }
        val service = service(plugin(hasParsePage = false))
        assertEquals("", service.recent(1).single().imageUrl)
        assertEquals("", service.itemInfo(service.item()).imageUrl)
        assertEquals("", service.itemInfo(service.item().copy(imageUrl = bad)).imageUrl)
        assertEquals("", service.sourceByUrl(NOVEL_URL).imageUrl)
    }

    @Test
    fun `headers that HTTP does not allow are left out`() = runBlocking {
        val headers = mapOf("Referer" to SITE, "X-Line" to "a\nb", "X Space" to "1", "X:Colon" to "1", "" to "1", "X-Text" to "作者", "X-End" to "a\u001c", "X-End-2" to "a\u001f", "user-agent" to "a\u0000")
        val service = service(plugin(imageHeaders = headers, hasParsePage = false))
        val expected = mapOf("Referer" to SITE, "User-Agent" to AGENT)
        assertEquals<Map<String, Any>>(expected, service.recent(1).single().extras)
        assertEquals<Map<String, Any>>(expected, service.sourceByUrl(NOVEL_URL).extras)
        assertEquals<Map<String, Any>>(expected, service.itemInfo(service.item()).extras)
        assertEquals<Map<String, String>>(expected, service.chapterInfo(service.chapter(NOVEL_URL)).single().headers)
    }

    @Test
    fun `a novel is mapped from its url alone`() = runBlocking {
        calls.novel = {
            LnNovel(
                name = "Foo", path = PATH, cover = "/foo.jpg", summary = "A summary.", author = "Jane Doe", artist = "作者",
                status = "Ongoing", genres = "Action, Slice of Life ,,Drama", chapters = listOf(LnChapter("One", "c/1"), LnChapter("", "c/2")),
            )
        }
        val service = service()

        val info = service.itemInfo(service.item())

        assertEquals(listOf(PATH), calls.novelPaths)
        assertEquals("Foo", info.title)
        assertEquals("A summary.", info.description)
        assertEquals(NOVEL_URL, info.url)
        assertEquals("https://site.com/foo.jpg", info.imageUrl)
        assertEquals(listOf("Action", "Slice of Life", "Drama"), info.genres)
        assertEquals(listOf("c/2", "One"), info.chapters.map { it.name })
        assertEquals(listOf("https://site.com/c/2#lnr=c%2F2", "https://site.com/c/1#lnr=c%2F1"), info.chapters.map { it.url })
        assertTrue(info.chapters.all { it.sourceUrl == NOVEL_URL })
        // All extras are sent as headers with the cover's request, and those cannot hold every character.
        assertEquals(
            mapOf<String, Any>("Referer" to SITE, "User-Agent" to AGENT, "author" to "Jane Doe", "status" to "Ongoing"),
            info.extras,
        )
    }

    @Test
    fun `an opened novel keeps the url it was saved with`() = runBlocking {
        calls.novel = { LnNovel("Foo", "novel/foo/", url = "https://moved.com/foo") }
        val service = service(plugin(hasParsePage = false))

        assertEquals(NOVEL_URL, service.itemInfo(service.item()).url)
        assertEquals(NOVEL_URL, service.sourceByUrl(NOVEL_URL).url)
        // A link from elsewhere gets the url that the lists would give it.
        assertEquals(NOVEL_URL, service.sourceByUrl("https://site.com/novel/foo").url)
        assertEquals(listOf(PATH, PATH, PATH), calls.novelPaths)
    }

    @Test
    fun `missing details fall back to the item`() = runBlocking {
        calls.novel = { LnNovel("", PATH) }
        val service = service(plugin(hasParsePage = false))

        val info = service.itemInfo(KmpItemModel("Saved title", "", NOVEL_URL, "https://cdn.com/old.jpg", service))

        assertEquals("Saved title", info.title)
        assertEquals("https://cdn.com/old.jpg", info.imageUrl)
        assertEquals(PATH, service.itemInfo(KmpItemModel("", "", NOVEL_URL, "", service)).title)
        assertEquals(emptyList(), info.genres)
        assertEquals(emptyList(), info.chapters)
    }

    @Test
    fun `sourceByUrl works from the url alone`() = runBlocking {
        calls.novel = { LnNovel("Foo", PATH, "foo.jpg", "A summary.") }
        val service = service()

        val item = service.sourceByUrl(NOVEL_URL)

        assertEquals(KmpItemModel("Foo", "A summary.", NOVEL_URL, "https://site.com/foo.jpg", service), item)
        assertEquals(SITE, item.extras["Referer"])
    }

    @Test
    fun `only reliable release times are dates`() = runBlocking {
        val zone = ZoneId.systemDefault()
        val expected = listOf(
            "2024-01-02T03:04:05.000Z" to Instant.parse("2024-01-02T03:04:05Z").toEpochMilli(),
            "2024-01-02T03:04:05+02:00" to Instant.parse("2024-01-02T01:04:05Z").toEpochMilli(),
            "2024-01-02T03:04:05" to LocalDateTime.of(2024, 1, 2, 3, 4, 5).atZone(zone).toInstant().toEpochMilli(),
            "2024-01-02" to LocalDate.of(2024, 1, 2).atStartOfDay(zone).toInstant().toEpochMilli(),
            "2 hours ago" to null,
            "01/02/2024" to null,
            "2024" to null,
            "+999999999-01-01T00:00:00Z" to null,
            null to null,
        )
        calls.novel = { LnNovel("Foo", PATH, chapters = expected.mapIndexed { i, (time) -> LnChapter("$i", "c/$i", time) }) }
        val service = service()

        val chapters = service.itemInfo(service.item()).chapters.reversed()

        assertEquals(expected.map { it.second }, chapters.map { it.uploadedTime })
        assertEquals(
            expected.map { (text, time) ->
                time?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } ?: text.orEmpty()
            },
            chapters.map { it.uploaded },
        )
    }

    // Chapters

    @Test
    fun `a chapter is one html storage`() = runBlocking {
        val service = service()

        val storage = service.chapterInfo(service.chapter("https://site.com/x#lnr=c%2F1")).single()

        assertEquals(listOf("c/1"), calls.chapterPaths)
        assertEquals("<p>Text</p>", storage.link)
        assertEquals("text/html", storage.mimeType)
        assertEquals<Map<String, String>>(mapOf("Referer" to SITE, "User-Agent" to AGENT), storage.headers)

        calls.chapter = { " \n" }
        assertEquals("", service.chapterInfo(service.chapter("https://site.com/x#lnr=c%2F1")).single().link)
    }

    @Test
    fun `a failed chapter reaches the reader`() = runBlocking {
        calls.chapter = { throw LnPluginException("Cloudflare") }
        val service = service()

        val error = assertFailsWith<LnPluginException> { service.getChapterInfoFlow(service.chapter("https://site.com/c/1")).first() }

        assertEquals("Cloudflare", error.message)
    }

    @Test
    fun `an Error from a plugin becomes an exception`(): Unit = runBlocking {
        val service = service()
        calls.chapter = { throw NotImplementedError("nope") }
        assertTrue("nope" in assertFailsWith<IllegalStateException> { service.chapterInfo(service.chapter("c")) }.message!!)

        paged(2) { throw NotImplementedError("nope") }
        assertTrue("nope" in service.getItemInfoFlow(service.item()).first().exceptionOrNull()!!.message!!)
    }

    @Test
    fun `cancellation is rethrown`(): Unit = runBlocking {
        calls.chapter = { throw CancellationException("stop") }
        val service = service()
        assertFailsWith<CancellationException> { service.chapterInfo(service.chapter("c")) }
    }

    // Chapter pages

    /** Two chapters per page. */
    private fun page(page: Int) = listOf(LnChapter("$page a", "c/$page/a"), LnChapter("$page b", "c/$page/b"))

    /** Oldest first. */
    private fun pathsOf(vararg pages: List<LnChapter>) = pages.flatMap { it }.map { it.path }

    private fun paged(total: Int?, given: List<LnChapter> = emptyList(), page: suspend (Int) -> List<LnChapter> = ::page) {
        calls.novel = { LnNovel("Foo", PATH, chapters = given, totalPages = total) }
        calls.page = page
    }

    /** The pages that a load of a changed novel asked for. */
    private suspend fun requestedPages(): List<Int> {
        calls.pages.clear()
        chapterPaths()
        return calls.pages.map { it.toInt() }.sorted()
    }

    @Test
    fun `all pages are fetched, a few at a time`() = runBlocking {
        val running = AtomicInteger()
        val most = AtomicInteger()
        paged(10) {
            most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            delay(30)
            running.decrementAndGet()
            page(it)
        }

        assertEquals(pathsOf(*(1..10).map(::page).toTypedArray()).reversed(), chapterPaths())
        assertEquals((1..10).toList(), calls.pages.map { it.toInt() }.sorted())
        assertEquals(4, most.get())
    }

    @Test
    fun `a single page is fetched when the novel has no chapters`() = runBlocking {
        paged(1)
        assertEquals(listOf("c/1/b", "c/1/a"), chapterPaths())
        assertEquals(listOf("1"), calls.pages.toList())
    }

    @Test
    fun `the first page is fetched when a novel has neither chapters nor pages`() = runBlocking {
        listOf(null, 0).forEach {
            paged(it)
            assertEquals(listOf("c/1/b", "c/1/a"), chapterPaths())
        }
        assertEquals(listOf("1", "1"), calls.pages.toList())
        assertEquals(emptyList(), chapterPaths(service(plugin(hasParsePage = false))))
    }

    @Test
    fun `a first page that came with the novel is not fetched`() = runBlocking {
        paged(5, given = page(1))
        assertEquals(listOf(2, 3, 4, 5), requestedPages())
        assertEquals(listOf(5), requestedPages())
    }

    @Test
    fun `a complete novel ignores saved pages`() = runBlocking {
        cache.save(PATH, "1", page(1))
        cache.save(PATH, "2", page(2))
        val given = listOf(LnChapter("New", "c/new"))

        paged(null, given)
        assertEquals(listOf("c/new"), chapterPaths())
        paged(1, given)
        assertEquals(listOf("c/new"), chapterPaths())
        paged(2, given)
        assertEquals(listOf("c/new"), chapterPaths(service(plugin(hasParsePage = false))))
        assertEquals(emptyList(), calls.pages.toList())
    }

    @Test
    fun `a chapter on two pages is listed once`() = runBlocking {
        paged(2) { if (it == 1) page(1) else listOf(page(1).last(), LnChapter("2", "c/2")) }
        assertEquals(listOf("c/2", "c/1/b", "c/1/a"), chapterPaths())
    }

    @Test
    fun `too many pages are an error`() = runBlocking {
        paged(10_001)
        assertFailsWith<LnPluginException> { chapterPaths() }
        assertEquals(emptyList(), calls.pages.toList())
    }

    @Test
    fun `a failed page fails the load and keeps the finished pages`() = runBlocking {
        paged(5) {
            if (it < 3) return@paged page(it)
            if (it > 3) awaitCancellation()
            while (cache.load(PATH).size < 2) delay(5)
            throw LnPluginException("Page 3")
        }
        assertEquals("Page 3", assertFailsWith<LnPluginException> { chapterPaths() }.message)
        assertEquals(setOf("1", "2"), cache.load(PATH).keys)

        paged(5) { if (it == 1) throw LnPluginException("Page 1") else page(it) }
        assertFailsWith<LnPluginException> { chapterPaths() }

        paged(5)
        assertEquals(listOf(1, 2, 3, 4, 5), requestedPages())
    }

    @Test
    fun `a load that was cut off continues`() = runBlocking {
        paged(5) { if (it <= 3) page(it) else awaitCancellation() }
        val load = launch { chapterPaths() }
        while (cache.load(PATH).size < 3) delay(5)
        load.cancel()
        load.join()

        paged(5)
        assertEquals(listOf(1, 3, 4, 5), requestedPages())
    }

    @Test
    fun `a second load fetches the first, last and new pages`() = runBlocking {
        paged(5)
        chapterPaths()

        assertEquals(listOf(1, 5), requestedPages())
        paged(6)
        assertEquals(listOf(1, 5, 6), requestedPages())
        assertEquals(pathsOf(*(1..6).map(::page).toTypedArray()).reversed(), chapterPaths())
    }

    @Test
    fun `a last page that only grew keeps the others`() = runBlocking {
        paged(5)
        chapterPaths()

        val grown = page(5) + LnChapter("5 c", "c/5/c")
        paged(5) { if (it == 5) grown else page(it) }
        assertEquals(listOf(1, 5), requestedPages())
        assertEquals("c/5/c", chapterPaths().first())
        assertEquals(grown, cache.load(PATH)["5"])
    }

    @Test
    fun `other release times are not a change`() = runBlocking {
        paged(5)
        chapterPaths()

        paged(5) { page -> page(page).map { it.copy(releaseTime = "2 days ago") } }
        assertEquals(listOf(1, 5), requestedPages())
    }

    @Test
    fun `a change in a known page loads everything again`() = runBlocking {
        val changes = mapOf<String, Pair<Int, (Int) -> List<LnChapter>>>(
            "first page gained a chapter" to (5 to { if (it == 1) page(1) + LnChapter("x", "x") else page(it) }),
            "last page lost a chapter" to (5 to { if (it == 5) page(5).take(1) else page(it) }),
            "last page renamed a chapter" to (5 to { if (it == 5) page(5).map { c -> c.copy(name = "x") } else page(it) }),
            "a chapter moved to the front of the last page" to
                (5 to { if (it == 5) listOf(LnChapter("4 b", "c/4/b")) + page(5) else page(it) }),
            "chapters got another address" to
                (5 to { page(it).map { c -> c.copy(url = "https://moved.com/${c.path}") } }),
            "fewer pages" to (4 to ::page),
        )
        changes.forEach { (name, change) ->
            cache.clear(PATH)
            paged(5)
            chapterPaths()

            val (total, pages) = change
            paged(total) { pages(it) }
            assertEquals((1..total).toList(), requestedPages(), name)
            assertEquals((1..total).associate { "$it" to pages(it) }, cache.load(PATH), name)
        }
    }

    @Test
    fun `old pages that cannot be deleted are not used again`() = runBlocking {
        val stuck = LnChapterCache(dir, Long.MAX_VALUE) { _, _ -> false }
        val service = LnReaderApiService({ plugin() }, calls, { stuck }, AGENT)
        paged(5)
        chapterPaths(service)

        fun changed(page: Int) = listOf(LnChapter("new", "new/$page"))
        paged(5) { changed(it) }
        repeat(2) {
            calls.pages.clear()
            assertEquals(pathsOf(*(1..5).map(::changed).toTypedArray()).reversed(), chapterPaths(service))
            assertEquals((1..5).toList(), calls.pages.map { it.toInt() }.sorted())
        }
        // The files are still the old ones, so the change is seen again after a restart.
        assertEquals((1..5).toList(), requestedPages())
    }

    @Test
    fun `new pages are not saved before the known ones are checked`() = runBlocking {
        paged(5)
        chapterPaths()

        paged(6) { if (it == 5) throw LnPluginException("Page 5") else page(it) }
        assertFailsWith<LnPluginException> { chapterPaths() }

        assertEquals((1..5).map { "$it" }.toSet(), cache.load(PATH).keys)
    }

    @Test
    fun `an empty page is asked for again`() = runBlocking {
        paged(3) { if (it == 2) emptyList() else page(it) }
        chapterPaths()

        paged(3)
        assertEquals(listOf(1, 2, 3), requestedPages())
    }

    @Test
    fun `two loads at once give the same chapters`() = runBlocking {
        paged(8) {
            delay(5)
            page(it)
        }
        val service = service()
        val results = List(4) { async { chapterPaths(service) } }.awaitAll()

        assertEquals(setOf(pathsOf(*(1..8).map(::page).toTypedArray()).reversed()), results.toSet())
        assertEquals((1..8).associate { "$it" to page(it) }, cache.load(PATH))
    }
}
