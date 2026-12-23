package com.programmersbox.kmpuiviews.presentation.notifications

import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiTask
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.AutomaticAi
import com.programmersbox.kmpuiviews.domain.aitext.UpdateLine
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Finished update summaries, kept in memory for the app session, keyed by [checkKey]. */
class UpdateSummaryCache {
    /** A summary and the notification lines it covered. */
    data class Entry(val lines: Set<String>, val done: AiTextState.Done)

    private val entries = MutableStateFlow<Map<Long, Entry>>(emptyMap())

    operator fun get(check: Long): Entry? = entries.value[check]

    operator fun set(check: Long, entry: Entry) {
        entries.update { it + (check to entry) }
    }
}

/** A check and its "retry failed" run share `finishedAt`, so the retry time keys the newer summary. */
internal fun UpdateCheckReport.checkKey(): Long = retriedAt ?: finishedAt

/**
 * The AI summary atop Notifications. It covers the notifications from the latest update check, needs
 * at least [MIN_UPDATES] of them, and starts on its own. A summary is kept per check and redone only
 * when a notification it didn't cover shows up (the update worker writes rows one at a time after
 * saving the report). Removals never redo it.
 *
 * Not thread-safe: [scope] must be single-threaded, e.g. viewModelScope on Main.
 */
@OptIn(FlowPreview::class)
class UpdateSummaries(
    private val aiText: AiText,
    store: UpdateCheckReportStore,
    private val cache: UpdateSummaryCache,
    items: Flow<List<NotificationItem>>,
    private val scope: CoroutineScope,
    private val unit: UpdateUnit,
) {
    private sealed interface Mode {
        data object Hidden : Mode

        /** Only a tap is missing, because a model closed the app. */
        data object Paused : Mode
        data class Cached(val done: AiTextState.Done) : Mode
        data object Live : Mode
    }

    private data class Run(val check: Long, val lines: List<UpdateLine>)

    private val task = AiTask(aiText, scope)
    private val mode = MutableStateFlow<Mode>(Mode.Hidden)
    private var run: Run? = null
    private var runJob: Job? = null

    private val _state = MutableStateFlow<AiTextState?>(null)

    /** Null when the card is hidden; otherwise Loading, Streaming, Done or Error. */
    val state: StateFlow<AiTextState?> = _state.asStateFlow()

    /** The screen reads [state] only while it is in front. */
    private val visible = _state.subscriptionCount.map { it > 0 }

    /** True when a summary would be here, but AI waits for the user after a crash. [turnOn] ends it. */
    val paused: StateFlow<Boolean> = mode.map { it == Mode.Paused }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            combine(mode, task.state) { mode, live ->
                when (mode) {
                    Mode.Hidden, Mode.Paused -> null
                    is Mode.Cached -> mode.done
                    Mode.Live -> live
                }
            }.collect { _state.value = it }
        }
        scope.launch {
            combine(
                // Lets the worker's burst of row writes settle before deciding
                items.debounce(ITEMS_SETTLE_MILLIS),
                store.report,
                aiText.automatic(AiFeature.UpdateSummary, visible),
            ) { items, report, ai -> Triple(items, report, ai) }
                .collect { (items, report, ai) -> update(items, report, ai) }
        }
    }

    private fun update(items: List<NotificationItem>, report: UpdateCheckReport?, ai: AutomaticAi) {
        if (report == null || ai == AutomaticAi.Off) return hide()
        val lines = items
            .filter { it.createdAt >= report.startedAt }
            .sortedByDescending { it.createdAt }
            .map { UpdateLine(it.notiTitle, it.summaryText, unit) }
        val texts = lines.map { it.text }
        if (lines.size < MIN_UPDATES) return hide()
        if (ai == AutomaticAi.WaitsForTap) return hide(Mode.Paused)

        val check = report.checkKey()
        val covered = { known: Collection<String> -> known.containsAll(texts) }
        cache[check]?.takeIf { covered(it.lines) }?.let {
            stopRun()
            mode.value = Mode.Cached(it.done)
            return
        }
        mode.value = Mode.Live
        val current = run
        if (current != null && current.check == check && covered(current.lines.map { it.text })) return
        startRun(Run(check, lines))
    }

    private fun hide(instead: Mode = Mode.Hidden) {
        // Also stops a running generation: it holds the shared AI lock and may be loading a model
        stopRun()
        mode.value = instead
    }

    private fun startRun(next: Run) {
        stopRun()
        run = next
        // Its own job, so a new emission can't cancel it halfway through starting
        runJob = scope.launch {
            if (!task.start(AiFeature.UpdateSummary, next.lines)) {
                task.fail("No on-device AI engine is ready")
                return@launch
            }
            val result = task.state.first { it is AiTextState.Done || it is AiTextState.Error }
            if (result is AiTextState.Done) cache[next.check] = UpdateSummaryCache.Entry(next.lines.map { it.text }.toSet(), result)
        }
    }

    private fun stopRun() {
        runJob?.cancel()
        runJob = null
        run = null
        task.reset()
    }

    /** The user turned AI on again after a crash. */
    fun turnOn() {
        scope.launch { aiText.userStarted() }
    }

    /** Runs the current summary again after an error. */
    fun retry() {
        val last = run ?: return
        startRun(last)
    }

    private companion object {
        const val MIN_UPDATES = 2
        const val ITEMS_SETTLE_MILLIS = 400L
    }
}
