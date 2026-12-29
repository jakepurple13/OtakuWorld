package com.programmersbox.novel.shared.reader.html

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.sun.net.httpserver.HttpServer
import io.ktor.http.Url
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ChapterBlocksTest {
    private var taps = 0
    private val opened = mutableListOf<String>()
    private var openUri: (String) -> Unit = { opened += it }
    private var textSize by mutableFloatStateOf(16f)
    private var blocks by mutableStateOf<List<ChapterBlock>>(emptyList())

    @Composable
    private fun Content(modifier: Modifier = Modifier, headers: Map<String, String> = emptyMap(), animateImages: () -> Boolean = { true }) = MaterialTheme {
        CompositionLocalProvider(
            LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) = this@ChapterBlocksTest.openUri(uri)
            }
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ChapterBlocks(blocks, textSize, headers, onTap = { taps++ }, modifier.testTag("blocks"), animateImages)
            }
        }
    }

    private fun ComposeUiTest.show(html: String, modifier: Modifier = Modifier, headers: Map<String, String> = emptyMap()) {
        blocks = parseChapterHtml(html, "https://site.example/c/1")
        setContent { Content(modifier, headers) }
    }

    @Test
    fun `each kind of block shows`() = withLoadingImage { image ->
        runComposeUiTest {
            show(
                """<h2>Title</h2><p>Paragraph</p><blockquote>Quote</blockquote><ol><li>Item<ul><li>Inner</li></ul></li></ol>
                <pre>a   b</pre><hr><img src="$image" alt="A lighthouse">"""
            )
            listOf("Paragraph", "Quote", "Item", "1.", "Inner", "•", "a   b").forEach { onNodeWithText(it, useUnmergedTree = true).assertExists() }
            onNodeWithText("Title").assert(isHeading())
            onNodeWithContentDescription("A lighthouse").assertExists()
        }
    }

    @Test
    fun `a list item is read with its marker`() = runComposeUiTest {
        show("<ol><li>Item</li></ol>")
        onNodeWithText("Item").assert(
            SemanticsMatcher("has the marker") { node ->
                node.config[SemanticsProperties.Text].map { it.text } == listOf("1.", "Item")
            }
        )
    }

    @Test
    fun `a tap on text, an image or a gap calls onTap once`() = withLoadingImage { image ->
        runComposeUiTest {
            show("""<p>Paragraph</p><img src="$image" alt="Picture"><p>End</p>""")
            onNodeWithText("Paragraph").assertHasClickAction().performClick()
            assertEquals(1, taps)
            onNodeWithContentDescription("Picture").performClick()
            assertEquals(2, taps)
            onNodeWithTag("blocks").performTouchInput { click(Offset(1f, 1f)) }
            assertEquals(3, taps)
        }
    }

    @Test
    fun `a link opens and is not a tap`() = runComposeUiTest {
        show("""<p><a href="/page">All of this is a link</a></p>""")
        onNodeWithText("All of this is a link").performTouchInput { click(Offset(30f, height / 2f)) }
        waitForIdle()
        assertEquals(listOf("https://site.example/page"), opened)
        assertEquals(0, taps)
    }

    @Test
    fun `a browser that cannot open does not crash`() = runComposeUiTest {
        openUri = { throw IllegalStateException("no browser") }
        show("""<p>See <a href="/page">this</a></p>""")
        onNodeWithText("See this").performFirstLinkClick()
        waitForIdle()
        onNodeWithText("See this").assertExists()
    }

    @Test
    fun `wide windows get a column of 720 dp`() = runComposeUiTest {
        show("<pre>x</pre><hr><p>${"word ".repeat(400)}</p>", Modifier.requiredWidth(1000.dp))
        val width = onNodeWithText("word", substring = true).getUnclippedBoundsInRoot().width
        assertTrue(width <= 720.dp && width > 650.dp, "$width")
    }

    @Test
    fun `text size changes every text block`() = runComposeUiTest {
        show("<h1>Title</h1><p>Paragraph</p><ul><li>Item</li></ul><pre>code</pre>")
        fun heights() = listOf("Title", "Paragraph", "Item", "code")
            .map { with(onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot()) { bottom - top } }
        val before = heights()
        textSize = 24f
        waitForIdle()
        heights().zip(before).forEach { (after, old) -> assertTrue(after > old, "$after > $old") }
    }

    private val referers = ConcurrentLinkedQueue<String>()

    /** Serves `/WIDTHxHEIGHT.png` once [gate] opens; anything else is not found. */
    private fun withImages(gate: CountDownLatch = CountDownLatch(0), test: (site: String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") {
            referers += it.requestHeaders.getFirst("Referer").orEmpty()
            gate.await(60, TimeUnit.SECONDS)
            val size = Regex("/(\\d+)x(\\d+)\\.png").matchEntire(it.requestURI.path)?.groupValues?.drop(1)?.map(String::toInt)
            if (size == null) {
                it.sendResponseHeaders(404, -1)
            } else {
                val png = ByteArrayOutputStream().also { out ->
                    ImageIO.write(BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_RGB), "png", out)
                }.toByteArray()
                it.sendResponseHeaders(200, png.size.toLong())
                it.responseBody.use { body -> body.write(png) }
            }
            it.close()
        }
        server.start()
        try {
            test("http://127.0.0.1:${server.address.port}")
        } finally {
            gate.countDown()
            server.stop(0)
            (server.executor as ExecutorService).shutdownNow()
        }
    }

    /** The address of an image that keeps loading during [test]. A failed image has another description, so tests must not race it. */
    private fun withLoadingImage(test: (image: String) -> Unit) = withImages(CountDownLatch(1)) { site -> test("$site/100x50.png") }

    private fun ComposeUiTest.height(name: String) =
        with(onNodeWithContentDescription(name, substring = true).getUnclippedBoundsInRoot()) { bottom - top }

    /** The space that a loaded image takes in a column of 400 dp, with the gap below it. */
    private fun spaceOf(image: String, density: Float = 1f): Dp {
        var space = 0.dp
        withImages { site ->
            runComposeUiTest {
                blocks = parseChapterHtml("""<img src="$site/$image.png" alt="Image"><p>End</p>""", "")
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(density)) { Content(Modifier.requiredWidth(400.dp)) }
                }
                fun end() = with(onNodeWithText("End").fetchSemanticsNode()) { (positionInRoot.y / density).dp }
                // The placeholder first, then what the image itself takes
                waitUntil(timeoutMillis = 10_000) { waitForIdle(); end() != 152.dp }
                space = end()
            }
        }
        return space
    }

    @Test
    fun `an image is shown at its own size and never wider than the column`() {
        assertEquals(0.dp, spaceOf("1x1"))
        assertEquals(0.dp, spaceOf("300x2"))
        assertEquals(62.dp, spaceOf("100x50"))
        assertEquals(62.dp, spaceOf("100x50", density = 2f))
        assertEquals(212.dp, spaceOf("2000x1000"))
        assertEquals(212.dp, spaceOf("2000x1000", density = 2f))
    }

    @Test
    fun `a tall narrow image does not crash`() {
        assertEquals(0.dp, spaceOf("1x400"))
        assertEquals(0.dp, spaceOf("1x5000"))
        assertEquals(5_012.dp, spaceOf("4x5000"))
        assertTrue(spaceOf("4x60000", density = 4f) < 30_000.dp)
    }

    @Test
    fun `a small image is centred`() = withImages { site ->
        runComposeUiTest {
            show("""<img src="$site/100x50.png" alt="Image">""", Modifier.requiredWidth(400.dp))
            waitUntil(timeoutMillis = 10_000) { waitForIdle(); height("Image") == 62.dp }
            val pixels = onNodeWithTag("blocks").captureToImage().toPixelMap()
            fun black(x: Int) = pixels[x, 25] == Color.Black
            assertEquals(listOf(false, true, true, false), listOf(145, 155, 245, 255).map(::black))
        }
    }

    @Test
    fun `an image that loads during the chapter change does not animate`() {
        listOf(true, false).forEach { animate ->
            val gate = CountDownLatch(1)
            withImages(gate) { site ->
                runComposeUiTest {
                    blocks = parseChapterHtml("""<img src="$site/400x${if (animate) 800 else 801}.png" alt="Image">""", "")
                    setContent { Content(Modifier.requiredWidth(400.dp), animateImages = { animate }) }
                    waitForIdle()
                    mainClock.autoAdvance = false
                    gate.countDown()
                    val seen = mutableSetOf<Dp>()
                    waitUntil(timeoutMillis = 10_000) {
                        mainClock.advanceTimeByFrame()
                        Thread.sleep(2)
                        seen += height("Image")
                        height("Image") > 811.dp
                    }
                    if (animate) assertTrue(seen.size > 3, "$seen") else assertEquals(setOf(152.dp, 813.dp), seen)
                }
            }
        }
    }

    @Test
    fun `an image follows the window size at once`() = withImages { site ->
        runComposeUiTest {
            var width by mutableStateOf(400.dp)
            blocks = parseChapterHtml("""<img src="$site/1000x500.png" alt="Image">""", "")
            setContent { Content(Modifier.requiredWidth(width)) }
            waitUntil(timeoutMillis = 10_000) { waitForIdle(); height("Image") == 212.dp }
            mainClock.autoAdvance = false
            width = 600.dp
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeByFrame()
            assertEquals(312.dp, height("Image"))
        }
    }

    @Test
    fun `an image gets its headers, and a broken one an icon`() = withImages { site ->
        runComposeUiTest {
            show(
                """<img src="$site/bad.png" alt="Bad">""",
                Modifier.requiredWidth(400.dp),
                headers = mapOf("Referer" to "https://site.example", "Broken" to "a\nb"),
            )
            waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithContentDescription("Bad, Image could not be loaded").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals("https://site.example", referers.first())
            assertEquals(152.dp, height("Bad"))
        }
    }

    @Test
    fun `an image is decoded no larger than it is, and not too large to draw`() {
        assertEquals(1f, imageDecodeScale(100, 50, 1080))
        assertEquals(0.5f, imageDecodeScale(2160, 1000, 1080))
        assertEquals(1f, imageDecodeScale(4000, 1, 1080))
        val scale = imageDecodeScale(1080, 60_000, 1080)
        assertTrue(1080 * scale * 60_000 * scale * 4 < 100_000_000)
    }

    @Test
    fun `decoding a thin line does not turn it into a spacer`() {
        assertEquals(1f, imageDecodeScale(2000, 3, 1080))
        listOf(4000 to 6, 12_000 to 5, 5 to 12_000, 60_000 to 100).forEach { (width, height) ->
            val scale = imageDecodeScale(width, height, 1080)
            assertTrue(minOf(width, height) * scale > 3f, "$width x $height: $scale")
        }
        // A real spacer stays one
        assertEquals(1f, imageDecodeScale(2000, 2, 1080))
    }

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun `images after the first 60 load on a tap that is not a tap on the page`() = withImages { site ->
        runComposeUiTest {
            show((1..61).joinToString("") { """<img src="$site/${it}x50.png" alt="Picture $it">""" } + """<img src="$site/99x50.png">""")
            waitUntil(timeoutMillis = 20_000) { waitForIdle(); referers.size >= 60 }
            waitForIdle()
            assertEquals(60, referers.size)
            onNodeWithText("Picture 60").assertDoesNotExist()
            onAllNodesWithText("Tap to load image").assertCountEquals(2)
            onNodeWithText("Picture 61").assert(isButton).assert(hasText("Tap to load image")).performScrollTo().performClick()
            waitUntil(timeoutMillis = 10_000) { waitForIdle(); referers.size == 61 }
            onAllNodesWithText("Tap to load image").assertCountEquals(1)
            onNodeWithContentDescription("Picture 61", substring = true).assertExists()
            assertEquals(0, taps)
        }
    }

    @Test
    fun `an address that cannot be read does not crash`() = runComposeUiTest {
        val address = "https://a:b:c/%zz"
        // Ktor accepts many odd addresses. Those would start a request, which fails later
        assertTrue(runCatching { Url(address) }.isFailure)
        blocks = listOf(ChapterBlock.Image(address, "Bad"))
        setContent { Content() }
        onNodeWithContentDescription("Bad, Image could not be loaded").assertExists()
    }
}
