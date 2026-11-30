package com.programmersbox.kmpuiviews.repository

import com.programmersbox.favoritesdatabase.WorkRunDao
import com.programmersbox.favoritesdatabase.WorkRunEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.days

enum class WorkRunResult { Succeeded, Failed, Stopped }

data class WorkRun(
    val workerKey: String,
    val workId: String,
    val startedAtMillis: Long,
    val endedAtMillis: Long?,
    val result: WorkRunResult?,
    val message: String?,
)

interface WorkRunHistory {
    /** key -> runs ordered oldest..newest, at most 20 each. */
    fun recentRuns(): Flow<Map<String, List<WorkRun>>>
    suspend fun snapshot(): Map<String, List<WorkRun>>
    suspend fun runStarted(workId: String, workerKey: String, atMillis: Long)
    suspend fun runFinished(workId: String, result: WorkRunResult, message: String?, atMillis: Long)
    suspend fun reportFailure(workId: String, workerKey: String, message: String, atMillis: Long)
    suspend fun closeOpenRunsExcept(runningWorkIds: Set<String>, atMillis: Long)

    /** Closes open runs of [workerKeys] as stopped, keeping a failure already recorded. */
    suspend fun closeOpenRunsForKeys(workerKeys: Set<String>, atMillis: Long)

    /** Runs the weekly cleanup when 7 days have passed since the last one. Returns true if it ran. */
    suspend fun pruneIfDue(nowMillis: Long): Boolean
}

class WorkRunHistoryImpl(
    private val dao: WorkRunDao,
    private val lastPrune: suspend () -> Long,
    private val setLastPrune: suspend (Long) -> Unit,
) : WorkRunHistory {

    override fun recentRuns(): Flow<Map<String, List<WorkRun>>> = dao.observeAll().map { it.group() }

    override suspend fun snapshot(): Map<String, List<WorkRun>> = dao.getAll().group()

    override suspend fun runStarted(workId: String, workerKey: String, atMillis: Long) {
        dao.ensureOpen(workId, workerKey, atMillis)
    }

    override suspend fun runFinished(workId: String, result: WorkRunResult, message: String?, atMillis: Long) {
        dao.finish(workId, atMillis, result.name, message)
    }

    override suspend fun reportFailure(workId: String, workerKey: String, message: String, atMillis: Long) {
        dao.markFailed(workId, workerKey, message, atMillis)
    }

    override suspend fun closeOpenRunsExcept(runningWorkIds: Set<String>, atMillis: Long) {
        dao.closeOpenExcept(runningWorkIds.toList(), atMillis, CLOSED_MESSAGE)
    }

    override suspend fun closeOpenRunsForKeys(workerKeys: Set<String>, atMillis: Long) {
        dao.closeOpenForKeys(workerKeys.toList(), atMillis, CLOSED_MESSAGE)
    }

    override suspend fun pruneIfDue(nowMillis: Long): Boolean {
        if (nowMillis - lastPrune() < PRUNE_INTERVAL.inWholeMilliseconds) return false
        dao.deleteStartedBefore(nowMillis - RETENTION.inWholeMilliseconds)
        dao.closeOpenStartedBefore(nowMillis - STALE_OPEN.inWholeMilliseconds, nowMillis, CLOSED_MESSAGE)
        setLastPrune(nowMillis)
        return true
    }

    private fun List<WorkRunEntity>.group(): Map<String, List<WorkRun>> = this
        .sortedBy { it.startedAt }
        .groupBy { it.workerKey }
        .mapValues { (_, runs) -> runs.takeLast(MAX_RUNS_PER_KEY).map { it.toRun() } }

    private fun WorkRunEntity.toRun() = WorkRun(
        workerKey = workerKey,
        workId = workId,
        startedAtMillis = startedAt,
        endedAtMillis = endedAt,
        result = result?.let { runCatching { WorkRunResult.valueOf(it) }.getOrNull() },
        message = message,
    )

    private companion object {
        const val CLOSED_MESSAGE = "App closed during run"
        const val MAX_RUNS_PER_KEY = 20
        val PRUNE_INTERVAL = 7.days
        val RETENTION = 30.days
        val STALE_OPEN = 1.days
    }
}
