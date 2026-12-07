package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.WorkRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

enum class WorkerFilter { All, Scheduled, Waiting, Done, Failed }

data class WorkerScreenState(
    val running: List<WorkerInfoModel> = emptyList(),
    /** Filtered list, never contains Running workers. */
    val items: List<WorkerInfoModel> = emptyList(),
    /** Running + Scheduled + Waiting, for the timeline. */
    val lanes: List<WorkerInfoModel> = emptyList(),
    val counts: Map<WorkerFilter, Int> = emptyMap(),
    val filter: WorkerFilter = WorkerFilter.All,
    /** Soonest Scheduled worker, for the idle hero. */
    val nextUp: WorkerInfoModel? = null,
)

class WorkerInfoViewModel(
    private val backgroundWorkHandler: BackgroundWorkHandler,
    private val workRepository: WorkRepository,
) : ViewModel() {
    private val filter = MutableStateFlow(WorkerFilter.All)

    val state: StateFlow<WorkerScreenState> = combine(
        backgroundWorkHandler.workerInfoFlow(),
        filter,
    ) { workers, selected -> buildState(workers, selected) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkerScreenState())

    fun setFilter(filter: WorkerFilter) {
        this.filter.value = filter
    }

    fun cancel(id: String) {
        backgroundWorkHandler.cancel(id)
    }

    /** Returns false, without starting anything, when a run-now of that worker is already running. */
    fun runNow(model: WorkerInfoModel): Boolean {
        val alreadyRunning = state.value.running.any { it.isRunNow && it.workerKey == model.workerKey }
        return !alreadyRunning && backgroundWorkHandler.runNow(model.workerKey)
    }

    /** False on platforms where there is no finished work to clear. */
    val canClearFinished: Boolean get() = workRepository.canPruneWork

    fun clearFinished() {
        workRepository.pruneWork()
    }

    private companion object {
        fun lastEnd(model: WorkerInfoModel): Long? = model.history.mapNotNull { it.endedAtMillis }.maxOrNull()

        val queuedOrder = compareBy<WorkerInfoModel, Long?>(nullsLast()) { it.nextRunAtMillis }
        val finishedOrder = compareByDescending<WorkerInfoModel, Long?>(nullsFirst()) { lastEnd(it) }

        fun buildState(workers: List<WorkerInfoModel>, selected: WorkerFilter): WorkerScreenState {
            val running = workers.filter { it.state == WorkerState.Running }
            val scheduled = workers.filter { it.state == WorkerState.Scheduled }.sortedWith(queuedOrder)
            val waiting = workers.filter { it.state == WorkerState.Waiting }.sortedWith(queuedOrder)
            val done = workers
                .filter { it.state == WorkerState.Succeeded || it.state == WorkerState.Cancelled }
                .sortedWith(finishedOrder)
            val failed = workers.filter { it.state == WorkerState.Failed }.sortedWith(finishedOrder)
            val items = when (selected) {
                WorkerFilter.All -> scheduled + waiting + done + failed
                WorkerFilter.Scheduled -> scheduled
                WorkerFilter.Waiting -> waiting
                WorkerFilter.Done -> done
                WorkerFilter.Failed -> failed
            }
            return WorkerScreenState(
                running = running,
                items = items,
                lanes = running + scheduled + waiting,
                counts = mapOf(
                    WorkerFilter.All to scheduled.size + waiting.size + done.size + failed.size,
                    WorkerFilter.Scheduled to scheduled.size,
                    WorkerFilter.Waiting to waiting.size,
                    WorkerFilter.Done to done.size,
                    WorkerFilter.Failed to failed.size,
                ),
                filter = selected,
                nextUp = scheduled.firstOrNull(),
            )
        }
    }
}
