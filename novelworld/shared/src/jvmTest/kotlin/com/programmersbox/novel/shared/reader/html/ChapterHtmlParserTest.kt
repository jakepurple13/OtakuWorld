package com.programmersbox.novel.shared.reader.html

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Divider
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Heading
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Image
import com.programmersbox.novel.shared.reader.html.ChapterBlock.ListItem
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Paragraph
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Preformatted
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Quote
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTime

class ChapterHtmlParserTest {
    private val base = "https://novels.example/book/chapter-1"

    private fun parse(html: String) = parseChapterHtml(html, base)

    private fun lines(html: String) = parse(html).map { listOf(it).plainText() }

    private fun single(html: String) = (parse(html).single() as Paragraph).text

    private fun AnnotatedString.styled(predicate: (SpanStyle) -> Boolean) =
        spanStyles.filter { predicate(it.item) }.joinToString("|") { text.substring(it.start, it.end) }

    private fun AnnotatedString.links() = getLinkAnnotations(0, length)
        .map { text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }

    private fun images(html: String) = parse(html).filterIsInstance<Image>().map { it.url }

    @Test
    fun spacesAndStylesSurviveInlineElements() {
        val text = single("<p>a <b>b</b> <i>c</i></p>")
        assertEquals("a b c", text.text)
        assertEquals("b", text.styled { it.fontWeight == FontWeight.Bold })
        assertEquals("c", text.styled { it.fontStyle == FontStyle.Italic })
    }

    @Test
    fun whitespaceCollapsesAcrossElementsAndIsTrimmed() {
        assertEquals("a b", single("<p>  a <b> b</b>  </p>").text)
        assertEquals("a b c", single("<div>\n\ta\n <span> </span>\n b <em>\n</em> c\n</div>").text)
        assertEquals("ab", single("<p><b>a</b>b</p>").text)
    }

    @Test
    fun allStyles() {
        val text = single(
            "<p><strong>1</strong><em>2</em><cite>3</cite><u>4</u><ins>5</ins><s>6</s><del>7</del>" +
                "<strike>8</strike><sub>9</sub><sup>x</sup><code>y</code></p>"
        )
        assertEquals("123456789xy", text.text)
        assertEquals("1", text.styled { it.fontWeight == FontWeight.Bold })
        assertEquals("23", text.styled { it.fontStyle == FontStyle.Italic }.replace("|", ""))
        assertEquals("45", text.styled { it.textDecoration == TextDecoration.Underline }.replace("|", ""))
        assertEquals("678", text.styled { it.textDecoration == TextDecoration.LineThrough }.replace("|", ""))
        assertEquals("9", text.styled { it.baselineShift == BaselineShift.Subscript })
        assertEquals("x", text.styled { it.baselineShift == BaselineShift.Superscript })
        assertEquals("y", text.styled { it.fontFamily == FontFamily.Monospace })
        val both = single("<p><u><s>z</s></u></p>")
        assertEquals("z", both.styled { TextDecoration.Underline in it.textDecoration!! && TextDecoration.LineThrough in it.textDecoration!! })
    }

    @Test
    fun styleAroundSeveralParagraphsAppliesToEach() {
        val blocks = parse("<i><p>a</p><p>b</p></i>").map { (it as Paragraph).text }
        assertEquals(listOf("a", "b"), blocks.map { it.styled { s -> s.fontStyle == FontStyle.Italic } })
    }

    @Test
    fun lineBreaks() {
        assertEquals(listOf("a", "b"), lines("a<br><br>b"))
        assertEquals(listOf("a", "b"), lines("<div>a<br> <br/>\n<br>b</div>"))
        assertEquals(listOf("a\nb"), lines("a <br> b"))
        assertEquals(listOf("a\n\nb"), lines("<p>a<br><br>b</p>"))
        assertEquals(listOf("a", "b"), lines("<p><br>a<br></p><br><br><p>b</p>"))
    }

    @Test
    fun blankParagraphsAreDroppedButImagesAndDividersStay() {
        assertEquals(listOf(Paragraph(AnnotatedString("a"))), parse("<p>&nbsp;</p><p> </p><p>a</p><div><b>&nbsp; </b></div>"))
        assertEquals(
            listOf(Image("https://novels.example/a.png", null), Divider),
            parse("<p>&nbsp;<img src='/a.png'></p><p><br></p><hr><p></p>"),
        )
    }

    @Test
    fun headings() {
        val html = (1..6).joinToString("") { "<h$it>h$it</h$it>" }
        assertEquals((1..6).map { Heading(it, AnnotatedString("h$it")) }, parse(html))
    }

    @Test
    fun nestedLists() {
        val blocks = parse(
            "<ul><li>a<ul><li>b<ol><li>c</li><li>d</li></ol></li></ul>after</li><li><p>e</p><p>f</p></li></ul>" +
                "<ol start='4'><li>g</li></ol>"
        ).map { it as ListItem }.map { Triple(it.marker, it.depth, it.text.text) }
        assertEquals(
            listOf(
                Triple("•", 0, "a"),
                Triple("•", 1, "b"),
                Triple("1.", 2, "c"),
                Triple("2.", 2, "d"),
                Triple("", 0, "after"),
                Triple("•", 0, "e"),
                Triple("", 0, "f"),
                Triple("4.", 0, "g"),
            ),
            blocks,
        )
    }

    @Test
    fun quotes() {
        assertEquals(
            listOf(Quote(AnnotatedString("a")), Quote(AnnotatedString("b")), Paragraph(AnnotatedString("c"))),
            parse("<blockquote><p>a</p><p>b</p></blockquote>c"),
        )
    }

    @Test
    fun preformattedKeepsWhitespace() {
        assertEquals(
            listOf(Preformatted("  one\n    two   three"), Paragraph(AnnotatedString("x"))),
            parse("<pre>\n  one\n    <b>two</b>   three\n</pre> x"),
        )
        assertEquals(listOf(Preformatted("a\nb\nc")), parse("<pre><div>a</div><div>b</div>c</pre>"))
    }

    @Test
    fun imageSplitsParagraphInOrder() {
        assertEquals(
            listOf(
                Paragraph(AnnotatedString("a")),
                Image("https://novels.example/book/i.jpg", "map"),
                Paragraph(AnnotatedString("b")),
            ),
            parse("<p>a <img src='i.jpg' alt='map'> b</p>"),
        )
    }

    @Test
    fun imageAddresses() {
        assertEquals(listOf("https://novels.example/a.png"), images("<img data-src='/a.png'>"))
        assertEquals(listOf("https://novels.example/a.png"), images("<img src='data:image/gif;base64,AAAA' data-src='/a.png'>"))
        val lazy = "data-src='/1' data-lazy-src='/2' data-original='/3' src='/4' srcset='/5 2x'"
        fun address(attributes: String) = images("<img $attributes>").single().substringAfterLast('/')
        assertEquals("1", address(lazy))
        assertEquals("2", address(lazy.replace("'/1'", "'data:,'")))
        assertEquals("3", address(lazy.replace("'/1'", "''").replace("'/2'", "'file:///2'")))
        assertEquals("4", address("data-src='' src='/4' srcset='/5 2x'"))
        assertEquals("5", address("src='data:,' srcset='/5 2x'"))
        assertEquals(listOf("https://cdn.example/a.png"), images("<img src='//cdn.example/a.png'>"))
        assertEquals(listOf("http://cdn.example/a.png"), images("<img src=' http://cdn.example/a.png '>"))
        assertEquals(
            listOf("https://novels.example/w,800/a.png"),
            images("<img src='data:,' srcset='data:image/png;base64,AA== 1w, /w,400/a.png 400w, /w,800/a.png 800w'>"),
        )
        assertEquals(listOf("https://novels.example/a.png"), images("<img srcset='/a.png, javascript:x 2x'>"))
        assertEquals(listOf("https://novels.example/a.png"), images("<a href='/x'><img src='/a.png'></a>"))
        assertEquals(emptyList(), images("<img src='file:///etc/passwd'><img src='content://x'><img><img src=''>"))
        assertEquals(listOf("ab"), lines("<p>a<img src='data:,'>b</p>"))
    }

    @Test
    fun noscriptImageReplacesAnUnusableOne() {
        assertEquals(
            listOf("https://novels.example/a.png"),
            images("<p><img data-lazy='1'><noscript><img src='/a.png'></noscript></p>"),
        )
        assertEquals(
            listOf("https://novels.example/a.png"),
            images("<p><img src='/a.png'><noscript><img src='/a.png'>text</noscript></p>"),
        )
        assertEquals(emptyList(), parse("<p><noscript>enable scripts</noscript></p>"))
    }

    @Test
    fun linksResolveAndOnlyWebLinksStay() {
        val text = single("<p><a href='/next'>next <b>page</b></a> <a href='other'>o</a></p>")
        assertEquals(
            listOf("next page" to "https://novels.example/next", "o" to "https://novels.example/book/other"),
            text.links(),
        )
        val unsafe = single(
            "<p><a href='javascript:alert(1)'>1</a><a href=' JaVaScRiPt:x'>2</a><a href='intent://a#Intent;end'>3</a>" +
                "<a href='data:text/html,x'>4</a><a href='file:///x'>5</a><a href='java&#9;script:x'>6</a><a>7</a><a href=''>8</a></p>"
        )
        assertEquals("12345678", unsafe.text)
        assertEquals(emptyList(), unsafe.links())
        assertEquals(emptyList(), (parseChapterHtml("<a href='/x'>a</a>", "").single() as Paragraph).text.links())
    }

    @Test
    fun hiddenAndActiveContentIsDropped() {
        val html = """
            <html><head><title>t</title><style>p{}</style></head><body>
            <script>var a = "<p>no</p>"</script><style>.x{}</style><template><p>no</p></template>
            <iframe>no</iframe><object>no</object><embed src="x"><svg><text>no</text></svg>
            <form><input value="no"><button>no</button><select><option>no</option></select><textarea>no</textarea></form>
            <p hidden>no</p><div style="color: red; DISPLAY : None !important"><p>no</p></div><!-- no -->
            <p aria-hidden="true">yes</p><p style="display:block">also</p>
            </body></html>
        """
        assertEquals(listOf("yes", "also"), lines(html))
    }

    @Test
    fun tableRowsAreLines() {
        assertEquals(
            listOf("cap", "a | b", "c | d"),
            lines("<table><caption>cap</caption><tr><th>a</th><td> b </td></tr><tr><td></td><td>c</td><td></td><td>d</td></tr></table>"),
        )
    }

    @Test
    fun tableRowStaysOneLineWithBlocksInCells() {
        fun table(rows: String) = lines("<table>$rows</table>")
        assertEquals(listOf("a | b", "c | d"), table("<tr><td><p>a</p></td><td><p>b</p></td></tr><tr><td><p>c</p></td> <td> <p>d</p> </td></tr>"))
        assertEquals(listOf("HP | 10"), table("<tr><td><div>HP</div></td><td><div>10</div></td></tr>"))
        assertEquals(listOf("a b | c d"), table("<tr><td><p>a</p><p>b</p></td><td>c<br>d</td></tr>"))
        assertEquals(listOf("a | b c"), table("<tr><td>a<br></td><td><br>b<br><br>c</td></tr>"))
        assertEquals(listOf("a | c"), table("<tr><td><p>a</p></td><td><p>&nbsp;</p></td><td><p>c</p></td></tr>"))
        assertEquals(listOf("a | c"), table("<tr><td>&nbsp;</td><td>a</td><td></td><td>c</td></tr>"))
        assertEquals(listOf("a", "in | ner", "b | c"), table("<tr><td>a<table><tr><td>in</td><td>ner</td></tr></table>b</td><td>c</td></tr>"))
    }

    @Test
    fun layoutTableKeepsItsParagraphs() {
        val paragraphs = (1..50).joinToString("") { "<p>p$it</p>" }
        val expected = (1..50).map { "p$it" }
        assertEquals(expected, lines("<table><tr><td>$paragraphs</td></tr></table>"))
        assertEquals(expected, lines("<table><tr><td>&nbsp;</td><td>$paragraphs</td><td><p hidden>no</p></td></tr></table>"))
        assertEquals(listOf("a", "b"), lines("<table><tr><td>a<br><br>b</td></tr></table>"))
        assertEquals(listOf("h"), parse("<table><tr><td><h2>h</h2></td></tr></table>").map { (it as Heading).text.text })
    }

    @Test
    fun sidebarAndNavigationCellsDoNotFlattenTheChapter() {
        val chapter = "<h1>Title</h1><p>Para one.</p><p>Para two.</p><hr><blockquote>q</blockquote>"
        val blocks = listOf(
            Heading(1, AnnotatedString("Title")),
            Paragraph(AnnotatedString("Para one.")),
            Paragraph(AnnotatedString("Para two.")),
            Divider,
            Quote(AnnotatedString("q")),
        )
        val links = Paragraph(AnnotatedString("links"))
        assertEquals(listOf(links) + blocks, parse("<table><tr><td>links</td><td>$chapter</td></tr></table>"))
        for (mark in listOf("<h6>x</h6>", "<hr>", "<blockquote>x</blockquote>", "<div><table><tr><td><h2>x</h2></td></tr></table></div>")) {
            assertTrue(lines("<table><tr><td>Prev</td><td><p>a</p>$mark</td><td>Next</td></tr></table>").none { "|" in it }, mark)
        }
        val long = "word ".repeat(200).trim()
        assertEquals(
            listOf("Prev", long, "Para two.", "Next"),
            lines("<table><tr><td>Prev</td><td><p>$long</p><p>Para two.</p></td><td>Next</td></tr></table>"),
        )
        // A hidden heading does not count.
        assertEquals(listOf("a | b"), lines("<table><tr><td>a<h1 hidden>x</h1></td><td>b</td></tr></table>"))
    }

    @Test
    fun aCellOverFiveHundredCharactersIsLayout() {
        fun row(length: Int) = lines("<table><tr><td><p>HP</p></td><td><p>${"x".repeat(length)}</p></td></tr></table>")
        assertEquals(listOf("HP | " + "x".repeat(500)), row(500))
        assertEquals(listOf("HP", "x".repeat(501)), row(501))
    }

    @Test
    fun tableInsidePreformattedText() {
        assertEquals(
            listOf(Preformatted("x\n\na\nb | c\ny")),
            parse("<pre>x\n<table><tr><td>a\nb</td><td>c</td></tr></table>y</pre>"),
        )
        assertEquals(
            listOf(Preformatted("a | b\nc | d")),
            parse("<pre><table><tr><td>a</td><td>b</td></tr><tr><td>c</td><td>d</td></tr></table></pre>"),
        )
    }

    @Test
    fun separatorsCarryNoStyleOrLink() {
        val row = (parse("<table><tr><td><b>a</b></td><td><a href='/x'>b</a></td><td><a href='/x'>c</a></td></tr></table>")
            .single() as Paragraph).text
        assertEquals("a | b | c", row.text)
        assertEquals("a", row.styled { it.fontWeight == FontWeight.Bold })
        assertEquals(listOf("b", "c"), row.links().map { it.first })
        val broken = single("<p><b>a<br></b><a href='/x'>b</a><br><a href='/y'>c</a></p>")
        assertEquals("a", broken.styled { it.fontWeight == FontWeight.Bold })
        assertEquals(listOf("b", "c"), broken.links().map { it.first })
        assertEquals("a\nb", single("<p><b>a<br>b</b></p>").styled { it.fontWeight == FontWeight.Bold })
    }

    @Test
    fun blankLinesBetweenBreaksSeparateParagraphs() {
        assertEquals(listOf("a", "b"), lines("a<br>&nbsp;<br>b"))
        assertEquals(listOf("a", "b"), lines("<div>a<br>\n &nbsp; &#8203;\n<br>b</div>"))
        assertEquals(listOf("a\n\u00a0\u00a0b"), lines("a<br>&nbsp;&nbsp;b"))
        assertEquals(listOf("a", "\u00a0b"), lines("a<br><br>&nbsp;b"))
        assertEquals(listOf("a\n\nb"), lines("<p>a<br>&nbsp;<br>b</p>"))
    }

    @Test
    fun zeroWidthOnlyBlocksAreDropped() {
        assertEquals(listOf("a"), lines("<p>&#8203;</p><p>&#xfeff; &nbsp;</p><p>a</p>"))
    }

    @Test
    fun listMarkerSurvivesAHeadingQuoteOrPreFirst() {
        val items = parse(
            "<ol><li><h3>head</h3>tail</li><li><blockquote><p>q</p></blockquote></li>" +
                "<li><pre>  x\n  y\n</pre></li><li>t<h3>later</h3></li></ol>"
        )
        assertEquals(listOf("1. head", "tail", "2. q", "3.   x\n  y", "4. t", "later"), items.map { listOf(it).plainText() })
        assertTrue(items.last() is Heading)
    }

    @Test
    fun otherBlockElementsSeparateText() {
        for (tag in listOf("legend", "dialog", "hgroup", "dir", "listing", "search")) {
            assertEquals(listOf("a", "b"), lines("a<$tag>b</$tag>").take(2), tag)
        }
        assertEquals(listOf("  a  b"), lines("<listing>  a  b</listing>"))
        // <plaintext> has no end tag: everything after it is text.
        assertEquals(listOf("a", "b</p>"), lines("a<plaintext>b</p>"))
    }

    @Test
    fun mediaAndOptionsAreDropped() {
        assertEquals(
            listOf("ab"),
            lines(
                "a<audio>no</audio><video><p>no</p></video><canvas>no</canvas><datalist><option>no</option></datalist>" +
                    "<option>no</option><optgroup label='g'><option>no</option></optgroup>b"
            ),
        )
    }

    @Test
    fun rubyReadingGoesInParentheses() {
        assertEquals("漢(kan)字(ji) x", single("<p><ruby>漢<rt> kan </rt>字<rp>(</rp><rt>ji</rt><rp>)</rp></ruby> x</p>").text)
        assertEquals("a", single("<p><ruby>a<rt> </rt></ruby></p>").text)
        assertEquals("a b", single("<p><ruby>a<rt><span> </span></rt></ruby> b</p>").text)
        assertEquals("a(b)", single("<p><ruby>a <rt> <span> b </span> </rt></ruby></p>").text)
    }

    @Test
    fun unexpectedElementsLoseAndRepeatNothing() {
        assertEquals(
            listOf("a", "b", "c", "d", "e f g", "h"),
            lines("<body>a<section>b</section><article>c</article><center>d</center>e <made-up>f</made-up> <font>g</font><xmp>h</xmp></body>"),
        )
        assertEquals(listOf("a", "b", "c"), lines("<ul>a<li>b</ul></li></div></p>c").map { it.removePrefix("• ") })
    }

    @Test
    fun plainTextHasNoMarkup() {
        val blocks = parse(
            "<h1>T</h1><p><b>a</b> <a href='/x'>link</a><img src='/i.png'></p><hr><ul><li>one</li></ul>" +
                "<table><tr><td>x</td><td>y</td></tr></table><pre> p</pre>"
        )
        assertEquals("T\n\na link\n\n• one\n\nx | y\n\n p", blocks.plainText())
    }

    @Test
    fun emptyInput() {
        assertEquals(emptyList(), parse(""))
    }

    @Test
    fun deeplyNestedMarkupOnASmallStack() {
        val pieces = listOf("div", "b", "span", "blockquote", "a href='/x'", "font")
        val inputs = pieces.map { "<$it>".repeat(5_000) + "deep" + "</${it.substringBefore(' ')}>".repeat(5_000) } +
            ("<ul><li>".repeat(5_000) + "deep") + ("<table><tr><td>".repeat(5_000) + "deep") +
            ("<ruby><rt>".repeat(5_000) + "deep")
        var failure: Throwable? = null
        var found = 0
        val thread = Thread(null, {
            runCatching { found = inputs.count { "deep" in parse(it).plainText() } }.onFailure { failure = it }
        }, "small-stack", 512L * 1024)
        thread.start()
        thread.join()
        failure?.let { throw it }
        assertEquals(inputs.size, found)
    }

    @Test
    fun largeInputsAreFast() {
        val paragraph = "<p>The quick <b>brown</b> fox <a href='/x'>jumps</a> over the lazy dog, again and again.</p>\n"
        val paragraphs = paragraph.repeat(500 * 1024 / paragraph.length + 1)
        fun fast(html: String) {
            val time = measureTime { assertTrue(parse(html).isNotEmpty()) }
            println("parsed ${html.length} chars in $time")
            assertTrue(time.inWholeMilliseconds < 2_000, "took $time")
        }
        parse(paragraph)
        fast(paragraphs)
        fast("word ".repeat(400_000))
        fast("a" + "<br>".repeat(20_000) + "b")
        fast("<p>a" + "<br>".repeat(20_000) + "b</p>")
        fast("<p>" + "<b>x</b><i>y</i>".repeat(20_000) + "</p>")
    }
}
