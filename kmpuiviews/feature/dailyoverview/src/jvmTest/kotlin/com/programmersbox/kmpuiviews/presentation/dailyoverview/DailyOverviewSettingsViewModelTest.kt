package com.programmersbox.kmpuiviews.presentation.dailyoverview

import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewPrefs
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.DailyOverviewSettingsViewModel
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class DailyOverviewSettingsViewModelTest {
    private val viewModelStore = ViewModelStore()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
    }

    @Test
    fun `switches and time are stored`() = runBlocking {
        val order = listOf(SummaryEngineId.Local)
        val settings = DailyOverviewSettings(createTestDataStoreHandling(), platformOrder = order)
        val vm = DailyOverviewSettingsViewModel(settings).also { viewModelStore.put("vm", it) }

        vm.setEnabled(false)
        vm.setNotify(true)
        vm.setTime(615)
        vm.setSkipQuiet(false)

        val expected = DailyOverviewPrefs(enabled = false, notify = true, minuteOfDay = 615, skipQuiet = false, engineOrder = order)
        withTimeout(5_000) { vm.prefs.first { it == expected } }
        assertEquals(expected, settings.prefs.first())
    }
}
