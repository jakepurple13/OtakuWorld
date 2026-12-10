package com.programmersbox.jsextensionloader

import app.cash.zipline.QuickJs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BundledExamplesTest {

    // Must match ExampleService.EXAMPLE_NOVEL_TEXT (kmpmodels is not on this module's test classpath).
    private val novelText = listOf(
        "The lighthouse keeper woke before the sun, as she always did, and found the sea unusually quiet.",
        "\"No gulls this morning,\" she said to the empty kitchen. The kettle answered with a low whistle.",
        "By the time the tea was poured, a small boat had drifted close to the rocks, carrying a stranger, a lantern & a crate of unlabeled jars.",
        "\"I was told this was the last light before the edge of the map,\" he called up. She laughed, because the map ended a mile back.",
        "They shared the tea, and the stranger left the jars behind. Each one, when opened, held a different morning.",
    ).joinToString("\n\n")

    private val hostBridge = object : HostBridge {
        override suspend fun httpGet(url: String, headersJson: String): String = ""
    }

    private var quickJs: QuickJs? = null
    private val dispatcher = singleThreadQuickJsDispatcher("bundled-examples-test")

    @AfterTest
    fun tearDown() {
        runBlocking(dispatcher) { quickJs?.close() }
        closeQuickJsDispatcher(dispatcher)
    }

    private suspend fun load(type: String): JsExtension = withContext(dispatcher) {
        val script = File("src/androidMain/res/raw/example_$type.js").readText()
        val js = QuickJs.create()
        quickJs = js
        js.evaluate(script, "example_$type.js")
        JsExtension(ExtensionManifestParser.parse(script, null, "example_$type"), js, hostBridge, dispatcher)
    }

    @Test
    fun animeServesBundledVideo() = runTest {
        val anime = load("anime")
        assertEquals(listOf("asset:///example_video.mp4"), anime.getContent("https://example.com/chapter").urls)
        assertEquals("Example Anime", anime.manifest.name)
    }

    @Test
    fun novelServesExampleText() = runTest {
        val novel = load("novel")
        assertEquals(listOf(novelText), novel.getContent("https://example.com/chapter").urls)
        assertEquals("Example Novel", novel.manifest.name)
    }

    @Test
    fun mangaServesPictureUrl() = runTest {
        val manga = load("manga")
        assertEquals(listOf("https://picsum.photos/200/300"), manga.getContent("https://example.com/chapter").urls)
        assertEquals("Example Manga", manga.manifest.name)
    }
}
