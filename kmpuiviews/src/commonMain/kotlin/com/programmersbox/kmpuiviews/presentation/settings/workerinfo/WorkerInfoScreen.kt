package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.plus
import com.programmersbox.kmpuiviews.repository.WorkRun
import com.programmersbox.kmpuiviews.repository.WorkRunResult
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSystemDateTimeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.worker_all_work
import otakuworld.kmpuiviews.generated.resources.worker_clear_finished
import otakuworld.kmpuiviews.generated.resources.worker_cleared
import otakuworld.kmpuiviews.generated.resources.worker_collapse_all
import otakuworld.kmpuiviews.generated.resources.worker_details_copied
import otakuworld.kmpuiviews.generated.resources.worker_empty_filter
import otakuworld.kmpuiviews.generated.resources.worker_expand_all
import otakuworld.kmpuiviews.generated.resources.worker_kv_id
import otakuworld.kmpuiviews.generated.resources.worker_kv_last_result
import otakuworld.kmpuiviews.generated.resources.worker_kv_next_run
import otakuworld.kmpuiviews.generated.resources.worker_kv_owner
import otakuworld.kmpuiviews.generated.resources.worker_kv_ran
import otakuworld.kmpuiviews.generated.resources.worker_kv_run_count
import otakuworld.kmpuiviews.generated.resources.worker_kv_schedule
import otakuworld.kmpuiviews.generated.resources.worker_kv_tags
import otakuworld.kmpuiviews.generated.resources.worker_kv_worker
import otakuworld.kmpuiviews.generated.resources.worker_one_time
import otakuworld.kmpuiviews.generated.resources.worker_repeats_daily
import otakuworld.kmpuiviews.generated.resources.worker_repeats_every_hours
import otakuworld.kmpuiviews.generated.resources.worker_result_failed
import otakuworld.kmpuiviews.generated.resources.worker_result_stopped
import otakuworld.kmpuiviews.generated.resources.worker_result_succeeded
import otakuworld.kmpuiviews.generated.resources.worker_run_info
import otakuworld.kmpuiviews.generated.resources.worker_run_now_already
import otakuworld.kmpuiviews.generated.resources.worker_run_now_started
import otakuworld.kmpuiviews.generated.resources.worker_running_now
import otakuworld.kmpuiviews.generated.resources.worker_screen_title
import otakuworld.kmpuiviews.generated.resources.worker_state_running
import otakuworld.kmpuiviews.generated.resources.worker_today
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Same breakpoint as the Exceptions screen. */
private val WORKER_TWO_PANE_WIDTH = 840.dp

/**
 * Rows above the cards. The lists emit exactly these, so a card's index is `headers.size + its index`
 * (no empty-filter row when the card exists).
 */
private sealed interface HeaderRow {
    val key: String

    data class Label(val text: StringResource) : HeaderRow {
        override val key get() = "label-" + text.key
    }

    data object Idle : HeaderRow {
        override val key get() = "idle"
    }

    data class Hero(val model: WorkerInfoModel) : HeaderRow {
        override val key get() = "hero-" + model.id
    }

    data object Timeline : HeaderRow {
        override val key get() = "timeline"
    }

    data object AllWork : HeaderRow {
        override val key get() = "all-work"
    }

    data object Filters : HeaderRow {
        override val key get() = "filters"
    }
}

/** Phone list: "Running now", hero(es) or idle hero, "Today", timeline, "All work" row, chips. */
private fun phoneHeaders(state: WorkerScreenState): List<HeaderRow> = buildList {
    add(HeaderRow.Label(Res.string.worker_running_now))
    if (state.running.isEmpty()) add(HeaderRow.Idle) else state.running.forEach { add(HeaderRow.Hero(it)) }
    add(HeaderRow.Label(Res.string.worker_today))
    add(HeaderRow.Timeline)
    add(HeaderRow.AllWork)
    add(HeaderRow.Filters)
}

/** Two-pane list: "All work" label, chips. */
private val paneHeaders: List<HeaderRow> = listOf(HeaderRow.Label(Res.string.worker_all_work), HeaderRow.Filters)

@OptIn(ExperimentalTime::class)
private fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

@Composable
private fun rememberIdSet(): MutableState<Set<String>> = rememberSaveable(
    saver = listSaver(save = { it.value.toList() }, restore = { mutableStateOf(it.toSet()) })
) { mutableStateOf(emptySet()) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkerInfoScreen(
    viewModel: WorkerInfoViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 1 s clock for countdowns and progress ages; stops while the screen is not started.
    val ticker = remember {
        flow {
            while (true) {
                emit(nowMillis())
                delay(1_000)
            }
        }
    }
    // Components read the clock through this lambda, only where time is shown, so a tick doesn't recompose the screen.
    val nowState = ticker.collectAsStateWithLifecycle(nowMillis())
    val now = remember(nowState) { { nowState.value } }
    val dateFormat = LocalSystemDateTimeFormat.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var expanded by rememberIdSet()
    var heroExpanded by rememberIdSet()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var flashId by remember { mutableStateOf<String?>(null) }
    var scrollTarget by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val paneListState = rememberLazyListState()

    LaunchedEffect(flashId) {
        if (flashId != null) {
            delay(1_000)
            flashId = null
        }
    }

    fun snack(text: suspend () -> String) {
        scope.launch {
            val message = text()
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val onCopy: (WorkerInfoModel) -> Unit = { model ->
        scope.launch {
            clipboard.setText(AnnotatedString(detailsText(model, dateFormat)))
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(getString(Res.string.worker_details_copied))
        }
    }
    val onRunClick: (WorkRun) -> Unit = { run -> snack { runInfoText(run, nowMillis(), dateFormat) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= WORKER_TWO_PANE_WIDTH
        val screenHeight = maxHeight

        val onRunNow: (WorkerInfoModel) -> Unit = { model ->
            val started = viewModel.runNow(model)
            snack {
                getString(
                    if (started) Res.string.worker_run_now_started else Res.string.worker_run_now_already,
                    model.title
                )
            }
            // The new run shows up as a hero at the top of the phone list.
            if (started && !twoPane) scope.launch { listState.animateScrollToItem(0) }
        }

        // Lane tap on queued work: switch to All, wait for the card to be in the list, scroll to it, flash it.
        LaunchedEffect(scrollTarget, twoPane) {
            val target = scrollTarget ?: return@LaunchedEffect
            val ready = withTimeoutOrNull(1_000) {
                snapshotFlow { state }.first { s -> s.filter == WorkerFilter.All && s.items.any { it.id == target } }
            }
            if (ready != null) {
                val index = ready.items.indexOfFirst { it.id == target }
                if (twoPane) {
                    paneListState.animateScrollToItem(paneHeaders.size + index)
                } else {
                    listState.animateScrollToItem(phoneHeaders(ready).size + index)
                }
                flashId = target
            }
            scrollTarget = null
        }

        val onLaneClick: (WorkerInfoModel) -> Unit = { lane ->
            if (lane.state == WorkerState.Running) {
                heroExpanded = heroExpanded + lane.id
                if (!twoPane) scope.launch { listState.animateScrollToItem(0) }
            } else {
                viewModel.setFilter(WorkerFilter.All)
                if (twoPane) selectedId = lane.id else expanded = expanded + lane.id
                scrollTarget = lane.id
            }
        }

        val header: @Composable (HeaderRow, Modifier) -> Unit = { row, modifier ->
            when (row) {
                is HeaderRow.Label -> SectionLabel(stringResource(row.text), modifier)
                HeaderRow.Idle -> IdleHero(nextUp = state.nextUp, nowMillis = now, modifier = modifier)
                is HeaderRow.Hero -> WorkerHero(
                    model = row.model,
                    nowMillis = now,
                    expanded = row.model.id in heroExpanded,
                    onToggleDetails = { heroExpanded = heroExpanded.toggle(row.model.id) },
                    onStop = { viewModel.cancel(row.model.id) },
                    onRunClick = onRunClick,
                    modifier = modifier
                )
                HeaderRow.Timeline -> WorkerTimeline(
                    lanes = state.lanes,
                    nowMillis = now,
                    onLaneClick = onLaneClick,
                    modifier = modifier
                )
                HeaderRow.AllWork -> {
                    val ids = state.items.map { it.id }
                    val allOpen = ids.isNotEmpty() && expanded.containsAll(ids)
                    SectionLabel(text = stringResource(Res.string.worker_all_work), modifier = modifier) {
                        TextButton(
                            onClick = { expanded = if (allOpen) expanded - ids.toSet() else expanded + ids },
                            enabled = ids.isNotEmpty(),
                        ) {
                            Text(stringResource(if (allOpen) Res.string.worker_collapse_all else Res.string.worker_expand_all))
                        }
                    }
                }
                HeaderRow.Filters -> WorkerFilterRow(
                    selected = state.filter,
                    counts = state.counts,
                    onSelect = viewModel::setFilter,
                    modifier = modifier
                )
            }
        }

        OtakuScaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(Res.string.worker_screen_title)) },
                    navigationIcon = { BackButton() },
                    actions = {
                        IconButton(
                            onClick = {
                                viewModel.clearFinished()
                                snack { getString(Res.string.worker_cleared) }
                            }
                        ) {
                            Icon(
                                Icons.Default.CleaningServices,
                                contentDescription = stringResource(Res.string.worker_clear_finished)
                            )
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
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        ) { padding ->
            if (twoPane) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp)
                ) {
                    // Heroes and timeline across the top; scrolls on its own if hero details make it tall.
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .heightIn(max = screenHeight * 0.5f)
                            .verticalScroll(rememberScrollState())
                            .animateContentSize()
                    ) {
                        SectionLabel(stringResource(Res.string.worker_running_now))
                        if (state.running.isEmpty()) {
                            IdleHero(nextUp = state.nextUp, nowMillis = now)
                        } else {
                            state.running.forEach { model ->
                                key(model.id) {
                                    WorkerHero(
                                        model = model,
                                        nowMillis = now,
                                        expanded = model.id in heroExpanded,
                                        onToggleDetails = { heroExpanded = heroExpanded.toggle(model.id) },
                                        onStop = { viewModel.cancel(model.id) },
                                        onRunClick = onRunClick,
                                    )
                                }
                            }
                        }
                        SectionLabel(stringResource(Res.string.worker_today))
                        WorkerTimeline(lanes = state.lanes, nowMillis = now, onLaneClick = onLaneClick)
                    }
                    val selected = state.items.firstOrNull { it.id == selectedId } ?: state.items.firstOrNull()
                    // Keep the saved selection in step with the fallback when the selected work leaves the list.
                    LaunchedEffect(selected?.id) { if (selected != null) selectedId = selected.id }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 12.dp)
                    ) {
                        LazyColumn(
                            state = paneListState,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            items(paneHeaders, key = { it.key }) { row -> header(row, Modifier.animateItem()) }
                            emptyFilterItem(state)
                            items(state.items, key = { it.id }) { model ->
                                val isSelected = model.id == selected?.id
                                val ring by animateColorAsState(
                                    if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    tween(200)
                                )
                                WorkerCard(
                                    model = model,
                                    nowMillis = now,
                                    expanded = false,
                                    flash = flashId == model.id,
                                    onToggle = { selectedId = model.id },
                                    onCancel = { viewModel.cancel(model.id) },
                                    onRunNow = { onRunNow(model) },
                                    onCopy = { onCopy(model) },
                                    onRunClick = onRunClick,
                                    modifier = Modifier
                                        .animateItem()
                                        .border(2.dp, ring, RoundedCornerShape(20.dp))
                                )
                            }
                        }
                        AnimatedContent(
                            targetState = selected,
                            contentKey = { it?.id },
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                            modifier = Modifier
                                .weight(1.1f)
                                .fillMaxHeight()
                        ) { model ->
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 24.dp)
                            ) {
                                if (model != null) {
                                    WorkerCard(
                                        model = model,
                                        nowMillis = now,
                                        expanded = true,
                                        flash = false,
                                        onToggle = {},
                                        showChevron = false,
                                        onCancel = { viewModel.cancel(model.id) },
                                        onRunNow = { onRunNow(model) },
                                        onCopy = { onCopy(model) },
                                        onRunClick = onRunClick,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = padding + PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(phoneHeaders(state), key = { it.key }) { row -> header(row, Modifier.animateItem()) }
                    emptyFilterItem(state)
                    items(state.items, key = { it.id }) { model ->
                        WorkerCard(
                            model = model,
                            nowMillis = now,
                            expanded = model.id in expanded,
                            flash = flashId == model.id,
                            onToggle = { expanded = expanded.toggle(model.id) },
                            onCancel = { viewModel.cancel(model.id) },
                            onRunNow = { onRunNow(model) },
                            onCopy = { onCopy(model) },
                            onRunClick = onRunClick,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

private fun Set<String>.toggle(id: String): Set<String> = if (id in this) this - id else this + id

private fun LazyListScope.emptyFilterItem(state: WorkerScreenState) {
    if (state.items.isEmpty()) {
        item(key = "empty") {
            Text(
                stringResource(Res.string.worker_empty_filter, stringResource(state.filter.label).lowercase()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
            )
        }
    }
}

/** Small uppercase section label ("RUNNING NOW", "TODAY", "ALL WORK") with an optional trailing action. */
@Composable
private fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp)
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        trailing()
    }
}

private suspend fun scheduleTextOf(model: WorkerInfoModel): String {
    val interval = model.repeatIntervalMillis
    return when {
        interval == null || !model.isPeriodic -> getString(Res.string.worker_one_time)
        interval >= 24 * HOUR -> getString(Res.string.worker_repeats_daily)
        else -> getString(Res.string.worker_repeats_every_hours, (interval / HOUR).toInt().coerceAtLeast(1))
    }
}

/** The same key/values the details list shows, one "key: value" per line, under the title and state. */
private suspend fun detailsText(model: WorkerInfoModel, format: DateTimeFormat<LocalDateTime>): String = buildList {
    add(model.title)
    add(model.state.name)
    add("${getString(Res.string.worker_kv_schedule)}: ${scheduleTextOf(model)}")
    if (model.isLive) {
        model.nextRunAtMillis?.let { add("${getString(Res.string.worker_kv_next_run)}: ${formatDateTime(it, format)}") }
    } else {
        model.history.mapNotNull { it.endedAtMillis }.maxOrNull()
            ?.let { add("${getString(Res.string.worker_kv_ran)}: ${formatDateTime(it, format)}") }
    }
    add("${getString(Res.string.worker_kv_worker)}: ${model.workerKey}")
    add("${getString(Res.string.worker_kv_id)}: ${model.id}")
    if (model.tags.isNotEmpty()) add("${getString(Res.string.worker_kv_tags)}: ${model.tags.joinToString(", ")}")
    model.progress.forEach { (k, v) -> add("$k: $v") }
    model.owner?.let { add("${getString(Res.string.worker_kv_owner)}: $it") }
    model.runCount?.let { add("${getString(Res.string.worker_kv_run_count)}: $it") }
    model.lastResultMessage?.let { add("${getString(Res.string.worker_kv_last_result)}: $it") }
}.joinToString("\n")

/** "<weekday time> · <result message> · took <duration>" for a recent-runs bar. */
private suspend fun runInfoText(run: WorkRun, now: Long, format: DateTimeFormat<LocalDateTime>): String {
    val message = when (run.result) {
        WorkRunResult.Succeeded -> getString(Res.string.worker_result_succeeded)
        WorkRunResult.Failed -> run.message ?: getString(Res.string.worker_result_failed)
        WorkRunResult.Stopped -> run.message ?: getString(Res.string.worker_result_stopped)
        null -> getString(Res.string.worker_state_running)
    }
    return getString(
        Res.string.worker_run_info,
        formatWeekdayClock(run.startedAtMillis, format),
        message,
        formatDuration((run.endedAtMillis ?: now) - run.startedAtMillis)
    )
}
