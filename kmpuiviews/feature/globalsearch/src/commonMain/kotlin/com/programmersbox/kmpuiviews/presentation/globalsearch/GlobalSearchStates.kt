package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.kmpuiviews.domain.SearchLanguagesState
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchUiState.NoMatches
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.gs_all_failed_body
import otakuworld.kmpuiviews.generated.resources.gs_all_failed_title
import otakuworld.kmpuiviews.generated.resources.gs_change_languages
import otakuworld.kmpuiviews.generated.resources.gs_no_matches_for
import otakuworld.kmpuiviews.generated.resources.gs_offline_body
import otakuworld.kmpuiviews.generated.resources.gs_offline_title
import otakuworld.kmpuiviews.generated.resources.gs_recent
import otakuworld.kmpuiviews.generated.resources.gs_recent_remove
import otakuworld.kmpuiviews.generated.resources.gs_retry_all
import otakuworld.kmpuiviews.generated.resources.gs_retry_failed
import otakuworld.kmpuiviews.generated.resources.gs_retry_source
import otakuworld.kmpuiviews.generated.resources.gs_search_for
import otakuworld.kmpuiviews.generated.resources.gs_source_failed_sentence
import otakuworld.kmpuiviews.generated.resources.gs_sources_answered
import otakuworld.kmpuiviews.generated.resources.gs_sources_failed_sentence
import otakuworld.kmpuiviews.generated.resources.gs_start_hint
import otakuworld.kmpuiviews.generated.resources.gs_try_now

private val MaxStartWidth = 640.dp

/** Recent searches that contain [typed], under a row that searches for it. */
internal fun LazyListScope.startItems(
    typed: String,
    recent: List<HistoryItem>,
    languages: SearchLanguagesState?,
    onSearch: (String) -> Unit,
    onDelete: (HistoryItem) -> Unit,
    onLanguages: () -> Unit,
) {
    val query = typed.trim()
    val matching = recent.filter { it.searchText.contains(query, ignoreCase = true) }

    if (query.isNotEmpty()) {
        item(key = "search_for") {
            StartRow(
                icon = Icons.Default.Search,
                text = AnnotatedString(stringResource(Res.string.gs_search_for, query)),
                shape = RoundedCornerShape(20.dp),
                onClick = { onSearch(query) },
                modifier = Modifier.animateItem().startWidth().padding(top = 6.dp),
            )
        }
    }

    if (matching.isNotEmpty()) {
        item(key = "recent_header") {
            Text(
                stringResource(Res.string.gs_recent),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .animateItem()
                    .startWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 6.dp)
                    .semantics { heading() }
            )
        }
    } else if (query.isEmpty()) {
        item(key = "start_hint") {
            Message(Icons.Default.Search, stringResource(Res.string.gs_start_hint), Modifier.animateItem())
        }
    }

    itemsIndexed(matching, key = { _, item -> "recent:${item.searchText}" }) { index, item ->
        val top = if (index == 0) 20.dp else 6.dp
        val bottom = if (index == matching.lastIndex) 20.dp else 6.dp
        StartRow(
            icon = Icons.Default.History,
            text = highlightMatch(item.searchText, query),
            shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            onClick = { onSearch(item.searchText) },
            modifier = Modifier.animateItem().startWidth().padding(bottom = 2.dp).testTag("gs_recent"),
        ) {
            IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Default.Close,
                    stringResource(Res.string.gs_recent_remove, item.searchText),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    if (languages.canChange) {
        item(key = "start_languages") {
            Row(Modifier.animateItem().startWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp)) {
                LanguageChip(languages, onLanguages)
            }
        }
    }
}

/** Centered in a wide window, with the start list's side margins. */
private fun Modifier.startWidth() = this
    .fillMaxWidth()
    .wrapContentWidth()
    .widthIn(max = MaxStartWidth)
    .fillMaxWidth()
    .padding(horizontal = 12.dp)

@Composable
private fun StartRow(
    icon: ImageVector,
    text: AnnotatedString,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onClick)
                    .heightIn(min = 54.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(icon, null)
                Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
    }
}

@Composable
private fun highlightMatch(text: String, query: String): AnnotatedString {
    val start = if (query.isEmpty()) -1 else text.indexOf(query, ignoreCase = true)
    if (start < 0) return AnnotatedString(text)
    val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    return buildAnnotatedString {
        append(text)
        addStyle(highlight, start, start + query.length)
    }
}

@Composable
internal fun OfflineMessage(onTryNow: () -> Unit, modifier: Modifier = Modifier) {
    Message(
        icon = Icons.Default.CloudOff,
        title = stringResource(Res.string.gs_offline_title),
        body = stringResource(Res.string.gs_offline_body),
        modifier = modifier,
    ) {
        Button(onClick = onTryNow) { Text(stringResource(Res.string.gs_try_now)) }
    }
}

@Composable
internal fun AllFailedMessage(count: Int, onRetryAll: () -> Unit, modifier: Modifier = Modifier) {
    Message(
        icon = Icons.Default.Error,
        title = stringResource(Res.string.gs_all_failed_title),
        body = pluralStringResource(Res.plurals.gs_all_failed_body, count, count),
        modifier = modifier,
    ) {
        Button(onClick = onRetryAll) { Text(stringResource(Res.string.gs_retry_all)) }
    }
}

/** [onRetry] retries every source in [NoMatches.failed]. */
@Composable
internal fun NoMatchesMessage(
    state: NoMatches,
    languages: SearchLanguagesState?,
    onRetry: () -> Unit,
    onLanguages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val failed = state.failed
    val answeredText = if (state.answered > 0) {
        pluralStringResource(Res.plurals.gs_sources_answered, state.answered, state.answered)
    } else {
        null
    }
    val failedText = when (failed.size) {
        0 -> null
        1 -> stringResource(Res.string.gs_source_failed_sentence, failed.single().title)
        else -> pluralStringResource(Res.plurals.gs_sources_failed_sentence, failed.size, failed.size)
    }
    Message(
        icon = Icons.Default.Search,
        title = stringResource(Res.string.gs_no_matches_for, state.query),
        body = listOfNotNull(answeredText, failedText).joinToString(" "),
        modifier = modifier,
    ) {
        if (failed.isNotEmpty()) {
            Button(onClick = onRetry) {
                Text(
                    failed.singleOrNull()
                        ?.let { stringResource(Res.string.gs_retry_source, it.title) }
                        ?: stringResource(Res.string.gs_retry_failed)
                )
            }
        }
        if (languages.canChange) {
            Button(
                onClick = onLanguages,
                // The main action when no language is chosen, so no source was searched
                colors = if (state.answered == 0) {
                    ButtonDefaults.buttonColors()
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                },
            ) { Text(stringResource(Res.string.gs_change_languages)) }
        }
    }
}

@Composable
private fun Message(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String = "",
    actions: @Composable () -> Unit = {},
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, top = 72.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(52.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        if (body.isNotEmpty()) {
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { actions() }
    }
}
