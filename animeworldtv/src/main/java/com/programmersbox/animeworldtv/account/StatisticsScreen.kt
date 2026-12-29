package com.programmersbox.animeworldtv.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoCount
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoViewModel
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.ceil

/** What was watched, in numbers. */
@Serializable
data object StatisticsKey : NavKey

/** As many as fit between the menu and the edge. */
private const val WEEKS = 32
private const val LEVELS = 4
private val Cell = 20.dp
private val Step = 24.dp
private val MonthsHeight = 22.dp

@Composable
fun StatisticsScreen(viewModel: AccountInfoViewModel = koinViewModel()) {
    val navActions = LocalNavActions.current
    StatisticsContent(viewModel.accountInfo, onBack = { navActions.popBackStack() })
}

/** @param info [AccountInfoCount.Empty] itself until it is known */
@Composable
internal fun StatisticsContent(info: AccountInfoCount, onBack: () -> Unit) {
    val memory = rememberTvFocusMemory()
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = TvSizes.SafeY, bottom = TvSizes.SafeY),
    ) {
        Text("Statistics", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (info !== AccountInfoCount.Empty) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("${info.localFavorites}", if (info.localFavorites == 1) "Favorite" else "Favorites")
                Tile("${info.chapters}", if (info.chapters == 1) "Episode watched" else "Episodes watched")
                if (info.timeSpentDoing != "0s") Tile(info.timeSpentDoing, "Time watched")
                if (info.dailyAverage > 0) Tile("${info.dailyAverage}", "On a usual day")
            }
            if (info.heatMaps.isEmpty()) {
                Text(
                    "Watch an episode, and this page shows on which days you watched.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HeatMap(remember(info.heatMaps) { info.heatMaps.associate { LocalDate.ofEpochDay(it.date.toEpochDays()) to it.data } })
                info.topHeatMap?.let {
                    Text("Most on one day: ${episodes(it.count)}, on ${it.time}", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        TvButton("Go back", onClick = onBack, modifier = Modifier.focusMemory(memory, "back"))
    }
    RestoreFocus(memory, listOf("back"), "back")
}

@Composable
private fun RowScope.Tile(value: String, label: String) = Column(
    Modifier
        .weight(1f)
        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
        .semantics(mergeDescendants = true) {}
        .padding(horizontal = 16.dp, vertical = 12.dp),
) {
    Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

private fun episodes(count: Int) = if (count == 1) "1 episode" else "$count episodes"

/** @param level 0 for none, up to [LEVELS] */
internal data class HeatDay(val week: Int, val row: Int, val level: Int)

/**
 * @param months the week that each one starts in, and its name
 * @param description what is drawn, for screen readers
 */
internal class HeatGrid(val days: List<HeatDay>, val months: List<Pair<Int, String>>, val firstDay: DayOfWeek, val description: String)

/** The latest [weeks] of [counts], up to its last day. */
internal fun heatGrid(counts: Map<LocalDate, Int>, weeks: Int, locale: Locale): HeatGrid {
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val last = counts.keys.max()
    val start = last.with(TemporalAdjusters.previousOrSame(firstDay)).minusWeeks(weeks - 1L)
    val dates = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= last }.toList()
    val most = dates.maxOf { counts[it] ?: 0 }.coerceAtLeast(1)
    val days = dates.mapIndexed { index, date ->
        HeatDay(index / 7, index % 7, ceil((counts[date] ?: 0) * LEVELS / most.toDouble()).toInt())
    }
    val months = dates.withIndex().filter { it.value.dayOfMonth == 1 }
        .map { (index, date) -> index / 7 to date.month.getDisplayName(TextStyle.SHORT, locale) }
    val description = dates.groupBy { it.withDayOfMonth(1) }.mapNotNull { (month, days) ->
        val watched = days.mapNotNull { counts[it] }.filter { it > 0 }
        if (watched.isEmpty()) return@mapNotNull null
        val name = month.month.getDisplayName(TextStyle.FULL, locale)
        "$name: ${episodes(watched.sum())} on ${if (watched.size == 1) "1 day" else "${watched.size} days"}"
    }
    return HeatGrid(
        days, months, firstDay,
        "Episodes for each day. " + if (description.isEmpty()) "None in the last $weeks weeks." else description.joinToString(". ", postfix = "."),
    )
}

@Composable
private fun HeatMap(counts: Map<LocalDate, Int>) {
    val locale = Locale.getDefault()
    val grid = remember(counts, locale) { heatGrid(counts, WEEKS, locale) }
    val measurer = rememberTextMeasurer()
    // The surfaces can be as black as the page
    val none = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f).compositeOver(MaterialTheme.colorScheme.background)
    val most = MaterialTheme.colorScheme.primary
    val style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val names = remember(grid, measurer, style) {
        List(7) { row ->
            // Every other one, which is enough to find the rest
            if (row % 2 == 0) null
            else measurer.measure(grid.firstDay.plus(row.toLong()).getDisplayName(TextStyle.SHORT, locale), style)
        }
    }
    val months = remember(grid, measurer, style) { grid.months.map { (week, name) -> week to measurer.measure(name, style) } }
    Canvas(
        Modifier
            .size(width = NamesWidth + Step * WEEKS, height = MonthsHeight + Step * 7)
            .semantics { contentDescription = grid.description }
    ) {
        val step = Step.toPx()
        val left = NamesWidth.toPx()
        val top = MonthsHeight.toPx()
        val cell = Size(Cell.toPx(), Cell.toPx())
        months.forEach { (week, name) ->
            // The name of a month that has just begun would leave the page
            if (left + week * step + name.size.width <= size.width) drawText(name, topLeft = Offset(left + week * step, 0f))
        }
        names.forEachIndexed { row, name ->
            if (name != null) drawText(name, topLeft = Offset(0f, top + row * step + (cell.height - name.size.height) / 2))
        }
        grid.days.forEach {
            drawRoundRect(
                // The first level has to stand out from none
                color = if (it.level == 0) none else lerp(none, most, 0.25f + 0.75f * it.level / LEVELS),
                topLeft = Offset(left + it.week * step, top + it.row * step),
                size = cell,
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }
    }
}

private val NamesWidth = 48.dp
