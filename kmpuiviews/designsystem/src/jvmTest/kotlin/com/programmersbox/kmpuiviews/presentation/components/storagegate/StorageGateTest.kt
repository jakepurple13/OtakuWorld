package com.programmersbox.kmpuiviews.presentation.components.storagegate

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
        onPrimary: () -> Unit = {},
        onRequestFullAccess: () -> Unit = {},
        onLockedChange: (Boolean) -> Unit = {},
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
                    onPrimary = onPrimary,
                    onRequestFullAccess = onRequestFullAccess,
                    onLockedChange = onLockedChange,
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
    fun lateTargetShowsAfterItsFrameFades() = runComposeUiTest {
        val late = mutableStateOf(false)
        val access = setGate(StorageAccess.Ask) {
            Column(Modifier.testTag("content")) {
                if (late.value) {
                    Box(Modifier.testTag("late").size(40.dp).gateFrame(0).background(Color.Red))
                }
            }
        }
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Granted
        // Past the 1200 ms target wait: frame 0 is fading because it had no target.
        mainClock.advanceTimeBy(1250)
        late.value = true
        mainClock.advanceTimeBy(200)
        val pixel = onNodeWithTag("late").captureToImage().toPixelMap()[20, 20]
        assertTrue(pixel.red > pixel.green + 0.3f, "late thumbnail still hidden: $pixel")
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
    fun lockedReportsLockedTrue() = runComposeUiTest {
        val calls = mutableListOf<Boolean>()
        setGate(StorageAccess.Ask, onLockedChange = { calls += it })
        mainClock.advanceTimeByFrame()
        assertEquals(listOf(true), calls)
    }

    @Test
    fun unlockReportsFalseWhenListStarts() = runComposeUiTest {
        val calls = mutableListOf<Boolean>()
        val access = setGate(StorageAccess.Ask, onLockedChange = { calls += it })
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Granted
        mainClock.advanceTimeBy(300)
        assertEquals(listOf(true), calls)
        mainClock.advanceTimeBy(2500)
        assertEquals(listOf(true, false), calls)
    }

    @Test
    fun directOpenReportsFalseOnly() = runComposeUiTest {
        val calls = mutableListOf<Boolean>()
        val access = setGate(StorageAccess.Checking, onLockedChange = { calls += it })
        access.value = StorageAccess.Granted
        mainClock.advanceTimeByFrame()
        assertEquals(listOf(false), calls)
    }

    @Test
    fun revokeReportsTrueAgain() = runComposeUiTest {
        val calls = mutableListOf<Boolean>()
        val access = setGate(StorageAccess.Checking, onLockedChange = { calls += it })
        access.value = StorageAccess.Granted
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Ask
        mainClock.advanceTimeByFrame()
        assertEquals(listOf(false, true), calls)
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

    @Test
    fun heroBlocksTouchesToContentWhileUnlocking() = runComposeUiTest {
        var clicks = 0
        val access = setGate(StorageAccess.Ask) {
            Box(Modifier.testTag("content").fillMaxSize().clickable { clicks++ })
        }
        mainClock.advanceTimeByFrame()
        access.value = StorageAccess.Granted
        // Tap the centre and the button's margins, not just the hero's scroll area.
        mainClock.advanceTimeBy(100)
        onNodeWithTag("storage-gate-frame-0").assertExists()
        listOf<TouchInjectionScope.() -> Offset>({ center }, { bottomLeft + Offset(4f, -4f) }, { bottomCenter + Offset(0f, -4f) })
            .forEach { at -> onNodeWithTag("content").performTouchInput { click(at()) } }
        mainClock.advanceTimeByFrame()
        assertEquals(0, clicks)
        mainClock.advanceTimeBy(2500)
        onNodeWithTag("content").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals(1, clicks)
    }

    @Test
    fun lockedCopyStillScrollsOnShortScreens() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 300.dp)) {
                    StorageGate(StorageAccess.Ask, copy, FrameStyle.Wide, {}, {}) { FrameTargets() }
                }
            }
        }
        val before = onNodeWithText(copy.headline).getBoundsInRoot().top
        // From the middle of the stack slot to the top: well past touch slop, inside the scroll area.
        onRoot().performTouchInput { swipeUp(startY = centerY, endY = top + 1f) }
        waitForIdle()
        val after = onNodeWithText(copy.headline).getBoundsInRoot().top
        assertTrue(after < before, "copy did not scroll: $before -> $after")
    }

    @Test
    fun heroButtonStillClicksWhileLocked() = runComposeUiTest {
        var clicks = 0
        setGate(StorageAccess.Ask, onPrimary = { clicks++ })
        mainClock.advanceTimeByFrame()
        onNodeWithText("Allow access").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals(1, clicks)
    }

    @Test
    fun accessOpenFiresOnEveryOpenAccess() = runComposeUiTest {
        var opens = 0
        val access = mutableStateOf(StorageAccess.Ask)
        setContent { AccessOpenEffect(access.value) { opens++ } }
        waitForIdle()
        assertEquals(0, opens)
        access.value = StorageAccess.Partial
        waitForIdle()
        assertEquals(1, opens)
        access.value = StorageAccess.Granted
        waitForIdle()
        assertEquals(2, opens)
    }
}

@Composable
private fun StorageGateScope.FrameTargets() {
    Column(Modifier.testTag("content")) {
        repeat(3) { Box(Modifier.size(40.dp).gateFrame(it)) }
    }
}
