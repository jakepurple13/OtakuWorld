package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.plus
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.release_notes_all_apps
import otakuworld.kmpuiviews.generated.resources.release_notes_changes
import otakuworld.kmpuiviews.generated.resources.release_notes_highlights
import otakuworld.kmpuiviews.generated.resources.release_notes_installed
import otakuworld.kmpuiviews.generated.resources.release_notes_load_failed
import otakuworld.kmpuiviews.generated.resources.release_notes_on_develop
import otakuworld.kmpuiviews.generated.resources.release_notes_retry
import otakuworld.kmpuiviews.generated.resources.release_notes_tab_all
import otakuworld.kmpuiviews.generated.resources.release_notes_unreleased

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReleaseNotesDetailScreen(
    version: String,
    viewModel: ReleaseNotesDetailViewModel = koinViewModel { parametersOf(version) },
) {
    val state by viewModel.detail.collectAsStateWithLifecycle()
    val detail = (state as? DetailState.Loaded)?.detail
    var selectedTab by rememberSaveable(version) { mutableIntStateOf(0) }

    OtakuScaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(if (version == "Unreleased") stringResource(Res.string.release_notes_unreleased) else version)
                    },
                    subtitle = {
                        val current = detail
                        if (current != null) {
                            val date = if (current.version.isUnreleased) {
                                stringResource(Res.string.release_notes_on_develop)
                            } else {
                                current.version.date?.releaseDate().orEmpty()
                            }
                            val installed = if (current.isInstalled) stringResource(Res.string.release_notes_installed) else null
                            Text(listOfNotNull(date.ifEmpty { null }, installed).joinToString(" · "))
                        }
                    },
                    navigationIcon = { BackButton() },
                )
                val tabs = detail?.tabs.orEmpty()
                if (tabs.isNotEmpty()) {
                    val selected = selectedTab.coerceIn(0, tabs.lastIndex)
                    PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
                        tabs.forEachIndexed { index, tab ->
                            val label = tab.kind?.labelRes() ?: Res.string.release_notes_tab_all
                            Tab(
                                selected = index == selected,
                                onClick = { selectedTab = index },
                                text = { Text("${stringResource(label)} ${tab.count}") },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        val current = when (val s = state) {
            DetailState.Loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) { CircularProgressIndicator() }
                return@OtakuScaffold
            }

            DetailState.NotFound -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    Text(stringResource(Res.string.release_notes_load_failed))
                    Button(onClick = viewModel::retry) { Text(stringResource(Res.string.release_notes_retry)) }
                }
                return@OtakuScaffold
            }

            is DetailState.Loaded -> s.detail
        }

        val tab = current.tabs.getOrNull(selectedTab.coerceIn(0, current.tabs.lastIndex)) ?: current.tabs.first()
        val shown = current.entries.withIndex().filter { tab.kind == null || it.value.kind == tab.kind }
        // Shared ("All apps") first, then this app's own section.
        val groups = shown.groupBy { it.value.app }.entries.sortedBy { if (it.key == ChangelogApp.Shared) 0 else 1 }
        val codeStyle = SpanStyle(fontFamily = FontFamily.Monospace)

        LazyColumn(
            contentPadding = padding + LocalNavHostPadding.current + PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (tab.kind == null) {
                item(key = "mix") {
                    KindMixBar(
                        counts = current.counts,
                        total = current.entries.size,
                        modifier = Modifier
                            .animateItem()
                            .padding(bottom = 12.dp)
                    )
                }
                items(current.version.notes.withIndex().toList(), key = { "note-${it.index}" }) { (_, note) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null)
                            Text(changelogAnnotatedString(note, codeStyle), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (current.version.highlights.isNotEmpty()) {
                    item(key = "highlights") {
                        HighlightsCard(
                            current = current,
                            modifier = Modifier
                                .animateItem()
                                .padding(bottom = 12.dp)
                        )
                    }
                }
            }
            groups.forEach { (app, entries) ->
                item(key = "header-$app") {
                    SectionHeader(
                        text = if (app == ChangelogApp.Shared) stringResource(Res.string.release_notes_all_apps) else app.name,
                        modifier = Modifier.animateItem()
                    )
                }
                items(entries, key = { "entry-${it.index}" }) { (_, entry) ->
                    ChangelogRow(
                        text = entry.body,
                        kind = entry.kind,
                        platform = entry.platform,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(top = 14.dp, bottom = 2.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

/** Kind mix as one bar; segments grow in each time it is shown. */
@Composable
private fun KindMixBar(counts: Map<ChangeKind, Int>, total: Int, modifier: Modifier = Modifier) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val segments = ChangeKind.entries.mapNotNull { kind -> counts[kind]?.let { kind to it } }
    val counted = segments.sumOf { it.second }.coerceAtLeast(1)
    val colors = segments.map { kindBarColor(it.first) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(track)
            ) {
                val gap = 2.dp.toPx()
                var x = 0f
                segments.forEachIndexed { i, (_, count) ->
                    val width = (size.width * count / counted - gap).coerceAtLeast(0f) * grow.value
                    drawRoundRect(colors[i], Offset(x, 0f), Size(width, size.height), CornerRadius(0f))
                    x += width + gap
                }
            }
            Text(
                pluralStringResource(Res.plurals.release_notes_changes, total, total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HighlightsCard(current: VersionDetail, modifier: Modifier = Modifier) {
    val brush = Brush.linearGradient(
        listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer)
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(brush)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer) {
            Text(
                stringResource(Res.string.release_notes_highlights),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            current.version.highlights.forEach { highlight ->
                ChangelogRow(text = highlight, kind = null, platform = ChangelogPlatform.All)
            }
        }
    }
}
