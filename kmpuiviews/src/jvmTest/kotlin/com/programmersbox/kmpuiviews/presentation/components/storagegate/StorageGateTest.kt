package com.programmersbox.kmpuiviews.presentation.components.storagegate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StorageGateTest {

    private val copy = StorageGateCopy(
        headline = "See your things",
        ask = "Ask body",
        denied = "Denied body",
        blocked = "Blocked body",
        selectedOnly = "Selected only",
        settingsGroup = "Photos and videos",
    )

    private fun ComposeUiTest.setGate(
        start: StorageAccess,
        onRequestFullAccess: () -> Unit = {},
        content: @Composable StorageGateScope.() -> Unit = { FrameTargets() },
    ): MutableState<StorageAccess> {
        val access = mutableStateOf(start)
        mainClock.autoAdvance = false
        setContent {
            MaterialTheme {
                StorageGate(
                    access = access.value,
                    copy = copy,
                    frameStyle = FrameStyle.Wide,
                    onPrimary = {},
                    onRequestFullAccess = onRequestFullAccess,
                    content = content,
                )
            }
        }
        return access
    }

    private fun ComposeUiTest.assertNoFrames() {
        repeat(3) { onNodeWithTag("storage-gate-frame-$it").assertDoesNotExist() }
    }

    @Test
    fun checkingToGrantedShowsContentWithoutHero() = runComposeUiTest {
        val access = setGate(StorageAccess.Checking)
        access.value = StorageAccess.Granted
        mainClock.advanceTimeByFrame()
        onNodeWithTag("content").assertExists()
        onNodeWithText(copy.headline).assertDoesNotExist()
        assertNoFrames()
    }

    @Test
    fun lockedHidesContent() = runComposeUiTest {
        setGate(StorageAccess.Ask)
        mainClock.advanceTimeByFrame()
        onNodeWithText(copy.headline).assertExists()
        onNodeWithTag("content").assertDoesNotExist()
        repeat(3) { onNodeWithTag("storage-gate-frame-$it").assertExists() }
    }

    @Test
    fun grantFromAskPlaysUnlockThenRemovesHero() = runComposeUiTest {
        val access = setGate(StorageAccess.Ask)
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Granted
        mainClock.advanceTimeBy(100)
        onNodeWithTag("content").assertExists()
        onNodeWithText(copy.headline).assertExists()
        mainClock.advanceTimeBy(2500)
        onNodeWithText(copy.headline).assertDoesNotExist()
        assertNoFrames()
        onNodeWithTag("content").assertIsDisplayed()
    }

    @Test
    fun framesWithoutTargetsFadeAndGateCloses() = runComposeUiTest {
        val access = setGate(StorageAccess.Ask) {
            Column(Modifier.testTag("content")) { Box(Modifier.size(40.dp)) }
        }
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Granted
        mainClock.advanceTimeBy(2500)
        assertNoFrames()
        onNodeWithTag("content").assertIsDisplayed()
    }

    @Test
    fun revokedWhileOpenShowsHeroAgain() = runComposeUiTest {
        val access = setGate(StorageAccess.Checking)
        access.value = StorageAccess.Granted
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Ask
        mainClock.advanceTimeByFrame()
        onNodeWithText(copy.headline).assertExists()
        onNodeWithTag("content").assertDoesNotExist()
    }

    @Test
    fun partialShowsBannerAndAllowAllRequestsFullAccess() = runComposeUiTest {
        var requests = 0
        val access = setGate(StorageAccess.Checking, onRequestFullAccess = { requests++ }) {
            Column(Modifier.testTag("content")) { SelectedOnlyBanner() }
        }
        access.value = StorageAccess.Partial
        mainClock.advanceTimeByFrame()
        onNodeWithText(copy.selectedOnly).assertIsDisplayed()
        onNodeWithText("Allow all").performClick()
        assertEquals(1, requests)
    }
}

@Composable
private fun StorageGateScope.FrameTargets() {
    Column(Modifier.testTag("content")) {
        repeat(3) { Box(Modifier.size(40.dp).gateFrame(it)) }
    }
}
