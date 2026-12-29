package com.programmersbox.novel.shared.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.chapterTap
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
    class Plain(val text: String) : ReaderPage
    class Blocks(val blocks: List<ChapterBlock>, val headers: Map<String, String>) : ReaderPage
    data object Loading : ReaderPage
    data object Empty : ReaderPage
    class Failed(val message: String) : ReaderPage
}

@Composable
internal fun rememberReaderPage(viewModel: ReadViewModel): ReaderPage {
    val content = viewModel.content
    val error = viewModel.loadError
    val loading = viewModel.isLoadingPages && viewModel.loadsHtml
    return remember(content, error, loading) {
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
                LoadingIndicator(Modifier.semantics { contentDescription = description })
            }

            ReaderPage.Empty -> Message(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(Res.string.reader_chapter_empty_title),
                body = stringResource(Res.string.reader_chapter_empty_body),
            )

            is ReaderPage.Failed -> {
                Message(
                    icon = Icons.Default.WifiOff,
                    title = stringResource(Res.string.reader_chapter_error_title),
                    body = page.message,
                )
                Button(onClick = onRetry) { Text(stringResource(Res.string.details_retry)) }
            }

            is ReaderPage.Plain, is ReaderPage.Blocks -> Unit
        }
    }
}

@Composable
private fun Message(icon: ImageVector, title: String, body: String) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(
        body,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        // A plugin writes the error, so it can be any length
        maxLines = 8,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 320.dp),
    )
}
