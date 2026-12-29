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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.sun.net.httpserver.HttpServer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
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
    private fun Content(modifier: Modifier = Modifier, headers: Map<String, String> = emptyMap()) = MaterialTheme {
        CompositionLocalProvider(
            LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) = this@ChapterBlocksTest.openUri(uri)
            }
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ChapterBlocks(blocks, textSize, headers, onTap = { taps++ }, modifier.testTag("blocks"))
            }
        }
    }

    private fun ComposeUiTest.show(html: String, modifier: Modifier = Modifier, headers: Map<String, String> = emptyMap()) {
        blocks = parseChapterHtml(html, "https://site.example/c/1")
        setContent { Content(modifier, headers) }
    }

    @Test
    fun `each kind of block shows`() = runComposeUiTest {
        show(
            """<h2>Title</h2><p>Paragraph</p><blockquote>Quote</blockquote><ol><li>Item<ul><li>Inner</li></ul></li></ol>
            <pre>a   b</pre><hr><img src="http://127.0.0.1:1/x.png" alt="A lighthouse">"""
        )
        listOf("Paragraph", "Quote", "Item", "1.", "Inner", "•", "a   b").forEach { onNodeWithText(it, useUnmergedTree = true).assertExists() }
        onNodeWithText("Title").assert(isHeading())
        onNodeWithContentDescription("A lighthouse").assertExists()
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
    fun `a tap on text, an image or a gap calls onTap once`() = runComposeUiTest {
        show("""<p>Paragraph</p><img src="http://127.0.0.1:1/x.png" alt="Picture"><p>End</p>""")
        onNodeWithText("Paragraph").assertHasClickAction().performClick()
        assertEquals(1, taps)
        onNodeWithContentDescription("Picture").performClick()
        assertEquals(2, taps)
        onNodeWithTag("blocks").performTouchInput { click(Offset(1f, 1f)) }
        assertEquals(3, taps)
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

    @Test
    fun `an image gets its headers and its own height, and a broken one an icon`() {
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val referers = ConcurrentLinkedQueue<String>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/ok.png") {
            referers += it.requestHeaders.getFirst("Referer").orEmpty()
            it.sendResponseHeaders(200, png.size.toLong())
            it.responseBody.use { body -> body.write(png) }
        }
        server.createContext("/bad.png") { it.sendResponseHeaders(404, -1); it.close() }
        server.start()
        val site = "http://127.0.0.1:${server.address.port}"
        try {
            runComposeUiTest {
                show(
                    """<img src="$site/ok.png" alt="Good"><img src="$site/bad.png" alt="Bad">""",
                    Modifier.requiredWidth(400.dp),
                    headers = mapOf("Referer" to "https://site.example", "Broken" to "a\nb"),
                )
                fun height(name: String) = with(onNodeWithContentDescription(name, substring = true).getUnclippedBoundsInRoot()) { bottom - top }
                waitUntil(timeoutMillis = 10_000) { height("Good") > 190.dp }
                assertEquals("https://site.example", referers.first())
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodesWithContentDescription("Bad, Image could not be loaded").fetchSemanticsNodes().isNotEmpty()
                }
                assertEquals(140.dp, height("Bad"))
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `an address that cannot be read does not crash`() = runComposeUiTest {
        blocks = listOf(ChapterBlock.Image("http://[bad:address:/x y", "Bad"), ChapterBlock.Image("https://a:b:c/%zz", null))
        setContent { Content() }
        waitForIdle()
        onNodeWithContentDescription("Bad").assertExists()
    }
}
