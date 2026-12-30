package com.programmersbox.novel.shared.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.chapterTap
import com.programmersbox.novel.shared.reader.html.tapAction
import com.programmersbox.novel.shared.translate.splitPlainText
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.details_retry
import otakuworld.kmpuiviews.generated.resources.loading
import otakuworld.kmpuiviews.generated.resources.reader_chapter_empty_body
import otakuworld.kmpuiviews.generated.resources.reader_chapter_empty_title
import otakuworld.kmpuiviews.generated.resources.reader_chapter_error_title

/** What one chapter page shows. Not data classes: comparing thousands of blocks on each change is slow. */
internal sealed interface ReaderPage {
    /** Also a chapter of a plain source that is still loading, which has no text. */
    class Plain(val text: String) : ReaderPage {
        /** The text as blocks, with the indexes that translation uses. */
        val paragraphs: List<ChapterBlock.Paragraph> by lazy(LazyThreadSafetyMode.NONE) { splitPlainText(text) }

        /** Where each of [paragraphs] starts in [text]. */
        val paragraphStarts: List<Int> by lazy(LazyThreadSafetyMode.NONE) {
            var end = 0
            paragraphs.map { paragraph -> text.indexOf(paragraph.text.text, end).also { end = it + paragraph.text.length } }
        }
    }

    class Blocks(val blocks: List<ChapterBlock>, val headers: Map<String, String>) : ReaderPage
    data object Loading : ReaderPage
    data object Empty : ReaderPage
    class Failed(val message: String) : ReaderPage
}

/**
 * The space the bars take while they show. It stays when they hide, so that the text does not jump. That is also why a window that
 * changes while they are hidden keeps the space of the window before, which can only grow then.
 */
internal class BarSpace(top: Dp = 0.dp, bottom: Dp = 0.dp) {
    var top = top
        private set
    var bottom = bottom
        private set
    private var measuredIn = IntSize.Zero

    fun update(bars: PaddingValues, barsShown: Boolean, window: IntSize) {
        val newTop = bars.calculateTopPadding()
        val newBottom = bars.calculateBottomPadding()
        if (!barsShown && top > 0.dp) measuredIn = window
        // Bars on their way back are smaller at first
        if (!barsShown || newTop == 0.dp) return
        if (window != measuredIn) {
            top = newTop
            bottom = newBottom
            measuredIn = window
        } else {
            top = maxOf(top, newTop)
            bottom = maxOf(bottom, newBottom)
        }
    }

    companion object {
        val Saver = listSaver<BarSpace, Float>(
            save = { listOf(it.top.value, it.bottom.value) },
            restore = { (top, bottom) -> BarSpace(top.dp, bottom.dp) },
        )
    }
}

@Composable
internal fun rememberReaderPage(viewModel: ReadViewModel): ReaderPage {
    val content = viewModel.content
    val error = viewModel.loadError
    val html = viewModel.loadsHtml
    val loading = viewModel.isLoadingPages && html
    return remember(content, error, loading, html) {
        when {
            error != null -> ReaderPage.Failed(error)
            content is ChapterContent.Html ->
                if (content.blocks.isEmpty()) ReaderPage.Empty else ReaderPage.Blocks(content.blocks, viewModel.headers.toMap())

            content is ChapterContent.Plain && (content.text.isNotEmpty() || !loading) -> ReaderPage.Plain(content.text)
            else -> ReaderPage.Loading
        }
    }
}

/** The loading, empty and error pages, centred in a window of [height]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderPageState(page: ReaderPage, height: Dp, onRetry: () -> Unit, onTap: () -> Unit) {
    val tapAction = Modifier.tapAction(onTap)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxWidth()
            .chapterTap(onTap)
            .heightIn(min = height)
            .padding(24.dp),
    ) {
        when (page) {
            ReaderPage.Loading -> {
                val description = stringResource(Res.string.loading)
                LoadingIndicator(Modifier.semantics { contentDescription = description }.then(tapAction))
            }

            ReaderPage.Empty -> Message(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(Res.string.reader_chapter_empty_title),
                body = stringResource(Res.string.reader_chapter_empty_body),
                textModifier = tapAction,
            )

            is ReaderPage.Failed -> {
                Message(
                    icon = Icons.Default.WifiOff,
                    title = stringResource(Res.string.reader_chapter_error_title),
                    body = page.message,
                    textModifier = tapAction,
                )
                Button(onClick = onRetry) { Text(stringResource(Res.string.details_retry)) }
            }

            is ReaderPage.Plain, is ReaderPage.Blocks -> Unit
        }
    }
}

@Composable
private fun Message(icon: ImageVector, title: String, body: String, textModifier: Modifier) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = textModifier)
    Text(
        body,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        // A plugin writes the error, so it can be any length
        maxLines = 8,
        overflow = TextOverflow.Ellipsis,
        modifier = textModifier.widthIn(max = 320.dp),
    )
}
