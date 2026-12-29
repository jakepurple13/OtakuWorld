package com.programmersbox.novel.shared.translate

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import com.programmersbox.kmpuiviews.translation.files.sha1Hex
import com.programmersbox.novel.shared.reader.html.ChapterBlock

/** [key]: hash of the text plus which occurrence it is, e.g. "9f2c…#0". [index]: position in the chapter's blocks. */
data class TranslatableBlock(
    val index: Int,
    val key: String,
    val text: String,
    val isHeading: Boolean = false,
)

private const val HASH_LENGTH = 16

/** The blocks to translate. Keys are saved to disk, so they must not change. */
fun List<ChapterBlock>.translatable(): List<TranslatableBlock> {
    val seen = mutableMapOf<String, Int>()
    return mapIndexedNotNull { index, block ->
        val text = block.translatableText() ?: return@mapIndexedNotNull null
        val hash = sha1Hex(text.trim()).take(HASH_LENGTH)
        val occurrence = seen.getOrElse(hash) { 0 }
        seen[hash] = occurrence + 1
        TranslatableBlock(index, "$hash#$occurrence", text, block is ChapterBlock.Heading)
    }
}

/** Null for a block that is left as it is. */
internal fun ChapterBlock.translatableText(): String? = when (this) {
    is ChapterBlock.Paragraph -> text.text
    is ChapterBlock.Heading -> text.text
    is ChapterBlock.Quote -> text.text
    is ChapterBlock.ListItem -> text.text
    is ChapterBlock.Preformatted, is ChapterBlock.Image, ChapterBlock.Divider -> null
}?.takeIf { it.any(Char::isLetter) }

/** A plain-text chapter as one paragraph per line. */
fun splitPlainText(text: String): List<ChapterBlock.Paragraph> = text.lines()
    .filter { it.isNotBlank() }
    .map { ChapterBlock.Paragraph(AnnotatedString(it)) }

/**
 * Parts of at most [max] characters, cut after a sentence where possible, otherwise after a space.
 * Joined, they are [text] again.
 */
fun splitLongText(text: String, max: Int = 2_000): List<String> {
    require(max >= 2) { "A surrogate pair needs two characters" }
    val parts = mutableListOf<String>()
    var start = 0
    while (text.length - start > max) {
        val cuts = start + max downTo start + 1
        var cut = cuts.firstOrNull { text.endsSentenceAt(it) }
            ?: cuts.firstOrNull { text[it - 1].isWhitespace() }
            ?: (start + max)
        if (text[cut - 1].isHighSurrogate() && text[cut].isLowSurrogate()) cut--
        parts.add(text.substring(start, cut))
        start = cut
    }
    parts.add(text.substring(start))
    return parts
}

private const val FULL_WIDTH_ENDS = "。！？"
private const val SENTENCE_ENDS = ".!?…$FULL_WIDTH_ENDS"
private const val CLOSERS = "\"'”’」』）)"

/** Whether cutting before [cut] leaves a whole sentence behind. */
private fun String.endsSentenceAt(cut: Int): Boolean {
    var last = cut - 1
    if (this[last] == '\n') return true
    val spaced = this[last].isWhitespace()
    while (last >= 0 && this[last].isWhitespace()) last--
    while (last >= 0 && this[last] in CLOSERS) last--
    if (last < 0) return false
    // "3.5" is one word, so only full-width marks end a sentence without a space after them.
    if (spaced) return this[last] in SENTENCE_ENDS
    val next = getOrNull(cut)
    return this[last] in FULL_WIDTH_ENDS && (next == null || next !in CLOSERS && next !in FULL_WIDTH_ENDS)
}

/** The block's text as [translation], keeping a style that covers all of the original. */
fun ChapterBlock.withTranslation(translation: String): ChapterBlock = when (this) {
    is ChapterBlock.Paragraph -> copy(text = text.translatedAs(translation))
    is ChapterBlock.Heading -> copy(text = text.translatedAs(translation))
    is ChapterBlock.Quote -> copy(text = text.translatedAs(translation))
    is ChapterBlock.ListItem -> copy(text = text.translatedAs(translation))
    is ChapterBlock.Preformatted, is ChapterBlock.Image, ChapterBlock.Divider -> this
}

private fun AnnotatedString.translatedAs(translation: String): AnnotatedString {
    // One style can come in several spans, one for each change in the styles around it.
    fun <T : Any> whole(value: (SpanStyle) -> T?): T? = spanStyles
        .mapNotNull { value(it.item) }
        .distinct()
        .firstOrNull { wanted -> covers(spanStyles.filter { value(it.item) == wanted }) }

    val decorations = listOf(TextDecoration.Underline, TextDecoration.LineThrough).filter { decoration ->
        covers(spanStyles.filter { it.item.textDecoration?.contains(decoration) == true })
    }
    val style = SpanStyle(
        fontWeight = whole { it.fontWeight },
        fontStyle = whole { it.fontStyle },
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
        baselineShift = whole { it.baselineShift },
        fontFamily = whole { it.fontFamily },
    )
    val links = getLinkAnnotations(0, length)
    val link = links
        .mapNotNull { it.item as? LinkAnnotation.Url }
        .distinct()
        .firstOrNull { url -> covers(links.filter { it.item == url }) }

    return AnnotatedString.Builder(translation).apply {
        if (style != SpanStyle()) addStyle(style, 0, translation.length)
        link?.let { addLink(it, 0, translation.length) }
    }.toAnnotatedString()
}

/** Whether [ranges] together hold every character that shows. */
private fun AnnotatedString.covers(ranges: List<AnnotatedString.Range<*>>): Boolean =
    ranges.isNotEmpty() && text.indices.all { i ->
        text[i].isWhitespace() || ranges.any { i >= it.start && i < it.end }
    }

/** The start of the chapter, for detecting its language. Headings are often in another language. */
fun detectionSample(blocks: List<TranslatableBlock>, max: Int = 1_000): String {
    val body = blocks.filterNot { it.isHeading }.ifEmpty { blocks }
    val sample = StringBuilder()
    for (block in body) {
        if (sample.length >= max) break
        if (sample.isNotEmpty()) sample.append('\n')
        sample.append(block.text)
    }
    val end = minOf(max, sample.length)
    val splitsPair = end > 0 && end < sample.length && sample[end - 1].isHighSurrogate()
    return sample.substring(0, if (splitsPair) end - 1 else end)
}
