package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Runs unchanged LNReader plugins against small pages written to match their selectors. */
class RealPluginTest {
    private val requests: MutableList<LnRequest> = Collections.synchronizedList(mutableListOf())
    private val runtimes = mutableListOf<LnPluginRuntime>()

    @AfterTest
    fun closeRuntimes() = runBlocking { runtimes.forEach { it.close() } }

    @Test
    fun `cheerio plugin lists, searches and reads`() = runTest {
        val rt = runtime(LnPluginFixture.freeWebNovel, freeWebNovelPages)

        val expected = LnNovelItem("Test Novel", "novel/test-novel.html", "https://freewebnovel.com/files/test.jpg")
        assertEquals(listOf(expected), rt.popularNovels(1, latest = false))
        assertEquals(listOf(expected), rt.popularNovels(1, latest = true))
        assertEquals(listOf(expected), rt.searchNovels("test novel", 1))

        val novel = rt.parseNovel("novel/test-novel.html")
        assertEquals("Test Novel", novel.name)
        assertEquals("Jane Doe", novel.author)
        assertEquals("A short summary.", novel.summary)
        assertEquals(
            listOf(
                LnChapter("Chapter 1", "novel/test-novel/chapter-1.html", chapterNumber = 1.0),
                LnChapter("Chapter 2", "novel/test-novel/chapter-2.html", chapterNumber = 2.0),
            ),
            novel.chapters,
        )

        // The plugin uses cheerio to put shuffled paragraphs back in order.
        val chapter = rt.parseChapter("novel/test-novel/chapter-1.html")
        assertTrue("<p>First line</p><p>Second “line” 𝒜</p>" in chapter, chapter)
    }

    @Test
    fun `htmlparser2 plugin reads a novel`() = runTest {
        val rt = runtime(
            LnPluginFixture.royalRoad,
            mapOf(
                "https://www.royalroad.com/fiction/1/test" to """
                    <img class="thumbnail" src="/covers/1.jpg">
                    <h1>Test Novel</h1><a href="/profile/7">Jane Doe</a>
                    <span class="label label-sm">Original</span><span class="label label-sm">ONGOING</span>
                    <div class="description"><div class="hidden-content"><p>A short summary.</p></div></div>
                    <script>
                        window.chapters = [{"id":2,"volumeId":null,"title":"One","order":0,"date":"2024-01-02T03:04:05Z","url":"/fiction/1/test/chapter/2/one"}];
                        window.volumes = [];
                    </script>
                """,
            ),
        )

        assertEquals(
            LnNovel(
                name = "Test Novel",
                path = "fiction/1/test",
                cover = "https://www.royalroad.com/covers/1.jpg",
                summary = "A short summary.",
                author = "Jane Doe",
                status = "Ongoing",
                chapters = listOf(LnChapter("One", "fiction/1/chapter/2", "2024-01-02T03:04:05Z", 0.0)),
                totalPages = 1,
            ),
            rt.parseNovel("fiction/1/test"),
        )
    }

    @Test
    fun `plugin with chapter pages and a form search`() = runTest {
        val rt = runtime(
            LnPluginFixture.lightNovelCave,
            mapOf(
                "https://www.lightnovelcave.com/novel/test/chapters/page-1" to """
                    <ul class="chapter-list"><li><a href="/novel/test/chapter-1">
                        <span class="chapter-no">1</span><strong class="chapter-title">Begin</strong>
                        <time class="chapter-update" datetime="2024-01-02T03:04:05Z"></time>
                    </a></li></ul>
                """,
                "https://www.lightnovelcave.com/search" to """<form id="novelSearchForm"><input value="token-1"></form>""",
                "https://www.lightnovelcave.com/lnsearchlive" to
                    """{"resultview":"<li class='novel-item'><a href='/novel/test'><img src='c.jpg'><h4 class='novel-title'>Test Novel</h4></a></li>"}""",
            ),
        )

        assertEquals(
            listOf(LnChapter("Chapter 1 - Begin", "novel/test/chapter-1", "2024-01-02T03:04:05.000Z")),
            rt.parsePage("novel/test", "1"),
        )

        assertEquals(listOf(LnNovelItem("Test Novel", "novel/test", "c.jpg")), rt.searchNovels("café", 1))
        val search = requests.last()
        assertEquals("POST", search.method)
        assertEquals("token-1", search.header("LNRequestVerifyToken"))
        val boundary = search.header("Content-Type")!!.substringAfter("multipart/form-data; boundary=")
        assertEquals(
            "--$boundary\r\nContent-Disposition: form-data; name=\"inputContent\"\r\n\r\ncafé\r\n--$boundary--\r\n",
            search.body!!.decodeToString(),
        )
    }

    @Test
    fun `plugin reads its site and login from storage`() = runTest {
        val storage = MapStorage(
            "url" to """{"created":"2024-01-02T03:04:05.000Z","value":"http://komga.local/"}""",
            "email" to """{"created":"2024-01-02T03:04:05.000Z","value":"me"}""",
            "password" to """{"created":"2024-01-02T03:04:05.000Z","value":"pw"}""",
        )
        val rt = runtime(
            LnPluginFixture.komga,
            mapOf(
                "http://komga.local/api/v1/series?page=0&sort=name,asc" to """{"content":[{"id":"s1","name":"Test Novel"}]}""",
                "http://komga.local/opds/v2/books/1/a.xhtml" to """<html><body><p>First line</p><img src="b.jpg"/></body></html>""",
            ),
            storage,
        )

        assertEquals("http://komga.local/", rt.info().site)
        assertEquals(
            listOf(LnNovelItem("Test Novel", "api/v1/series/s1", "http://komga.local/api/v1/series/s1/thumbnail")),
            rt.popularNovels(1, latest = false),
        )
        assertEquals("Basic bWU6cHc=", requests.last().header("Authorization"))
        assertTrue("""<img src="http://komga.local/opds/v2/books/1/b.jpg"/>""" in rt.parseChapter("opds/v2/books/1/a.xhtml"))
    }

    @Test
    fun `info describes the plugin`() = runTest {
        val royalRoad = runtime(LnPluginFixture.royalRoad, emptyMap()).info()
        assertEquals("royalroad", royalRoad.id)
        assertEquals("Royal Road", royalRoad.name)
        assertEquals("https://www.royalroad.com/", royalRoad.site)
        assertEquals("2.3.6", royalRoad.version)
        assertEquals(setOf("enableVol"), royalRoad.settings.keys)
        assertTrue(royalRoad.hasLatest)
        assertTrue(royalRoad.hasParsePage)

        val freeWebNovel = runtime(LnPluginFixture.freeWebNovel, emptyMap()).info()
        assertEquals(mapOf("Referer" to "https://freewebnovel.com/"), freeWebNovel.imageHeaders)
        assertFalse(freeWebNovel.hasParsePage)

        assertFalse(runtime(LnPluginFixture.lightNovelCave, emptyMap()).info().hasLatest)
    }

    @Test
    fun `plugin that needs Intl loads`() = runTest {
        assertEquals("RLIB", runtime(LnPluginFixture.ranobeLib, emptyMap()).info().id)
    }

    @Test
    fun `plugin errors keep their message and code`() = runTest {
        val rt = runtime(LnPluginFixture.freeWebNovel, emptyMap())
        val error = assertFailsWith<LnPluginException> { rt.parseNovel("novel/missing.html") }
        assertEquals("Novel not found (404), it may have been removed from this source.", error.message)
        assertEquals("Novel not found (404), it may have been removed from this source.", error.code)
    }

    private fun runtime(code: String, pages: Map<String, String>, storage: LnStorage = MapStorage()) =
        LnPluginRuntime(
            pluginId = "test",
            code = code,
            fetcher = { request ->
                requests += request
                val page = pages[request.url]
                LnResponse(if (page == null) 404 else 200, "", request.url, emptyList(), page.orEmpty().encodeToByteArray())
            },
            storage = storage,
        ).also { runtimes += it }

    private fun LnRequest.header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    private companion object {
        const val LIST_PAGE = """
            <div class="ss-custom"><div class="li">
                <div class="pic"><a href="/novel/test-novel.html"><img src="/files/test.jpg"></a></div>
                <div class="txt"><h3 class="tit"><a href="/novel/test-novel.html" title="Test Novel">Test Novel</a></h3></div>
            </div></div>
        """

        val freeWebNovelPages = mapOf(
            "https://freewebnovel.com/sort/most-popular" to LIST_PAGE,
            "https://freewebnovel.com/sort/latest-release" to LIST_PAGE,
            "https://freewebnovel.com/search?keyword=test+novel&page=1" to LIST_PAGE,
            "https://freewebnovel.com/novel/test-novel.html" to """
                <title>Test Novel</title>
                <div class="m-imgtxt">
                    <img src="/files/test.jpg" title="Test Novel">
                    <div class="item"><span title="Author"></span><div class="right"><a href="/author/1">Jane Doe</a></div></div>
                </div>
                <div class="inner"><p>A short summary.</p></div>
                <ul id="idData">
                    <li><a href="/novel/test-novel/chapter-1.html" title="Chapter 1">Chapter 1</a></li>
                    <li><a href="/novel/test-novel/chapter-2.html" title="Chapter 2">Chapter 2</a></li>
                </ul>
            """,
            "https://freewebnovel.com/novel/test-novel/chapter-1.html" to
                "<title>Chapter 1</title><div class=\"txt\"><div id=\"article\" data-reader-order=\"pending\">" +
                "<p data-reader-order-index=\"2\">Second “line” 𝒜</p><p data-reader-order-index=\"1\">First line</p></div></div>",
        )
    }
}
