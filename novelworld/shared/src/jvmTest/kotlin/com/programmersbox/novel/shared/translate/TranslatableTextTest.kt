package com.programmersbox.novel.shared.translate

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Heading
import com.programmersbox.novel.shared.reader.html.ChapterBlock.ListItem
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Paragraph
import com.programmersbox.novel.shared.reader.html.ChapterBlock.Quote
import com.programmersbox.novel.shared.reader.html.parseChapterHtml
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TranslatableTextTest {
    private val bold = SpanStyle(fontWeight = FontWeight.Bold)
    private val italic = SpanStyle(fontStyle = FontStyle.Italic)

    private fun paragraph(text: String) = Paragraph(AnnotatedString(text))

    private fun parsed(html: String) = parseChapterHtml(html, "https://novels.example/1").single()

    private fun ChapterBlock.translated() = (withTranslation("done") as Paragraph).text

    @Test
    fun `only text blocks with letters are translated`() {
        val blocks = listOf(
            paragraph("a"),
            ChapterBlock.Image("https://novels.example/a.png", "picture"),
            ChapterBlock.Divider,
            paragraph("***"),
            paragraph("……"),
            ChapterBlock.Preformatted("x"),
            Heading(1, AnnotatedString("b")),
            Quote(AnnotatedString("c")),
            ListItem("•", 0, AnnotatedString("d")),
        ).translatable()

        assertEquals(listOf("a", "b", "c", "d"), blocks.map { it.text })
        assertEquals(listOf(0, 6, 7, 8), blocks.map { it.index })
    }

    @Test
    fun `equal texts get different keys`() {
        val (first, second) = listOf(paragraph("はい。"), paragraph("はい。")).translatable().map { it.key }

        assertNotEquals(first, second)
        assertTrue(first.endsWith("#0"))
        assertTrue(second.endsWith("#1"))
        assertEquals(first.substringBefore('#'), second.substringBefore('#'))
        assertEquals(16, first.substringBefore('#').length)
    }

    @Test
    fun `inserting a block keeps the other keys`() {
        val before = listOf(paragraph("one"), paragraph("two")).translatable().map { it.key }
        val after = listOf(paragraph("new"), paragraph("one"), ChapterBlock.Divider, paragraph(" two "))
            .translatable()
            .map { it.key }

        assertEquals(before, after.drop(1))
    }

    @Test
    fun `plain text splits on line breaks and drops blank lines`() {
        assertEquals(listOf("a", "b", "c"), splitPlainText("a\n\nb\r\n  \nc\n").map { it.text.text })
    }

    @Test
    fun `long text splits at sentence ends and joins back unchanged`() {
        listOf("これは文です。", "「はい！」", "This is a sentence. ", "He said \"why?\" ").forEach { sentence ->
            val text = sentence.repeat(1_000)
            val parts = splitLongText(text)

            assertTrue(parts.size > 1)
            assertEquals(text, parts.joinToString(""))
            assertTrue(parts.all { it.length <= 2_000 })
            assertTrue(parts.all { it.endsWith(sentence) }, "cut inside a sentence: $sentence")
        }
        assertEquals(listOf("short. text"), splitLongText("short. text"))
    }

    @Test
    fun `a long text without sentence ends still splits`() {
        val text = "あ".repeat(5_000)
        val parts = splitLongText(text)

        assertEquals(3, parts.size)
        assertEquals(text, parts.joinToString(""))

        // The limit falls in the middle of a pair.
        val pairs = "a" + "😀".repeat(2_000)
        val pairParts = splitLongText(pairs)
        assertEquals(pairs, pairParts.joinToString(""))
        assertTrue(pairParts.all { it.length <= 2_000 })
        assertTrue(pairParts.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })

        // Words are not cut while there is a space to cut at.
        assertTrue(splitLongText("word ".repeat(1_000)).all { it.endsWith("word ") })
    }

    @Test
    fun `a fully bold paragraph stays bold`() {
        val text = parsed("<p><b>one <i>two</i></b> <strong>three</strong></p>").translated()

        assertEquals("done", text.text)
        assertEquals(listOf(AnnotatedString.Range(bold, 0, 4)), text.spanStyles)

        val both = parsed("<p><i><b>all</b></i></p>").translated()
        assertEquals(listOf(bold.merge(italic)), both.spanStyles.map { it.item })
    }

    @Test
    fun `a partly bold or linked paragraph loses that styling`() {
        val text = parsed("<p><b>one</b> two <a href=\"/x\">three</a></p>").translated()
        assertEquals("done", text.text)
        assertTrue(text.spanStyles.isEmpty())
        assertTrue(text.getLinkAnnotations(0, text.length).isEmpty())

        // A link over the whole block is not partial, so it stays.
        val linked = parsed("<p><a href=\"/x\">one <b>two</b></a></p>").translated()
        val link = linked.getLinkAnnotations(0, linked.length).single()
        assertEquals(0 to 4, link.start to link.end)
        assertEquals("https://novels.example/x", (link.item as LinkAnnotation.Url).url)

        // Two links are not one.
        val two = parsed("<p><a href=\"/x\">one</a><a href=\"/y\">two</a></p>").translated()
        assertTrue(two.getLinkAnnotations(0, two.length).isEmpty())
    }

    @Test
    fun `block type, heading level, list marker and depth stay`() {
        val text = buildAnnotatedString { withStyle(italic) { append("x") } }
        val translation = buildAnnotatedString { withStyle(italic) { append("y") } }

        assertEquals(Heading(3, translation), Heading(3, text).withTranslation("y"))
        assertEquals(Quote(translation), Quote(text).withTranslation("y"))
        assertEquals(ListItem("2.", 1, translation), ListItem("2.", 1, text).withTranslation("y"))
        assertEquals(Paragraph(translation), Paragraph(text).withTranslation("y"))
        assertEquals(ChapterBlock.Divider, ChapterBlock.Divider.withTranslation("y"))

        val link = buildAnnotatedString { withLink(LinkAnnotation.Url("https://a.example")) { append("x") } }
        val linked = Paragraph(link).withTranslation("") as Paragraph
        assertEquals("", linked.text.text)
    }

    @Test
    fun `the sample skips headings when there is body text`() {
        val heading = Heading(1, AnnotatedString("Chapter"))

        assertEquals("body\nmore", detectionSample(listOf(heading, paragraph("body"), paragraph("more")).translatable()))
        assertEquals("Chapter", detectionSample(listOf(heading).translatable()))
        assertEquals("abc", detectionSample(listOf(paragraph("abcdef")).translatable(), max = 3))
        assertEquals("a", detectionSample(listOf(paragraph("a😀")).translatable(), max = 2))
    }
}
