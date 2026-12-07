package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.repository.WorkRun
import com.programmersbox.kmpuiviews.repository.WorkRunResult
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.sharedcomponents.backup.ItemResult
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

@OptIn(ExperimentalCoroutinesApi::class)
class WorkerInfoViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val mainThread = newSingleThreadContext("worker-info-main")
    private val collectors = mutableListOf<Job>()

    private class FakeHandler(
        val workers: MutableStateFlow<List<WorkerInfoModel>> = MutableStateFlow(emptyList()),
    ) : BackgroundWorkHandler {
        val cancelledIds = mutableListOf<String>()
        val runNowKeys = mutableListOf<String>()

        override fun localToCloudListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())
        override fun cloudToLocalListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())
        override fun syncLocalToCloud() {}
        override fun syncCloudToLocal() {}
        override fun setupPeriodicCheckers() {}
        override fun workerInfoFlow(): Flow<List<WorkerInfoModel>> = workers
        override fun sourceUpdate() {}
        override fun runNow(workerKey: String): Boolean {
            runNowKeys.add(workerKey)
            return true
        }

        override fun cancel(uuid: String) {
            cancelledIds.add(uuid)
        }

        override fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {}
        override fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {}
        override fun backupResultsFlow(): Flow<List<ItemResult>> = flowOf(emptyList())
        override fun restoreResultsFlow(): Flow<List<ItemResult>> = flowOf(emptyList())
    }

    private class FakeRepository(override val canPruneWork: Boolean = true) : WorkRepository {
        var pruneCalls = 0
        override val manualCheck: Flow<List<WorkInfoKmp>> = flowOf(emptyList())
        override val allWorkCheck: Flow<List<WorkInfoKmp>> = flowOf(emptyList())
        override fun pruneWork() {
            pruneCalls++
        }

        override fun checkManually() {}
        override fun retryFailedUpdates(): Boolean = false
    }

    private fun model(
        id: String,
        state: WorkerState,
        key: String = "key-$id",
        nextRunAtMillis: Long? = null,
        isRunNow: Boolean = false,
        endedAt: Long? = null,
    ) = WorkerInfoModel(
        id = id,
        progress = emptyMap(),
        status = state.name,
        nextScheduleTimeMillis = LocalDateTime(2024, 1, 1, 0, 0),
        tags = emptySet(),
        isPeriodic = false,
        workerName = key,
        workerKey = key,
        state = state,
        nextRunAtMillis = nextRunAtMillis,
        isRunNow = isRunNow,
        history = endedAt?.let { listOf(WorkRun(key, id, it - 1, it, WorkRunResult.Succeeded, null)) }.orEmpty(),
    )

    private fun viewModel(handler: FakeHandler, repository: FakeRepository = FakeRepository()) =
        WorkerInfoViewModel(handler, repository).also {
            viewModelStore.put(System.identityHashCode(it).toString(), it)
            // state is WhileSubscribed, so keep a subscriber for the whole test.
            collectors += CoroutineScope(Dispatchers.Main).launch { it.state.collect { } }
        }

    private fun await(condition: () -> Boolean) = runBlocking {
        withTimeout(5_000) { while (!condition()) delay(10) }
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainThread)
    }

    @AfterTest
    fun tearDown() {
        collectors.forEach { it.cancel() }
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        mainThread.close()
    }

    @Test fun `running workers go to hero not list`() {
        val handler = FakeHandler(
            MutableStateFlow(
                listOf(
                    model("r", WorkerState.Running),
                    model("s", WorkerState.Scheduled, nextRunAtMillis = 10),
                ),
            ),
        )
        val vm = viewModel(handler)
        await { vm.state.value.running.isNotEmpty() }

        assertEquals(listOf("r"), vm.state.value.running.map { it.id })
        assertEquals(listOf("s"), vm.state.value.items.map { it.id })
        assertEquals(listOf("r", "s"), vm.state.value.lanes.map { it.id })
    }

    @Test fun `counts per filter exclude running`() {
        val handler = FakeHandler(
            MutableStateFlow(
                listOf(
                    model("r", WorkerState.Running),
                    model("s", WorkerState.Scheduled, nextRunAtMillis = 10),
                    model("w", WorkerState.Waiting),
                    model("d1", WorkerState.Succeeded),
                    model("d2", WorkerState.Cancelled),
                    model("f", WorkerState.Failed),
                ),
            ),
        )
        val vm = viewModel(handler)
        await { vm.state.value.counts.isNotEmpty() }

        assertEquals(
            mapOf(
                WorkerFilter.All to 5,
                WorkerFilter.Scheduled to 1,
                WorkerFilter.Waiting to 1,
                WorkerFilter.Done to 2,
                WorkerFilter.Failed to 1,
            ),
            vm.state.value.counts,
        )
    }

    @Test fun `setFilter narrows items`() {
        val handler = FakeHandler(
            MutableStateFlow(
                listOf(
                    model("s", WorkerState.Scheduled, nextRunAtMillis = 10),
                    model("d1", WorkerState.Succeeded, endedAt = 100),
                    model("d2", WorkerState.Cancelled, endedAt = 200),
                    model("d3", WorkerState.Succeeded),
                    model("f", WorkerState.Failed),
                ),
            ),
        )
        val vm = viewModel(handler)
        await { vm.state.value.counts.isNotEmpty() }

        vm.setFilter(WorkerFilter.Done)
        await { vm.state.value.filter == WorkerFilter.Done }
        assertEquals(listOf("d2", "d1", "d3"), vm.state.value.items.map { it.id })

        vm.setFilter(WorkerFilter.Failed)
        await { vm.state.value.filter == WorkerFilter.Failed }
        assertEquals(listOf("f"), vm.state.value.items.map { it.id })
    }

    @Test fun `scheduled sorted by next run and nextUp is soonest`() {
        val handler = FakeHandler(
            MutableStateFlow(
                listOf(
                    model("late", WorkerState.Scheduled, nextRunAtMillis = 50),
                    model("soon", WorkerState.Scheduled, nextRunAtMillis = 5),
                ),
            ),
        )
        val vm = viewModel(handler)
        await { vm.state.value.items.isNotEmpty() }

        assertEquals(listOf("soon", "late"), vm.state.value.items.map { it.id })
        assertEquals("soon", vm.state.value.nextUp?.id)
    }

    @Test fun `idle with no scheduled work has no next`() {
        val handler = FakeHandler(
            MutableStateFlow(listOf(model("d", WorkerState.Succeeded), model("w", WorkerState.Waiting))),
        )
        val vm = viewModel(handler)
        await { vm.state.value.counts.isNotEmpty() }

        assertNull(vm.state.value.nextUp)
        assertTrue(vm.state.value.running.isEmpty())
    }

    @Test fun `runNow refuses when same key run-now is running`() {
        val running = model("r", WorkerState.Running, key = "k", isRunNow = true)
        val handler = FakeHandler(MutableStateFlow(listOf(running)))
        val vm = viewModel(handler)
        await { vm.state.value.running.isNotEmpty() }

        assertFalse(vm.runNow(model("s", WorkerState.Scheduled, key = "k")))
        assertTrue(handler.runNowKeys.isEmpty())
    }

    @Test fun `runNow delegates when no run-now of that key is running`() {
        val handler = FakeHandler(
            MutableStateFlow(listOf(model("r", WorkerState.Running, key = "k", isRunNow = false))),
        )
        val vm = viewModel(handler)
        await { vm.state.value.running.isNotEmpty() }

        assertTrue(vm.runNow(model("s", WorkerState.Scheduled, key = "k")))
        assertEquals(listOf("k"), handler.runNowKeys)
    }

    @Test fun `cancel delegates to handler`() {
        val handler = FakeHandler()
        viewModel(handler).cancel("worker-1")

        assertEquals(listOf("worker-1"), handler.cancelledIds)
    }

    @Test fun `clearFinished calls pruneWork`() {
        val repository = FakeRepository()
        viewModel(FakeHandler(), repository).clearFinished()

        assertEquals(1, repository.pruneCalls)
    }

    @Test fun `canClearFinished follows the repository`() {
        assertTrue(viewModel(FakeHandler(), FakeRepository(canPruneWork = true)).canClearFinished)
        assertFalse(viewModel(FakeHandler(), FakeRepository(canPruneWork = false)).canClearFinished)
    }
}
