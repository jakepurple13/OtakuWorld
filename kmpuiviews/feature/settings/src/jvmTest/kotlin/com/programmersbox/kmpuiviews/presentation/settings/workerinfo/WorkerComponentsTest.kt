package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.repository.WorkRun
import com.programmersbox.kmpuiviews.repository.WorkRunResult
import com.programmersbox.kmpuiviews.utils.DateTimeFormatItem
import com.programmersbox.kmpuiviews.utils.LocalSystemDateTimeFormat
import com.programmersbox.kmpuiviews.utils.toLocalDateTime
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.kmpuiviews.workers.WorkerIcon
import com.programmersbox.kmpuiviews.workers.WorkerProgress
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel

@OptIn(ExperimentalTestApi::class)
class WorkerComponentsTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun run(index: Int, result: WorkRunResult?) = WorkRun(
        workerKey = "SourceUpdateChecker",
        workId = "work-$index",
        startedAtMillis = now - (10 - index) * hour,
        endedAtMillis = now - (10 - index) * hour + 60_000,
        result = result,
        message = result?.name,
    )

    private val runs = listOf(
        run(0, WorkRunResult.Succeeded),
        run(1, WorkRunResult.Failed),
        run(2, WorkRunResult.Succeeded),
        run(3, WorkRunResult.Succeeded),
    )

    private val scheduled = WorkerInfoModel(
        id = "1b7d93e0",
        progress = emptyMap(),
        status = "ENQUEUED",
        nextScheduleTimeMillis = LocalDateTime(2027, 1, 15, 10, 0),
        tags = setOf("SourceUpdateChecker", "sourceChecks"),
        isPeriodic = true,
        workerName = "SourceUpdateChecker",
        title = "Check extensions",
        description = "Looks for newer versions of installed sources.",
        icon = WorkerIcon.Extension,
        state = WorkerState.Scheduled,
        repeatIntervalMillis = 24 * hour,
        nextRunAtMillis = now + 2 * hour,
        canRunNow = true,
        history = runs,
    )

    @Test
    fun filterRowShowsCounts() = runComposeUiTest {
        setWorkerContent {
            WorkerFilterRow(
                selected = WorkerFilter.All,
                counts = mapOf(
                    WorkerFilter.All to 9,
                    WorkerFilter.Scheduled to 5,
                    WorkerFilter.Waiting to 1,
                    WorkerFilter.Done to 0,
                    WorkerFilter.Failed to 2,
                ),
                onSelect = {},
            )
        }
        onNodeWithText("Failed").assertIsDisplayed()
        onNodeWithText("2").assertIsDisplayed()
    }

    @Test
    fun filterRowReportsSelection() = runComposeUiTest {
        var selected: WorkerFilter? = null
        setWorkerContent {
            WorkerFilterRow(selected = WorkerFilter.All, counts = emptyMap(), onSelect = { selected = it })
        }
        onNodeWithText("Waiting").performClick()
        assertEquals(WorkerFilter.Waiting, selected)
    }

    @Test
    fun stripShowsSucceededCount() = runComposeUiTest {
        setWorkerContent { RecentRunsStrip(runs = runs, animate = false, onRunClick = {}) }
        onNodeWithText("3/4 succeeded").assertIsDisplayed()
    }

    @Test
    fun stripBarClickReportsRun() = runComposeUiTest {
        var clicked: WorkRun? = null
        setWorkerContent { RecentRunsStrip(runs = runs, animate = true, onRunClick = { clicked = it }) }
        onNodeWithContentDescription("Run 2 of 4, Failed").performClick()
        assertEquals(runs[1], clicked)
    }

    @Test
    fun cardCancelRequiresConfirm() = runComposeUiTest {
        var cancels = 0
        setWorkerContent {
            WorkerCard(
                model = scheduled,
                nowMillis = { now },
                expanded = true,
                flash = false,
                onToggle = {},
                onCancel = { cancels++ },
                onRunNow = {},
                onCopy = {},
                onRunClick = {},
            )
        }
        onNodeWithText("Cancel…").performClick()
        assertEquals(0, cancels)
        onNodeWithText("Cancel work").performClick()
        assertEquals(1, cancels)
    }

    @Test
    fun heroStopRequiresConfirm() = runComposeUiTest {
        var stops = 0
        val running = scheduled.copy(
            state = WorkerState.Running,
            startedAtMillis = now - 4 * 60_000,
            workerProgress = WorkerProgress(34, 120, "MangaDex"),
        )
        setWorkerContent {
            WorkerHero(
                model = running,
                nowMillis = { now },
                expanded = false,
                onToggleDetails = {},
                onStop = { stops++ },
                onRunClick = {},
            )
        }
        onNodeWithText("34").assertIsDisplayed()
        onNodeWithContentDescription("Stop options").performClick()
        assertEquals(0, stops)
        onNodeWithText("Stop").performClick()
        assertEquals(1, stops)
    }

    @Test
    fun timelineLaneTapReportsWorker() = runComposeUiTest {
        var tapped: WorkerInfoModel? = null
        setWorkerContent { WorkerTimeline(lanes = listOf(scheduled), nowMillis = { now }, onLaneClick = { tapped = it }) }
        onNodeWithText("Check extensions").performClick()
        assertEquals(scheduled, tapped)
    }

    @Test
    fun cardTimesFollow24HourSetting() = runComposeUiTest {
        val next = (now + 2 * hour).toLocalDateTime()
        val expected = "Next ${next.hour.toString().padStart(2, '0')}:${next.minute.toString().padStart(2, '0')}"
        setWorkerContent(is24Hour = true) {
            WorkerCard(
                model = scheduled,
                nowMillis = { now },
                expanded = true,
                flash = false,
                onToggle = {},
                onCancel = {},
                onRunNow = {},
                onCopy = {},
                onRunClick = {},
            )
        }
        onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun overdueScheduledCardSaysDueNow() = runComposeUiTest {
        setWorkerContent {
            WorkerCard(
                model = scheduled.copy(nextRunAtMillis = now - 5_000),
                nowMillis = { now },
                expanded = false,
                flash = false,
                onToggle = {},
                onCancel = {},
                onRunNow = {},
                onCopy = {},
                onRunClick = {},
            )
        }
        onNodeWithText("Due now").assertIsDisplayed()
    }

    @Test
    fun hourlyScheduleReadsEveryHour() = runComposeUiTest {
        setWorkerContent {
            WorkerCard(
                model = scheduled.copy(repeatIntervalMillis = hour),
                nowMillis = { now },
                expanded = true,
                flash = false,
                onToggle = {},
                onCancel = {},
                onRunNow = {},
                onCopy = {},
                onRunClick = {},
            )
        }
        // Shown in the meta chip and the details list
        onAllNodesWithText("Repeats every hour").onFirst().assertIsDisplayed()
    }

    @Test
    fun cancelConfirmKeepsTitleCase() = runComposeUiTest {
        setWorkerContent {
            WorkerCard(
                model = scheduled,
                nowMillis = { now },
                expanded = true,
                flash = false,
                onToggle = {},
                onCancel = {},
                onRunNow = {},
                onCopy = {},
                onRunClick = {},
            )
        }
        onNodeWithText("Cancel…").performClick()
        onNodeWithText("Cancel Check extensions?", substring = true).assertIsDisplayed()
    }

    @Test
    fun timelineTapInTopPadHitsNoLane() = runComposeUiTest {
        var tapped: WorkerInfoModel? = null
        setWorkerContent { WorkerTimeline(lanes = listOf(scheduled), nowMillis = { now }, onLaneClick = { tapped = it }) }
        onNodeWithContentDescription("Scheduled work from 2 hours ago to 22 hours ahead")
            .performTouchInput { click(Offset(centerX, 1f)) }
        assertNull(tapped)
    }

    private fun ComposeUiTest.setWorkerContent(is24Hour: Boolean = false, content: @Composable () -> Unit) =
        setContent {
            CompositionLocalProvider(
                LocalSystemDateTimeFormat provides DateTimeFormatItem(isUsing24HourTime = is24Hour),
                content = content,
            )
        }
}
