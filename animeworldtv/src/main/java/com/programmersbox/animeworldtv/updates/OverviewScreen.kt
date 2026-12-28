package com.programmersbox.animeworldtv.updates

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.library.ContinuingViewModel
import com.programmersbox.animeworldtv.library.SavedRow
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.titles.updateText
import com.programmersbox.animeworldtv.ui.AiText
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.TitleRead
import com.programmersbox.kmpuiviews.domain.dailyoverview.UpdateItem
import com.programmersbox.kmpuiviews.presentation.dailyoverview.DailyOverviewViewModel
import com.programmersbox.kmpuiviews.presentation.dailyoverview.SummaryState
import com.programmersbox.kmpuiviews.repository.IncognitoNames
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.telemetry.events.OpenedFrom
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// Focus keys. A row's begins with a prefix, so it can't be one of these.
private const val KEEP_GOING = "keepGoing"
private const val BACK = "back"
private const val OPTIONS = "options"

private const val GROW_MILLIS = 450

private fun rowKey(update: UpdateItem) = "update:${update.url}"

private fun episodes(count: Int) = if (count == 1) "1 episode" else "$count episodes"

/** The episodes in the graph. [DailyFacts.readCount] goes up each time the player opens, so it is only for a day without any. */
private val DailyFacts.watchedCount get() = readsByHour.sum().takeIf { it > 0 } ?: readCount

/** False once it was removed from the history, unless it is a favorite. Then its title is only the address of the site. */
private val TitleRead.isKnown get() = source.isNotEmpty()

/** The template's text says "read", and the phone uses it too. */
private val DailyFacts.watchedTitles: String?
    get() {
        val names = titles.filter { it.isKnown }.map { it.title }
        return when (names.size) {
            0 -> null
            1 -> "You watched ${names[0]}."
            2 -> "You watched ${names[0]} and ${names[1]}."
            else -> "You watched ${names[0]}, ${names[1]} and ${names.size - 2} more."
        }
    }

/** Whether anything in here is [incognito]. */
private fun DailyFacts.shows(incognito: IncognitoNames) =
    titles.any { incognito.hides(it.url, it.source) } || updates.any { incognito.hides(it.url, it.source) }

/** What a model wrote. Null while there is nothing, and when it is only the template's text. */
private val SummaryState.written: String?
    get() = when (this) {
        SummaryState.Loading -> null
        is SummaryState.Streaming -> text
        is SummaryState.Done -> text.takeIf { engine != SummaryEngineId.Template }
    }

/** The hours to show: those with episodes and one around them, at least six. */
fun hourRange(readsByHour: List<Int>): IntRange {
    val first = readsByHour.indexOfFirst { it > 0 }
    val last = readsByHour.indexOfLast { it > 0 }
    val start = (first - 1).coerceIn(0, 18)
    return start..(last + 1).coerceIn(start + 5, 23)
}

/** What was watched the day before, and the new episodes since then. */
@Composable
fun OverviewScreen(
    viewModel: DailyOverviewViewModel = koinViewModel(),
    titlesViewModel: TitlesViewModel = koinViewModel(),
    continuingViewModel: ContinuingViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val continuing by continuingViewModel.shows.collectAsState()
    val incognito by continuingViewModel.incognito.collectAsState()
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val navActions = LocalNavActions.current
    val opener = titlesViewModel.opener
    val actions = rememberTitleActions(opener)
    val memory = rememberTvFocusMemory()

    fun card(title: String, url: String, imageUrl: String, source: String, openedFrom: String) = TitleCard(
        key = url,
        title = title,
        description = "",
        url = url,
        imageUrl = imageUrl,
        sourceName = source,
        source = sources.find { it.apiService.serviceName == source }?.apiService,
        openedFrom = openedFrom,
    )

    val covered by rememberUpdatedState(opener.state != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }

    // The facts are from when the page opened
    val isOutdated = remember(state.facts, incognito) { incognito?.let { state.facts?.shows(it) } == true }
    LaunchedEffect(state.facts, incognito) { if (isOutdated) viewModel.regenerate() }

    // Until both are known, OK on Keep going could do the wrong thing
    val facts = state.facts.takeIf { continuing != null && !isOutdated }
    val last = facts?.lastRead?.takeIf { it.isKnown }
    val button = if (last != null) KEEP_GOING else BACK

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            if (facts != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(36.dp - RowGrowth),
                    modifier = Modifier.padding(start = TvSizes.SafeX, top = TvSizes.SafeY, end = TvSizes.SafeX - RowGrowth),
                ) {
                    val goBack = @Composable {
                        TvButton("Go back", { navActions.popBackStack() }, Modifier.focusMemory(memory, BACK))
                    }
                    val options = @Composable {
                        TvButton("Options", { navActions.navigate(OverviewOptionsKey) }, Modifier.focusMemory(memory, OPTIONS), icon = Icons.Default.Settings)
                    }
                    if (facts.watchedCount == 0) {
                        TvMessage("Nothing watched yesterday", text = null, Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                goBack()
                                options()
                            }
                        }
                    } else {
                        Watched(facts, state.summary.written, Modifier.weight(1f)) {
                            if (last == null) goBack() else TvButton(
                                text = "Keep going with ${last.title}",
                                icon = Icons.Default.PlayArrow,
                                primary = true,
                                onClick = {
                                    val card = card(last.title, last.url, last.imageUrl, last.source, OpenedFrom.HISTORY)
                                        .copy(resume = continuing?.get(last.url))
                                    if (card.resume != null) actions.resume(card) else actions.open(card)
                                },
                                modifier = Modifier.weight(1f, fill = false).focusMemory(memory, KEEP_GOING),
                            )
                            options()
                        }
                    }
                    if (facts.updates.isNotEmpty()) {
                        Updates(
                            updates = facts.updates,
                            onClick = {
                                actions.open(card(it.title, it.url, it.imageUrl.orEmpty(), it.source, OpenedFrom.NOTIFICATION))
                            },
                            rowModifier = { Modifier.focusMemory(memory, rowKey(it)) },
                        )
                    }
                }
            }
            RestoreFocus(
                memory = memory,
                keys = remember(facts, button) { if (facts == null) emptyList() else listOf(button, OPTIONS) + facts.updates.map(::rowKey) },
                first = button,
            )
        }
        TitleHost(opener.state, actions)
    }
}

@Composable
private fun Watched(facts: DailyFacts, written: String?, modifier: Modifier, buttons: @Composable RowScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.padding(bottom = TvSizes.SafeY),
    ) {
        Text(
            "Yesterday you watched ${episodes(facts.watchedCount)}",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        // It stays when a model writes more, or the buttons would move
        facts.watchedTitles?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), content = buttons)
        if (written != null) AiText(written)
        if (facts.readsByHour.any { it > 0 }) {
            HourGraph(facts.readsByHour, Modifier.weight(1f, fill = false).heightIn(max = 240.dp).fillMaxSize())
        }
    }
}

/** A bar for each hour of [hourRange]. They grow the first time the page shows. */
@Composable
internal fun HourGraph(readsByHour: List<Int>, modifier: Modifier = Modifier) {
    val hours = hourRange(readsByHour)
    val most = readsByHour.max()
    val hourFormat = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h a")
    fun name(hour: Int) = LocalTime.of(hour, 0).format(hourFormat)

    var grown by rememberSaveable { mutableStateOf(false) }
    val growth = remember { Animatable(if (grown) 1f else 0f) }
    LaunchedEffect(growth) {
        growth.animateTo(1f, tween(GROW_MILLIS, easing = FastOutSlowInEasing))
        grown = true
    }

    val accent = MaterialTheme.colorScheme.tertiary
    val plain = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f)
    val description = hours.filter { readsByHour[it] > 0 }.joinToString { "${episodes(readsByHour[it])} at ${name(it)}" }
    // Room for eight names
    val nameEvery = (hours.count() + 7) / 8

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        hours.forEachIndexed { index, hour ->
            val count = readsByHour[hour]
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                val height = count.toFloat() / most
                if (height < 1f) Spacer(Modifier.weight(1f - height))
                if (count > 0) {
                    HourText("$count")
                    Box(
                        Modifier
                            .weight(height)
                            .fillMaxWidth()
                            .drawBehind {
                                val shown = size.copy(height = size.height * growth.value)
                                drawRoundRect(
                                    color = if (count == most) accent else plain,
                                    topLeft = Offset(0f, size.height - shown.height),
                                    size = shown,
                                    cornerRadius = CornerRadius(4.dp.toPx()),
                                )
                            }
                    )
                }
                HourText(if (index % nameEvery == 0) name(hour) else "")
            }
        }
    }
}

/** May be wider than its bar. */
@Composable
private fun HourText(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    softWrap = false,
    modifier = Modifier.wrapContentWidth(unbounded = true).padding(vertical = 2.dp),
)

@Composable
private fun Updates(updates: List<UpdateItem>, onClick: (UpdateItem) -> Unit, rowModifier: (UpdateItem) -> Modifier) {
    Column(Modifier.width(TvSizes.PanelWidth).fillMaxHeight()) {
        Text(
            "New episodes",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = RowGrowth),
        )
        LazyColumn(
            contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 8.dp, bottom = TvSizes.SafeY),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(updates, key = ::rowKey) { update ->
                SavedRow(
                    title = update.title,
                    detail = updateText(update.title, update.summary),
                    imageUrl = update.imageUrl.orEmpty(),
                    onClick = { onClick(update) },
                    onHold = null,
                    modifier = Modifier.animateItem().then(rowModifier(update)),
                )
            }
        }
    }
}
