package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.domain.SearchLanguagesState
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.moods.Glide
import com.programmersbox.kmpuiviews.presentation.components.placeholder.PlaceholderHighlight
import com.programmersbox.kmpuiviews.presentation.components.placeholder.m3placeholder
import com.programmersbox.kmpuiviews.presentation.components.placeholder.shimmer
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchUiState.Results
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import com.programmersbox.kmpuiviews.utils.composables.modifiers.combineClickableWithIndication
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuTitleElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.rememberCoverHandoff
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.kmpuiviews.utils.tabTarget
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.gs_bar_description
import otakuworld.kmpuiviews.generated.resources.gs_best_match
import otakuworld.kmpuiviews.generated.resources.gs_failed_retry
import otakuworld.kmpuiviews.generated.resources.gs_hide_sources
import otakuworld.kmpuiviews.generated.resources.gs_in_favorites
import otakuworld.kmpuiviews.generated.resources.gs_languages
import otakuworld.kmpuiviews.generated.resources.gs_languages_none
import otakuworld.kmpuiviews.generated.resources.gs_more_sources
import otakuworld.kmpuiviews.generated.resources.gs_no_matches
import otakuworld.kmpuiviews.generated.resources.gs_no_matches_on
import otakuworld.kmpuiviews.generated.resources.gs_no_matches_on_more
import otakuworld.kmpuiviews.generated.resources.gs_on_sources
import otakuworld.kmpuiviews.generated.resources.gs_results
import otakuworld.kmpuiviews.generated.resources.gs_results_from_sources
import otakuworld.kmpuiviews.generated.resources.gs_retry_all
import otakuworld.kmpuiviews.generated.resources.gs_retry_source
import otakuworld.kmpuiviews.generated.resources.gs_searching
import otakuworld.kmpuiviews.generated.resources.gs_searching_sources
import otakuworld.kmpuiviews.generated.resources.gs_see_all
import otakuworld.kmpuiviews.generated.resources.gs_show_less
import otakuworld.kmpuiviews.generated.resources.gs_show_sources
import otakuworld.kmpuiviews.generated.resources.gs_source_failed
import otakuworld.kmpuiviews.generated.resources.gs_source_failed_retry
import otakuworld.kmpuiviews.generated.resources.gs_sources_failed
import otakuworld.kmpuiviews.generated.resources.source_search_retry

private const val MAX_SEGMENTS = 20
private const val CARD_BUTTONS = 3

/** With more, one note stands for all of them. */
internal const val MAX_FAILED_NOTES = 3
private const val MAX_NO_MATCH_NAMES = 8

/** More than any window shows at once; the lazy row composes only those that fit. */
private const val PLACEHOLDER_COVERS = 12

private val RowCoverShape = RoundedCornerShape(14.dp)

/** Cover and title together: rounder corners at the bottom would cut into the title. */
private val RowItemShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
private val CardCoverShape = RoundedCornerShape(18.dp)
private val CardShape = RoundedCornerShape(28.dp)
private val CardPadding = 14.dp

/** The search languages are only worth showing when an extension offers more than one. */
internal val SearchLanguagesState?.canChange: Boolean get() = this != null && groups.isNotEmpty()

@Composable
internal fun SearchStatusBar(
    state: Results,
    languages: SearchLanguagesState?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onLanguages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = state.sources.size
    val withResults = state.sources.count { it.outcome is SourceOutcome.Found }
    val searching = state.sources.count { it.outcome == SourceOutcome.Searching }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 8.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(
                    onClickLabel = stringResource(if (expanded) Res.string.gs_hide_sources else Res.string.gs_show_sources),
                    onClick = onToggle,
                )
                .heightIn(min = 48.dp)
        ) {
            Text(
                when {
                    state.finished -> pluralStringResource(
                        Res.plurals.gs_results_from_sources,
                        withResults,
                        pluralStringResource(Res.plurals.gs_results, state.resultCount, state.resultCount),
                        withResults,
                    )

                    total == 0 -> stringResource(Res.string.gs_searching)
                    else -> pluralStringResource(Res.plurals.gs_searching_sources, total, total - searching, total)
                },
                style = MaterialTheme.typography.titleSmall,
            )
            OutcomeBar(state.sources)
        }
        LanguageChip(languages, onLanguages, Modifier.widthIn(max = 140.dp))
    }
}

/** One segment per source, or one bar with proportional parts when there are too many to tell apart. */
@Composable
private fun OutcomeBar(sources: List<SourceSearch>) {
    val found = sources.count { it.outcome is SourceOutcome.Found }
    val empty = sources.count { it.outcome == SourceOutcome.NoMatches }
    val failed = sources.count { it.outcome == SourceOutcome.Failed }
    val description = stringResource(Res.string.gs_bar_description, found, empty, failed, sources.size - found - empty - failed)
    val colors = MaterialTheme.colorScheme
    val bar = Modifier
        .fillMaxWidth()
        .height(6.dp)
        .semantics { contentDescription = description }

    if (sources.size in 1..MAX_SEGMENTS) {
        // Sources still searching pulse, unless animations are off
        val pulse = if (found + empty + failed < sources.size && !rememberReducedMotion()) {
            rememberInfiniteTransition().animateFloat(1f, .35f, infiniteRepeatable(tween(1100), RepeatMode.Reverse))
        } else {
            null
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = bar.testTag("gs_segments")) {
            sources.forEach { source ->
                key(source.key) {
                    val color by animateColorAsState(
                        when (source.outcome) {
                            is SourceOutcome.Found -> colors.primary
                            SourceOutcome.NoMatches -> colors.outline
                            SourceOutcome.Failed -> colors.error
                            SourceOutcome.Searching -> colors.surfaceContainerHighest
                        }
                    )
                    val isSearching = source.outcome == SourceOutcome.Searching
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (isSearching) pulse?.value ?: 1f else 1f }
                            .clip(CircleShape)
                            .drawBehind { drawRect(color) }
                    )
                }
            }
        }
    } else {
        val total = sources.size.coerceAtLeast(1).toFloat()
        val parts = listOf(
            colors.primary to animateFloatAsState(found / total),
            colors.outline to animateFloatAsState(empty / total),
            colors.error to animateFloatAsState(failed / total),
        )
        Box(
            bar
                .testTag("gs_bar")
                .clip(CircleShape)
                .background(colors.surfaceContainerHighest)
                .drawBehind {
                    var start = 0f
                    parts.forEach { (color, fraction) ->
                        val width = fraction.value * size.width
                        val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - width
                        drawRect(color, Offset(x, 0f), Size(width, size.height))
                        start += width
                    }
                }
        )
    }
}

/** Nothing when [languages] offers no choice. */
@Composable
internal fun LanguageChip(languages: SearchLanguagesState?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (languages == null || !languages.canChange) return
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                languages.defaults.sorted().joinToString().ifEmpty { stringResource(Res.string.gs_languages_none) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                Icons.Default.Language,
                stringResource(Res.string.gs_languages),
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
        },
        colors = AssistChipDefaults.assistChipColors(leadingIconContentColor = MaterialTheme.colorScheme.onSurface),
        modifier = modifier,
    )
}

/** Every source with its outcome, opened from [SearchStatusBar]. */
@Composable
internal fun SourceOutcomeList(
    sources: List<SourceSearch>,
    onRetry: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            sources.forEach { source ->
                key(source.key) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 36.dp)
                            .padding(horizontal = 16.dp)
                            .semantics(mergeDescendants = true) {}
                    ) {
                        SourceName(source, MaterialTheme.typography.bodyMedium, Modifier.weight(1f))
                        when (val outcome = source.outcome) {
                            is SourceOutcome.Found -> OutcomeText(
                                pluralStringResource(Res.plurals.gs_results, outcome.items.size, outcome.items.size)
                            )

                            SourceOutcome.NoMatches -> OutcomeText(stringResource(Res.string.gs_no_matches))
                            SourceOutcome.Searching -> OutcomeText(stringResource(Res.string.gs_searching))
                            SourceOutcome.Failed -> RetryButton(
                                text = stringResource(Res.string.gs_failed_retry),
                                description = stringResource(Res.string.gs_source_failed_retry, source.label(sources).text),
                                onClick = { onRetry(setOf(source.key)) },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(start = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutcomeText(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun RetryButton(
    text: String,
    description: String,
    onClick: () -> Unit,
    colors: ButtonColors,
    contentPadding: PaddingValues,
) {
    TextButton(
        onClick = onClick,
        colors = colors,
        contentPadding = contentPadding,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
    ) { Text(text, fontWeight = FontWeight.Bold) }
}

/** What to call a source where no [LanguageBadge] tells its languages apart. */
internal data class SourceLabel(val name: String, val language: String? = null) {
    val text: String get() = if (language == null) name else "$name ($language)"
}

/** Has the language only when another of the [searched] sources has the same name. */
internal fun SourceSearch.label(searched: List<SourceSearch>) = label(searched.titleCounts())

/** The same with the [titleCounts] made once, for labels of many sources. */
private fun SourceSearch.label(titleCounts: Map<String, Int>) = SourceLabel(
    name = title,
    language = source.apiService.language?.takeIf { titleCounts.getOrElse(title) { 0 } > 1 },
)

private fun List<SourceSearch>.titleCounts() = groupingBy { it.title }.eachCount()

/** Everything [BestMatchCard] shows, and no more, since it is compared for every answer. [labels] are in the order of the copies. */
@Immutable
internal data class CardContent(val card: BestMatch, val labels: List<SourceLabel>, val generation: Int)

internal fun Results.cardContent(): CardContent? = card?.let { card ->
    val sourceByCopy = sources.mapNotNull { source ->
        (source.outcome as? SourceOutcome.Found)?.byTitle?.get(card.key)?.let { it to source }
    }
    val titleCounts = sources.titleCounts()
    CardContent(
        card = card,
        labels = card.copies.map { copy -> sourceByCopy.first { it.first === copy }.second.label(titleCounts) },
        generation = generation,
    )
}

/** The name and language badge. */
@Composable
private fun SourceName(source: SourceSearch, style: TextStyle, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Text(
            source.title,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        source.source.apiService.language?.let { LanguageBadge(it) }
    }
}

/** Tells copies of one title apart; only their source and url differ. Text so it can be saved. */
private val KmpItemModel.copyId: String get() = "${source.serviceName}|$url"

/**
 * The best match with a button per source. The cover art is always the first copy's, but the cover and title
 * take the shared element of the copy last opened, so they fly to and from any source's Details.
 */
@Composable
internal fun BestMatchCard(
    content: CardContent,
    favoriteUrls: Set<String>,
    onOpen: (KmpItemModel) -> Unit,
    onLongPress: (KmpItemModel) -> Unit,
    modifier: Modifier = Modifier,
    coverWidth: Dp = 122.dp,
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = CardShape,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp)
    ) {
        AnimatedContent(
            targetState = content,
            contentKey = { it.card.key },
            transitionSpec = { fadeIn() togetherWith fadeOut() using null },
            // Inside the surface, so its rounded corners follow the size
            modifier = Modifier.animateContentSize(),
        ) { shown ->
            BestMatchContent(shown, favoriteUrls, onOpen, onLongPress, coverWidth)
        }
    }
}

/** [coverHandoff] is for the first copy, whose art the cover shows. */
@Composable
internal fun BestMatchContent(
    content: CardContent,
    favoriteUrls: Set<String>,
    onOpen: (KmpItemModel) -> Unit,
    onLongPress: (KmpItemModel) -> Unit,
    coverWidth: Dp,
    coverHandoff: CoverHandoff = rememberCoverHandoff(content.card.copies.first().sharedItemKey()),
) {
    val card = content.card
    val first = card.copies.first()
    // Saved so both survive a visit to Details
    // Holds the title it was opened for: a restored value may come from an earlier search's card
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val expanded = expandedKey == card.key
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = card.copies.firstOrNull { it.copyId == selectedId } ?: first

    val scope = rememberCoroutineScope()
    fun open(item: KmpItemModel) {
        selectedId = item.copyId
        scope.launch {
            // The cover needs a frame with the new shared element before Details looks for it
            withFrameNanos {}
            if (item.copyId == first.copyId) coverHandoff.handOff()
            onOpen(item)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(CardPadding)
    ) {
        ImageLoaderChoice(
            imageUrl = first.imageUrl,
            name = card.title,
            placeHolder = { rememberVectorPainter(Icons.Default.BrokenImage) },
            contentScale = ContentScale.Crop,
            onImageSet = coverHandoff.onImageSet,
            modifier = Modifier
                .width(coverWidth)
                .aspectRatio(2f / 3f)
                .tabTarget(onOpen = { open(first) }, onMore = { onLongPress(first) }, item = first.sharedItemKey())
                .customSharedElement(OtakuImageElement(selected.sharedItemKey()))
                .clip(CardCoverShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .combineClickableWithIndication(onLongPress = { onLongPress(first) }, onClick = { open(first) })
        )
        Column(
            Modifier
                .weight(1f)
                .heightIn(min = coverWidth * 1.5f)
        ) {
            Text(stringResource(Res.string.gs_best_match), style = MaterialTheme.typography.bodyMedium)
            Text(
                card.title,
                style = MaterialTheme.typography.titleLarge.copy(lineHeight = 26.sp),
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 2.dp, bottom = 4.dp)
                    .customSharedElement(OtakuTitleElement(selected.sharedItemKey()))
            )
            Text(
                pluralStringResource(Res.plurals.gs_on_sources, card.copies.size, card.copies.size),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            LookaheadScope {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val copies = if (expanded) card.copies else card.copies.take(CARD_BUTTONS)
                    copies.forEachIndexed { index, copy ->
                        key(copy.copyId) {
                            Glide {
                                val label = content.labels[index]
                                CardButton(
                                    text = label.name,
                                    language = label.language,
                                    onClick = { open(copy) },
                                    primary = index == 0,
                                    favorite = copy.url in favoriteUrls,
                                    modifier = Modifier.tabTarget(onOpen = { open(copy) }, item = copy.sharedItemKey())
                                )
                            }
                        }
                    }
                    val hidden = card.copies.size - CARD_BUTTONS
                    if (hidden > 0) {
                        key("more") {
                            Glide {
                                CardButton(
                                    text = if (expanded) {
                                        stringResource(Res.string.gs_show_less)
                                    } else {
                                        pluralStringResource(Res.plurals.gs_more_sources, hidden, hidden)
                                    },
                                    onClick = { expandedKey = if (expanded) null else card.key },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    language: String? = null,
    primary: Boolean = false,
    favorite: Boolean = false,
) {
    // The surface keeps a 48 dp touch target around the 40 dp button
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .heightIn(min = 40.dp)
                .padding(horizontal = 12.dp)
        ) {
            if (favorite) {
                Icon(Icons.Default.Favorite, stringResource(Res.string.gs_in_favorites), modifier = Modifier.size(15.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            // Separate, so cutting off a long name leaves it visible
            if (language != null) Text("($language)", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** One source's results. The header opens all of them. */
@Composable
internal fun SourceRow(
    row: ResultRow,
    favoriteUrls: Set<String>,
    onSeeAll: () -> Unit,
    onOpen: (KmpItemModel) -> Unit,
    onLongPress: (KmpItemModel) -> Unit,
    modifier: Modifier = Modifier,
    coverWidth: Dp = 104.dp,
) {
    val countDescription = pluralStringResource(Res.plurals.gs_results, row.total, row.total)
    Column(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(Res.string.gs_see_all), onClick = onSeeAll)
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 10.dp)
        ) {
            SourceName(row.source, MaterialTheme.typography.titleMedium, Modifier.weight(1f))
            Text(
                row.total.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .semantics { contentDescription = countDescription }
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(bottom = 4.dp),
        ) {
            items(row.covers, key = { it.url }, contentType = { "cover" }) { item ->
                ResultCover(
                    item = item,
                    favorite = item.url in favoriteUrls,
                    onClick = { onOpen(item) },
                    onLongPress = { onLongPress(item) },
                    modifier = Modifier.animateItem().width(coverWidth),
                )
            }
        }
    }
}

@Composable
private fun ResultCover(
    item: KmpItemModel,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sharedItemKey = item.sharedItemKey()
    val coverHandoff = rememberCoverHandoff(sharedItemKey)
    val open = {
        coverHandoff.handOff()
        onClick()
    }
    Column(
        modifier
            .tabTarget(onOpen = open, onMore = onLongPress, item = sharedItemKey)
            .clip(RowItemShape)
            .combineClickableWithIndication(onLongPress = { onLongPress() }, onClick = open)
    ) {
        Box {
            ImageLoaderChoice(
                imageUrl = item.imageUrl,
                name = item.title,
                placeHolder = { rememberVectorPainter(Icons.Default.BrokenImage) },
                contentScale = ContentScale.Crop,
                onImageSet = coverHandoff.onImageSet,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .customSharedElement(OtakuImageElement(sharedItemKey))
                    .clip(RowCoverShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    // The title below says the same
                    .clearAndSetSemantics {}
            )
            if (favorite) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(26.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        stringResource(Res.string.gs_in_favorites),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Text(
            item.title,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 6.dp)
                .customSharedElement(OtakuTitleElement(sharedItemKey))
        )
    }
}

/** Holds the place of [BestMatchCard], at the size it has with a short title. */
@Composable
internal fun BestMatchPlaceholder(modifier: Modifier = Modifier, coverWidth: Dp = 122.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp)
            .height(coverWidth * 1.5f + CardPadding * 2)
            .searchShimmer(CardShape)
    )
}

/** Holds the place of a [SourceRow]. [source] is null while it is not known which sources will be searched. */
@Composable
internal fun SourceRowPlaceholder(source: SourceSearch?, modifier: Modifier = Modifier, coverWidth: Dp = 104.dp) {
    Column(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp)
        ) {
            if (source != null) {
                SourceName(
                    source,
                    MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                )
            } else {
                Box(Modifier.size(width = 96.dp, height = 16.dp).searchShimmer(CircleShape))
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            userScrollEnabled = false,
            modifier = Modifier.padding(bottom = 4.dp).clearAndSetSemantics {},
        ) {
            items(PLACEHOLDER_COVERS) {
                Box(Modifier.animateItem().width(coverWidth).aspectRatio(2f / 3f).searchShimmer(RowCoverShape))
            }
        }
    }
}

@Composable
private fun Modifier.searchShimmer(shape: Shape): Modifier = m3placeholder(
    visible = true,
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = shape,
    highlight = if (rememberReducedMotion()) {
        null
    } else {
        PlaceholderHighlight.shimmer(highlightColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    },
)

/**
 * A note with Retry for each of the failed [sources], or one for all of them when there are more than three.
 * [searched] is every source of the search, to tell those with the same name apart.
 */
@Composable
internal fun FailedNote(
    sources: List<SourceSearch>,
    searched: List<SourceSearch>,
    onRetry: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
    Column(modifier.fillMaxWidth()) {
        if (sources.size > MAX_FAILED_NOTES) {
            ErrorNote(pluralStringResource(Res.plurals.gs_sources_failed, sources.size, sources.size)) {
                TextButton(onClick = { onRetry(sources.map { it.key }.toSet()) }, colors = colors) {
                    Text(stringResource(Res.string.gs_retry_all), fontWeight = FontWeight.Bold)
                }
            }
        } else {
            sources.forEach { source ->
                key(source.key) {
                    val name = source.label(searched).text
                    ErrorNote(stringResource(Res.string.gs_source_failed, name)) {
                        RetryButton(
                            text = stringResource(Res.string.source_search_retry),
                            description = stringResource(Res.string.gs_retry_source, name),
                            onClick = { onRetry(setOf(source.key)) },
                            colors = colors,
                            contentPadding = ButtonDefaults.TextButtonContentPadding,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorNote(text: String, action: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Icon(Icons.Default.Error, null)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            action()
        }
    }
}

/** Names the [sources] that had no matches. [searched] is as in [FailedNote]. */
@Composable
internal fun NoMatchesNote(sources: List<SourceSearch>, searched: List<SourceSearch>, modifier: Modifier = Modifier) {
    val names = sources.take(MAX_NO_MATCH_NAMES).joinToString { it.label(searched).text }
    val more = sources.size - MAX_NO_MATCH_NAMES
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp)
    ) {
        Text(
            if (more > 0) {
                pluralStringResource(Res.plurals.gs_no_matches_on_more, more, names, more)
            } else {
                stringResource(Res.string.gs_no_matches_on, names)
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}
