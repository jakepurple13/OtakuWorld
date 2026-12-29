package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.OtakuPullToRefreshBox
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.RegisterPageRefresh
import com.programmersbox.kmpuiviews.presentation.components.plus
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.release_notes
import otakuworld.kmpuiviews.generated.resources.release_notes_changes
import otakuworld.kmpuiviews.generated.resources.release_notes_checked_days
import otakuworld.kmpuiviews.generated.resources.release_notes_checked_hours
import otakuworld.kmpuiviews.generated.resources.release_notes_checked_just_now
import otakuworld.kmpuiviews.generated.resources.release_notes_checked_minutes
import otakuworld.kmpuiviews.generated.resources.release_notes_checking
import otakuworld.kmpuiviews.generated.resources.release_notes_footer
import otakuworld.kmpuiviews.generated.resources.release_notes_installed
import otakuworld.kmpuiviews.generated.resources.release_notes_load_failed
import otakuworld.kmpuiviews.generated.resources.release_notes_never_checked
import otakuworld.kmpuiviews.generated.resources.release_notes_refresh
import otakuworld.kmpuiviews.generated.resources.release_notes_refresh_failed
import otakuworld.kmpuiviews.generated.resources.release_notes_retry
import otakuworld.kmpuiviews.generated.resources.release_notes_unreleased
import otakuworld.kmpuiviews.generated.resources.release_notes_unreleased_subtitle

private val releaseDateFormat = LocalDate.Format {
    monthName(MonthNames.ENGLISH_ABBREVIATED)
    char(' ')
    day(padding = Padding.NONE)
    chars(", ")
    year()
}

/** "Dec 15, 2026". */
internal fun LocalDate.releaseDate(): String = format(releaseDateFormat)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReleaseNotesScreen(
    onVersionClick: (String) -> Unit,
    viewModel: ReleaseNotesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    RegisterPageRefresh(state.isRefreshing, viewModel::refresh)

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                ReleaseNotesMessage.RefreshFailed ->
                    snackbarHostState.showSnackbar(getString(Res.string.release_notes_refresh_failed))
            }
        }
    }

    OtakuScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.release_notes)) },
                subtitle = { Text(checkedText(state.checked)) },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(
                        onClick = viewModel::refresh,
                        enabled = !state.isRefreshing,
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(Res.string.release_notes_refresh))
                    }
                }
            )
        },
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.padding(bottom = LocalNavHostPadding.current.calculateBottomPadding())
            )
        },
    ) { padding ->
        when {
            state.cards.isEmpty() && (state.isFirstLoad || state.isRefreshing) -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) { CircularProgressIndicator() }

            state.cards.isEmpty() && state.loadFailed -> Column(
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Text(stringResource(Res.string.release_notes_load_failed))
                Button(onClick = viewModel::refresh) { Text(stringResource(Res.string.release_notes_retry)) }
            }

            else -> OtakuPullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                paddingValues = padding,
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = padding + LocalNavHostPadding.current + PaddingValues(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.cards, key = { it.name }) { card ->
                        VersionCardItem(
                            card = card,
                            onClick = { onVersionClick(card.name) },
                            modifier = Modifier.animateItem()
                        )
                    }
                    item(key = "footer") {
                        Text(
                            stringResource(Res.string.release_notes_footer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun checkedText(checked: CheckedLabel): String = when (checked) {
    CheckedLabel.Checking -> stringResource(Res.string.release_notes_checking)
    CheckedLabel.Never -> stringResource(Res.string.release_notes_never_checked)
    CheckedLabel.JustNow -> stringResource(Res.string.release_notes_checked_just_now)
    is CheckedLabel.Minutes -> stringResource(Res.string.release_notes_checked_minutes, checked.n)
    is CheckedLabel.Hours -> stringResource(Res.string.release_notes_checked_hours, checked.n)
    is CheckedLabel.Days -> pluralStringResource(Res.plurals.release_notes_checked_days, checked.n, checked.n)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VersionCardItem(
    card: VersionCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (card.isUnreleased) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (card.isUnreleased) {
                        Icon(Icons.Default.Code, contentDescription = null)
                    } else {
                        Text(
                            card.name.split('.').take(2).joinToString("."),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (card.isUnreleased) stringResource(Res.string.release_notes_unreleased) else card.name,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (card.isInstalled) {
                        ChangeTag(
                            stringResource(Res.string.release_notes_installed),
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.onTertiary,
                        )
                    }
                }
                val subtitle = if (card.isUnreleased) {
                    stringResource(Res.string.release_notes_unreleased_subtitle)
                } else {
                    card.date?.releaseDate().orEmpty()
                }
                Text(
                    listOf(subtitle, pluralStringResource(Res.plurals.release_notes_changes, card.total, card.total))
                        .filter { it.isNotEmpty() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (card.counts.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        ChangeKind.entries.forEach { kind ->
                            val count = card.counts[kind] ?: return@forEach
                            val label = kind.labelRes() ?: return@forEach
                            val (container, content) = kindColors(kind)
                            ChangeTag("$count ${stringResource(label).lowercase()}", container, content)
                        }
                    }
                }
            }
        }
    }
}
