package com.programmersbox.novel.shared.reader.html

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.internal.StringUtil
import com.fleeksoft.ksoup.nodes.DataNode
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode

/**
 * Turns a chapter's HTML into blocks. The HTML is untrusted: only web links and images are kept, and
 * nothing here recurses once per nesting level.
 */
fun parseChapterHtml(html: String, baseUrl: String): List<ChapterBlock> =
    ChapterHtmlParser(baseUrl).parse(Ksoup.parse(html, baseUrl))

private val droppedTags = setOf(
    "script", "style", "template", "iframe", "object", "embed", "svg",
    "input", "button", "select", "textarea", "datalist", "option", "optgroup", "head", "rp",
    "audio", "video", "canvas",
)

/** Elements that end the paragraph before and after them. Everything unknown is inline. */
private val blockTags = setOf(
    "html", "body", "div", "p", "section", "article", "center", "header", "footer", "main", "nav", "aside",
    "figure", "figcaption", "form", "fieldset", "address", "details", "summary", "dl", "dt", "dd",
    "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "menu", "dir", "li",
    "pre", "xmp", "listing", "plaintext", "legend", "dialog", "hgroup", "search",
    "table", "caption", "tr",
)

/** A table cell holding one of these, or this much text, lays the page out. */
private val layoutCellTags = setOf("h1", "h2", "h3", "h4", "h5", "h6", "hr", "blockquote")
private const val MAX_DATA_CELL_CHARS = 500

private val hiddenStyle = Regex("(^|;)\\s*display\\s*:\\s*none", RegexOption.IGNORE_CASE)

private data class Format(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val subscript: Boolean = false,
    val superscript: Boolean = false,
    val monospace: Boolean = false,
    val link: String? = null,
) {
    fun spanStyle(): SpanStyle? {
        val style = SpanStyle(
            fontWeight = if (bold) FontWeight.Bold else null,
            fontStyle = if (italic) FontStyle.Italic else null,
            textDecoration = listOfNotNull(
                TextDecoration.Underline.takeIf { underline },
                TextDecoration.LineThrough.takeIf { strikethrough },
            ).takeIf { it.isNotEmpty() }?.let { TextDecoration.combine(it) },
            baselineShift = when {
                subscript -> BaselineShift.Subscript
                superscript -> BaselineShift.Superscript
                else -> null
            },
            fontFamily = if (monospace) FontFamily.Monospace else null,
        )
        return style.takeIf { it != SpanStyle() }
    }
}

private class ListState(val ordered: Boolean, var next: Int)

private class Item(val marker: String, val depth: Int) {
    var markerUsed = false
}

/** What kind of block text becomes. */
private sealed interface Kind {
    data object Paragraph : Kind
    data class Heading(val level: Int) : Kind
    data object Quote : Kind
    data class ListItem(val item: Item) : Kind
    data object Preformatted : Kind
}

/** What an element hands down to its children. */
private data class Context(
    val format: Format = Format(),
    val kind: Kind = Kind.Paragraph,
    val list: ListState? = null,
    val listDepth: Int = 0,
    val inParagraph: Boolean = false,
    val preformatted: Boolean = false,
    /** In a row of short values, which stays one line. Other rows only lay the page out. */
    val dataRow: Boolean = false,
    /** In a cell of such a row, where block edges and line breaks are only spaces. */
    val inCell: Boolean = false,
)

private class ChapterHtmlParser(private val baseUrl: String) {
    private val blocks = mutableListOf<ChapterBlock>()

    /** Work left to do, last first. Used instead of recursion. */
    private val pending = ArrayDeque<() -> Unit>()

    // The block being built.
    private val text = StringBuilder()
    private val formats = mutableListOf<Pair<Int, Format>>() // where each format starts
    private var kind: Kind = Kind.Paragraph

    // Written only when more text follows, so that block edges stay trimmed.
    private var space: Format? = null
    private var lineBreaks = 0
    private var cellSeparator = false
    private val heldBlanks = StringBuilder() // &nbsp; after a <br>: indentation, or a blank line
    private var unopenedReadings = 0

    private var lastImageFailed = false

    fun parse(root: Node): List<ChapterBlock> {
        visit(root, Context())
        while (pending.isNotEmpty()) pending.removeLast().invoke()
        flush()
        return blocks
    }

    private fun visit(node: Node, context: Context) {
        when (node) {
            is TextNode -> append(node.getWholeText(), context)
            is DataNode -> append(node.getWholeData(), context) // e.g. inside <xmp>
            is Element -> element(node, context)
        }
    }

    private fun visitChildren(element: Element, context: Context) {
        element.childNodes().asReversed().forEach { child -> pending.addLast { visit(child, context) } }
    }

    private fun element(element: Element, context: Context) {
        val tag = element.normalName()
        if (element.isDropped()) return
        when (tag) {
            "br" -> lineBreak(context)
            "img" -> image(element)
            "noscript" -> noscript(element)
            "hr" -> {
                flush()
                blocks.add(ChapterBlock.Divider)
            }

            "rt" -> ruby(element, context)
            "td", "th" -> {
                if (!context.dataRow) {
                    blockEdge(context)
                } else if (text.isNotEmpty() && lineBreaks == 0 && text.last() != '\n') {
                    // Not before the first cell of a line, which only <pre> can leave in the buffer.
                    cellSeparator = true
                }
                visitChildren(element, context.copy(inCell = context.dataRow))
            }

            else -> {
                if (tag in blockTags) {
                    // A row and a table always end the line, even inside a cell.
                    val edge = if (tag == "tr" || tag == "table") context.copy(inCell = false) else context
                    blockEdge(edge)
                    pending.addLast { blockEdge(edge) }
                }
                visitChildren(element, childContext(element, tag, context))
            }
        }
    }

    private fun childContext(element: Element, tag: String, context: Context): Context {
        val format = context.format
        // A list item whose marker is still to be written stays one, so that the marker is not lost.
        val markerWaiting = (context.kind as? Kind.ListItem)?.item?.markerUsed == false
        // Preformatted text and table cells keep their kind whatever is inside them.
        fun kind(kind: Kind) = if (context.preformatted || context.inCell) context else context.copy(kind = kind)
        return when (tag) {
            "b", "strong" -> context.copy(format = format.copy(bold = true))
            "i", "em", "cite" -> context.copy(format = format.copy(italic = true))
            "u", "ins" -> context.copy(format = format.copy(underline = true))
            "s", "del", "strike" -> context.copy(format = format.copy(strikethrough = true))
            "sub" -> context.copy(format = format.copy(subscript = true, superscript = false))
            "sup" -> context.copy(format = format.copy(superscript = true, subscript = false))
            "code" -> context.copy(format = format.copy(monospace = true))
            "a" -> webUrl(element.attr("href"))
                ?.let { context.copy(format = format.copy(link = it)) }
                ?: context

            "p" -> context.copy(inParagraph = true)
            "h1", "h2", "h3", "h4", "h5", "h6" ->
                if (markerWaiting) context else kind(Kind.Heading(tag[1].digitToInt()))

            "blockquote" -> if (markerWaiting) context else kind(Kind.Quote)
            "pre", "xmp", "listing", "plaintext" -> when {
                context.inCell -> context
                markerWaiting -> context.copy(preformatted = true)
                else -> context.copy(kind = Kind.Preformatted, preformatted = true)
            }

            "table" -> context.copy(dataRow = false, inCell = false)
            "tr" -> context.copy(dataRow = element.isDataRow(), inCell = false)
            "ul", "ol", "menu" -> context.copy(
                list = ListState(tag == "ol", element.attr("start").trim().toIntOrNull() ?: 1),
                listDepth = context.listDepth + 1,
            )

            "li" -> {
                val list = context.list
                val marker = if (list?.ordered == true) "${list.next++}." else "•"
                kind(Kind.ListItem(Item(marker, (context.listDepth - 1).coerceAtLeast(0))))
            }

            else -> context
        }
    }

    private fun blockEdge(context: Context) {
        when {
            context.inCell -> addSpace(context)
            // Inside <pre> a block only starts a new line.
            context.preformatted && text.isNotEmpty() -> lineBreaks = 1
            else -> flush()
        }
    }

    private fun addSpace(context: Context) {
        if (space == null && lineBreaks == 0) space = context.format
    }

    private fun lineBreak(context: Context) {
        when {
            context.inCell -> addSpace(context)
            context.preformatted -> append("\n", context)
            else -> {
                lineBreaks++
                space = null
                heldBlanks.clear()
            }
        }
    }

    private fun append(value: String, context: Context) {
        for (char in value) {
            if (!context.preformatted && char.isHtmlSpace()) {
                addSpace(context)
            } else if (context.inCell && (cellSeparator || text.isEmpty()) && char.isBlankText()) {
                continue // an &nbsp; that only fills a cell
            } else if (lineBreaks > 0 && !context.preformatted && char.isBlankText()) {
                heldBlanks.append(char)
            } else {
                write(char, context)
            }
        }
    }

    private fun write(char: Char, context: Context) {
        // Outside <p>, sites separate paragraphs with two or more <br>.
        val indent = heldBlanks.toString()
        if (lineBreaks >= 2 && !context.inParagraph && !context.preformatted) flush()
        if (text.isNotEmpty()) {
            when {
                cellSeparator -> {
                    mark(Format())
                    text.append(" | ")
                }

                lineBreaks > 0 -> {
                    // A style or link covers the line break only if it goes on after it.
                    if (formats.lastOrNull()?.second != context.format) mark(Format())
                    repeat(lineBreaks) { text.append('\n') }
                }

                // No space before a ruby reading.
                else -> space?.takeIf { unopenedReadings == 0 }?.let {
                    if (text.last() != '\n') {
                        mark(it)
                        text.append(' ')
                    }
                }
            }
        }
        space = null
        lineBreaks = 0
        cellSeparator = false
        heldBlanks.clear()
        lastImageFailed = false
        if (text.isEmpty()) kind = context.kind
        mark(context.format)
        text.append(indent)
        repeat(unopenedReadings) { text.append('(') }
        unopenedReadings = 0
        text.append(char)
    }

    private fun mark(format: Format) {
        if (formats.lastOrNull()?.second != format) formats.add(text.length to format)
    }

    private fun flush() {
        // Only preformatted text can end in a newline.
        while (text.endsWith('\n')) text.setLength(text.length - 1)
        if (text.any { !it.isBlankText() }) {
            blocks.add(
                when (val kind = kind) {
                    Kind.Paragraph -> ChapterBlock.Paragraph(annotated())
                    is Kind.Heading -> ChapterBlock.Heading(kind.level, annotated())
                    Kind.Quote -> ChapterBlock.Quote(annotated())
                    is Kind.ListItem -> {
                        val marker = if (kind.item.markerUsed) "" else kind.item.marker
                        kind.item.markerUsed = true
                        ChapterBlock.ListItem(marker, kind.item.depth, annotated())
                    }

                    Kind.Preformatted -> ChapterBlock.Preformatted(text.toString())
                }
            )
        }
        text.clear()
        formats.clear()
        space = null
        lineBreaks = 0
        cellSeparator = false
        heldBlanks.clear()
    }

    private fun annotated(): AnnotatedString {
        val builder = AnnotatedString.Builder(text.toString())
        var link: String? = null
        var linkStart = 0
        fun closeLink(end: Int) {
            link?.let { builder.addLink(LinkAnnotation.Url(it), linkStart, end) }
        }
        formats.forEachIndexed { index, (start, format) ->
            val end = formats.getOrNull(index + 1)?.first ?: text.length
            format.spanStyle()?.let { builder.addStyle(it, start, end) }
            // One link can hold several formats, and must stay one link.
            if (format.link != link) {
                closeLink(start)
                link = format.link
                linkStart = start
            }
        }
        closeLink(text.length)
        return builder.toAnnotatedString()
    }

    private fun image(element: Element) {
        // Lazy loaders often put a placeholder file in src, so their own attributes come first.
        val url = listOf("data-src", "data-lazy-src", "data-original", "src")
            .firstNotNullOfOrNull { webUrl(element.attr(it)) }
            ?: largestFromSrcset(element.attr("srcset"))
        lastImageFailed = url == null
        if (url != null) {
            flush()
            blocks.add(ChapterBlock.Image(url, element.attr("alt").ifBlank { null }))
        }
    }

    /** Lazy loaders put the real image in `<noscript>` after a placeholder. */
    private fun noscript(element: Element) {
        if (!lastImageFailed) return
        element.childNodes()
            .firstOrNull { it is Element && it.normalName() == "img" }
            ?.let { image(it as Element) }
    }

    /** The reading of a `<ruby>` goes in parentheses, which are only written if it has text. */
    private fun ruby(element: Element, context: Context) {
        unopenedReadings++
        pending.addLast {
            if (unopenedReadings > 0) {
                unopenedReadings--
            } else {
                space = null
                write(')', context)
            }
        }
        visitChildren(element, context)
    }

    /** The widest or densest web address in a `srcset`. Addresses may themselves contain commas. */
    private fun largestFromSrcset(srcset: String): String? {
        var best: String? = null
        var bestSize = -1.0
        var i = 0
        while (i < srcset.length) {
            while (i < srcset.length && (srcset[i].isHtmlSpace() || srcset[i] == ',')) i++
            val start = i
            while (i < srcset.length && !srcset[i].isHtmlSpace()) i++
            val address = srcset.substring(start, i)
            var descriptor = ""
            if (!address.endsWith(',')) {
                val from = i
                while (i < srcset.length && srcset[i] != ',') i++
                descriptor = srcset.substring(from, i).trim()
            }
            val size = descriptor.dropLast(1).toDoubleOrNull() ?: 1.0
            val url = webUrl(address.trimEnd(','))
            if (url != null && size > bestSize) {
                best = url
                bestSize = size
            }
        }
        return best
    }

    /** [address] resolved against the chapter's address, or null unless the result is http or https. */
    private fun webUrl(address: String): String? {
        if (address.isBlank()) return null
        val url = StringUtil.resolve(baseUrl, address.trim())
        return url.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
    }
}

private fun Element.isDropped() =
    normalName() in droppedTags || hasAttr("hidden") || hiddenStyle.containsMatchIn(attr("style"))

private enum class Cell { Blank, Value, Layout }

/** Whether this `<tr>` holds values, such as a status screen, rather than parts of a page. */
private fun Element.isDataRow(): Boolean {
    val cells = childNodes().filterIsInstance<Element>().filter { it.normalName() == "td" || it.normalName() == "th" }
    // The count check first: layouts nest one-cell tables, and looking into a cell walks it.
    if (cells.size < 2) return false
    var values = 0
    for (cell in cells) {
        when (cell.look()) {
            Cell.Layout -> return false
            Cell.Value -> values++
            Cell.Blank -> Unit
        }
    }
    return values > 1
}

/** Stops as soon as the cell is known to be layout, so huge cells cost little. */
private fun Element.look(): Cell {
    var shown = 0
    val nodes = ArrayDeque<Node>()
    nodes.add(this)
    while (nodes.isNotEmpty()) {
        when (val node = nodes.removeLast()) {
            is TextNode -> for (char in node.getWholeText()) {
                if (!char.isBlankText() && ++shown > MAX_DATA_CELL_CHARS) return Cell.Layout
            }

            is Element -> if (!node.isDropped()) {
                if (node.normalName() in layoutCellTags) return Cell.Layout
                nodes.addAll(node.childNodes())
            }
        }
    }
    return if (shown == 0) Cell.Blank else Cell.Value
}

/** Characters that show nothing on their own. */
private fun Char.isBlankText() = isWhitespace() || this == '\u00a0' || this == '\u200b' || this == '\ufeff'

private fun Char.isHtmlSpace() = this == ' ' || this == '\n' || this == '\t' || this == '\r' || this == '\u000c'
