package com.programmersbox.kmpuiviews.presentation.settings.notifications

import com.programmersbox.kmpuiviews.testing.clearAndJoin
import androidx.lifecycle.ViewModelStore
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.domain.updatecheck.FailureKind
import com.programmersbox.kmpuiviews.domain.updatecheck.ItemFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.SourceFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.testing.FakeUpdateCheckReportStore
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakeWorkRepository(private val retryAccepted: Boolean = true) : WorkRepository {
    val manualFlow = MutableStateFlow<List<WorkInfoKmp>>(emptyList())
    val periodicFlow = MutableStateFlow<List<WorkInfoKmp>>(emptyList())
    override val manualCheck: Flow<List<WorkInfoKmp>> = manualFlow
    override val allWorkCheck: Flow<List<WorkInfoKmp>> = periodicFlow
    override fun pruneWork() {}
    override fun checkManually() {}

    var retryCount = 0
        private set

    override fun retryFailedUpdates(): Boolean {
        retryCount++
        return retryAccepted
    }
}

class NotificationSettingsViewModelTest {

    private val viewModelStore = ViewModelStore()
    private lateinit var dataStoreHandling: DataStoreHandling
    private lateinit var settingsHandling: NewSettingsHandling
    private val workRepository = FakeWorkRepository()

    // The ViewModel observes DataStore-backed flows, which emit on real (non-test-controlled)
    // dispatchers. A test-dispatcher virtual-clock advance doesn't drive those emissions, so wait
    // for it with real time instead.
    private suspend fun awaitCondition(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private fun viewModel(
        report: UpdateCheckReport? = null,
        workRepository: WorkRepository = this.workRepository,
    ) = NotificationSettingsViewModel(
        dataStoreHandling = dataStoreHandling,
        settingsHandling = settingsHandling,
        dateTimeFormatHandler = DateTimeFormatHandler(),
        workRepository = workRepository,
        updateCheckReportStore = FakeUpdateCheckReportStore(report),
    ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    /** [NotificationSettingsViewModel.state] only runs while collected. */
    private fun TestScope.collectState(vm: NotificationSettingsViewModel) {
        backgroundScope.launch(Dispatchers.Default) { vm.state.collect {} }
    }

    private fun report(itemFailures: Int, failingSources: List<String> = emptyList()) = UpdateCheckReport(
        startedAt = 0, finishedAt = 0, favoriteCount = 42, checkedCount = 42, updatedCount = 3,
        sourceFailures = failingSources.map { SourceFailure(it, FailureKind.TimedOut, null, "") },
        itemFailures = List(itemFailures) {
            ItemFailure("u$it", "t$it", "", "S", FailureKind.TimedOut, null, "", false)
        },
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        dataStoreHandling = createTestDataStoreHandling()
        settingsHandling = createTestNewSettingsHandling()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
    }

    @Test fun `default media checker settings are loaded into state`() = runTest {
        val vm = viewModel()
        collectState(vm)

        awaitCondition { vm.state.value?.checksOn == true }

        assertEquals(1L, vm.state.value!!.intervalHours)
        assertEquals(MediaCheckerNetworkType.Connected, vm.state.value!!.networkType)
    }

    @Test fun `updateShouldCheck persists and updates checksOn`() = runTest {
        val vm = viewModel()
        collectState(vm)
        awaitCondition { vm.state.value?.checksOn == true }

        vm.updateShouldCheck(false)
        awaitCondition { vm.state.value?.checksOn == false }

        assertFalse(settingsHandling.mediaCheckerSettings.get().shouldRun)
    }

    @Test fun `restartUpdateChecks turns checks off then leaves them on`() = runTest {
        val vm = viewModel()
        val seen = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        val watcher = launch(Dispatchers.Default) {
            settingsHandling.mediaCheckerSettings.asFlow().collect { seen += it.shouldRun }
        }
        awaitCondition { seen.isNotEmpty() }

        vm.restartUpdateChecks()
        awaitCondition { false in seen && seen.last() }
        watcher.cancel()

        assertTrue(settingsHandling.mediaCheckerSettings.get().shouldRun)
    }

    @Test fun `stepInterval up persists next step`() = runTest {
        val vm = viewModel()

        vm.stepInterval(up = true)
        awaitCondition { settingsHandling.mediaCheckerSettings.get().interval == 2L }

        assertEquals(2L, settingsHandling.mediaCheckerSettings.get().interval)
    }

    @Test fun `cycleNetwork persists next network type`() = runTest {
        val vm = viewModel()

        vm.cycleNetwork()
        awaitCondition { settingsHandling.mediaCheckerSettings.get().networkType == MediaCheckerNetworkType.Unmetered }

        assertEquals(MediaCheckerNetworkType.Unmetered, settingsHandling.mediaCheckerSettings.get().networkType)
    }

    @Test fun `updateRequiresCharging persists to settings`() = runTest {
        val vm = viewModel()

        vm.updateRequiresCharging(true)
        awaitCondition { settingsHandling.mediaCheckerSettings.get().requiresCharging }

        assertTrue(settingsHandling.mediaCheckerSettings.get().requiresCharging)
    }

    @Test fun `updateRequiresBatteryNotLow persists to settings`() = runTest {
        val vm = viewModel()

        vm.updateRequiresBatteryNotLow(true)
        awaitCondition { settingsHandling.mediaCheckerSettings.get().requiresBatteryNotLow }

        assertTrue(settingsHandling.mediaCheckerSettings.get().requiresBatteryNotLow)
    }

    @Test fun `notifyOnBoot exposes the settings handler value`() = runTest {
        val vm = viewModel()

        val sub = backgroundScope.launch { vm.notifyOnBoot.asFlow().collect {} }

        awaitCondition { true }
        assertEquals(true, vm.notifyOnBoot.get())
        sub.cancel()
    }

    @Test fun `state without report has null stats`() = runTest {
        val vm = viewModel(null)
        collectState(vm)

        awaitCondition { vm.state.value?.activity?.isNotEmpty() == true }

        val state = vm.state.value!!
        assertNull(state.newCount)
        assertNull(state.failedSources)
        assertFalse(state.hasReport)
        assertEquals(ActivityEntry.NoReport, state.activity.first())
    }

    @Test fun `state reflects report counts`() = runTest {
        val vm = viewModel(report(itemFailures = 1, failingSources = listOf("A")))
        collectState(vm)

        awaitCondition { vm.state.value?.hasReport == true }

        assertEquals(3, vm.state.value!!.newCount)
        assertEquals(2, vm.state.value!!.failedSources)
    }

    @Test fun `running manual check shows progress`() = runTest {
        val vm = viewModel()
        collectState(vm)

        workRepository.manualFlow.value = listOf(
            WorkInfoKmp("RUNNING", "MangaDex", 3, 12, LocalDateTime(2026, 12, 2, 9, 0))
        )
        awaitCondition { vm.state.value?.running != null }

        assertEquals(CheckProgress("MangaDex", 3, 12), vm.state.value!!.running)
    }

    // Desktop's WorkRepository never emits allWorkCheck (emptyFlow), which must not hold state back.
    @Test fun `state loads when work flows never emit`() = runTest {
        val silent = object : WorkRepository {
            override val manualCheck: Flow<List<WorkInfoKmp>> = emptyFlow()
            override val allWorkCheck: Flow<List<WorkInfoKmp>> = emptyFlow()
            override fun pruneWork() {}
            override fun checkManually() {}
            override fun retryFailedUpdates(): Boolean = true
        }
        val vm = viewModel(workRepository = silent)
        collectState(vm)

        awaitCondition { vm.state.value?.checksOn == true }

        assertEquals(1L, vm.state.value?.intervalHours)
    }

    // The screen must not render (and animate from) a fake "off" state before settings load.
    @Test fun `state is null before it loads`() = runTest {
        val vm = viewModel()

        assertNull(vm.state.value)
    }

    @Test fun `restartUpdateChecks leaves checks off when they are off`() = runTest {
        val vm = viewModel()
        settingsHandling.mediaCheckerSettings.set(settingsHandling.mediaCheckerSettings.get().copy(shouldRun = false))

        vm.restartUpdateChecks().join()

        assertFalse(settingsHandling.mediaCheckerSettings.get().shouldRun)
    }
}

