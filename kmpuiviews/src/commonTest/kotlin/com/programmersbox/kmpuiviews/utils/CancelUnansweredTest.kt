package com.programmersbox.kmpuiviews.utils

import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus.Cancelled
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus.Installed
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus.Installing
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus.PendingUserAction
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class CancelUnansweredTest {
    @Test
    fun aPromptWithoutAnAnswerEndsTheInstall() = runTest {
        var isLeft = false
        val statuses = flow {
            emit(Installing)
            emit(PendingUserAction)
            try {
                awaitCancellation()
            } finally {
                isLeft = true
            }
        }.cancelUnanswered(3.minutes).toList()
        assertEquals(PendingUserAction, statuses[statuses.lastIndex - 1])
        assertEquals(Cancelled, statuses.last())
        assertEquals(3.minutes.inWholeMilliseconds, currentTime)
        assertTrue(isLeft)
    }

    @Test
    fun anAnswerInTimeCounts() = runTest {
        val statuses = flow {
            emit(PendingUserAction)
            delay(2.minutes)
            emit(Installed)
        }.cancelUnanswered(3.minutes).toList()
        assertEquals(listOf(PendingUserAction, Installed), statuses)
    }

    @Test
    fun aLongDownloadIsNotCutOff() = runTest {
        val statuses = flow {
            emit(DownloadAndInstallStatus.Downloading(0f))
            delay(9.minutes)
            emit(Installed)
        }.cancelUnanswered(3.minutes).toList()
        assertEquals(Installed, statuses.last())
    }
}
