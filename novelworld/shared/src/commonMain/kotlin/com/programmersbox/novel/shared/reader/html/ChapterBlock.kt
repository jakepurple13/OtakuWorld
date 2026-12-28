package com.programmersbox.novel.shared.reader.html

import androidx.compose.ui.text.AnnotatedString

/** One piece of a chapter. The reader draws each as its own lazy list item. */
sealed interface ChapterBlock {
    data class Paragraph(val text: AnnotatedString) : ChapterBlock
    data class Heading(val level: Int, val text: AnnotatedString) : ChapterBlock
    data class Quote(val text: AnnotatedString) : ChapterBlock

    /** [marker] is empty for the second and later paragraphs of one item. [depth] starts at 0. */
    data class ListItem(val marker: String, val depth: Int, val text: AnnotatedString) : ChapterBlock
    data class Preformatted(val text: String) : ChapterBlock
    data class Image(val url: String, val description: String?) : ChapterBlock
    data object Divider : ChapterBlock
}

/** The chapter as plain text, for translation and summaries. Images and dividers are left out. */
fun List<ChapterBlock>.plainText(): String = mapNotNull { block ->
    when (block) {
        is ChapterBlock.Paragraph -> block.text.text
        is ChapterBlock.Heading -> block.text.text
        is ChapterBlock.Quote -> block.text.text
        is ChapterBlock.ListItem ->
            if (block.marker.isEmpty()) block.text.text else "${block.marker} ${block.text.text}"

        is ChapterBlock.Preformatted -> block.text
        is ChapterBlock.Image, ChapterBlock.Divider -> null
    }
}.joinToString("\n\n")
