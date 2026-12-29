package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.presentation.components.M3CoverCard
import com.programmersbox.kmpuiviews.utils.ComposableUtils
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.details_error_title
import otakuworld.kmpuiviews.generated.resources.details_error_unknown
import otakuworld.kmpuiviews.generated.resources.details_find_elsewhere
import otakuworld.kmpuiviews.generated.resources.details_other_source_no_match
import otakuworld.kmpuiviews.generated.resources.details_other_source_results
import otakuworld.kmpuiviews.generated.resources.details_other_source_searching
import otakuworld.kmpuiviews.generated.resources.details_other_sources_see_all
import otakuworld.kmpuiviews.generated.resources.details_other_sources_title

/**
 * The body of the Details error page. [otherSources] `null` is the plain card with Retry and Find elsewhere (auto-search
 * off); a list is the card plus the matches found on other sources (auto-search on).
 */
@Composable
internal fun DetailErrorContent(
    sourceName: String,
    message: String?,
    isRefreshing: Boolean,
    otherSources: List<OtherSourceRow>?,
    promoteFindElsewhere: Boolean,
    onRetry: () -> Unit,
    onFindElsewhere: () -> Unit,
    onOpen: (KmpItemModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = otherSources,
        contentKey = { it != null },
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) { rows ->
        if (rows != null) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                ErrorCard(sourceName = sourceName, message = message) {
                    DetailErrorRetry(isRefreshing = isRefreshing, onRetry = onRetry)
                }
                OtherSourcesSection(
                    rows = rows,
                    onSeeAll = onFindElsewhere,
                    onOpen = onOpen,
                )
            }
        } else {
            ErrorCard(
                sourceName = sourceName,
                message = message,
                modifier = Modifier.padding(16.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (promoteFindElsewhere) {
                        key("find") { FindElsewhereButton(promoted = true, onClick = onFindElsewhere) }
                        key("retry") {
                            DetailErrorRetry(isRefreshing = isRefreshing, onRetry = onRetry, style = RetryStyle.Tonal)
                        }
                    } else {
                        key("retry") {
                            DetailErrorRetry(isRefreshing = isRefreshing, onRetry = onRetry, style = RetryStyle.Filled)
                        }
                        key("find") { FindElsewhereButton(promoted = false, onClick = onFindElsewhere) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(
    sourceName: String,
    message: String?,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    Card(modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(Icons.Default.Warning, null)
            Text(
                stringResource(Res.string.details_error_title, sourceName),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                message ?: stringResource(Res.string.details_error_unknown),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            actions()
        }
    }
}

@Composable
private fun FindElsewhereButton(promoted: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        if (promoted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
    )
    val content by animateColorAsState(
        if (promoted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
    )
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) { Text(stringResource(Res.string.details_find_elsewhere)) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OtherSourcesSection(
    rows: List<OtherSourceRow>,
    onSeeAll: () -> Unit,
    onOpen: (KmpItemModel) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.details_other_sources_title),
                style = MaterialTheme.typography.titleSmall,
            )
            if (rows.any { it.status == OtherSourceStatus.Searching }) {
                Spacer(Modifier.width(8.dp))
                LoadingIndicator(Modifier.size(24.dp))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSeeAll) { Text(stringResource(Res.string.details_other_sources_see_all)) }
        }

        val found = rows.filter { it.status == OtherSourceStatus.Found && it.items.isNotEmpty() }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) {
            itemsIndexed(
                found,
                // Two sources can have one name, so the name alone isn't unique.
                key = { index, row -> "${row.serviceName}:${found.take(index).count { it.serviceName == row.serviceName }}" },
            ) { _, row ->
                val item = row.items.first()
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .animateItem()
                        .width(ComposableUtils.IMAGE_WIDTH),
                ) {
                    M3CoverCard(
                        imageUrl = item.imageUrl,
                        name = item.title,
                        placeHolder = { rememberVectorPainter(Icons.Default.BrokenImage) },
                        onClick = { onOpen(item) },
                    )
                    Text(
                        row.sourceName,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(Modifier.animateContentSize()) {
            rows.forEach { row ->
                ListItem(
                    headlineContent = { Text(row.sourceName) },
                    trailingContent = {
                        Text(
                            when (row.status) {
                                OtherSourceStatus.Searching -> stringResource(Res.string.details_other_source_searching)
                                OtherSourceStatus.Found -> pluralStringResource(
                                    Res.plurals.details_other_source_results,
                                    row.items.size,
                                    row.items.size,
                                )

                                OtherSourceStatus.NoMatch -> stringResource(Res.string.details_other_source_no_match)
                            }
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}
