package com.programmersbox.novel.shared.reader

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalAnimationApi::class)
class ReaderBarsTest {
    @Test
    fun `the padding is the size of the bars with their insets`() = runComposeUiTest {
        val insets = WindowInsets(top = 24.dp, bottom = 48.dp)
        var measured = PaddingValues()
        var expected = PaddingValues()
        setContent {
            MaterialTheme {
                expected = barPadding(insets)
                Scaffold(
                    topBar = { ReaderTopBar("Chapter 1", onSettingsClick = {}, showBlur = false, windowInsets = insets.only(WindowInsetsSides.Top)) },
                    bottomBar = {
                        FloatingBottomBar(
                            onPageSelectClick = {}, onNextChapter = {}, onPreviousChapter = {}, onChapterShow = {},
                            chapterNumber = "1", chapterCount = "2", currentPage = 1, pages = 1, showBlur = false,
                            isAmoledMode = false, previousButtonEnabled = true, nextButtonEnabled = true,
                            modifier = Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom)).padding(FloatingBarMargin),
                        )
                    },
                ) { measured = it }
            }
        }
        waitForIdle()
        assertEquals(24.dp + 64.dp, expected.calculateTopPadding())
        assertEquals(measured.calculateTopPadding(), expected.calculateTopPadding())
        assertEquals(measured.calculateBottomPadding(), expected.calculateBottomPadding())
    }

    private fun ComposeUiTest.showPage(text: String, onClick: () -> Unit) = setContent {
        MaterialTheme {
            Box(Modifier.size(400.dp, 600.dp).testTag("page")) {
                ChapterPage(
                    text = text,
                    textSize = 16.sp,
                    barPadding = PaddingValues(top = 64.dp, bottom = 112.dp),
                    scrollState = rememberScrollState(),
                    isLastChapter = false,
                    onClick = onClick,
                    recap = {},
                )
            }
        }
    }

    @Test
    fun `a tap where a hidden bar was brings the bars back`() = runComposeUiTest {
        var barsShown = false
        showPage("It was a dark night. ".repeat(500)) { barsShown = !barsShown }

        onNodeWithTag("page").performTouchInput { click(Offset(centerX, 10.dp.toPx())) }
        assertTrue(barsShown, "The top strip ignored the tap")

        barsShown = false
        repeat(40) { onNodeWithTag("page").performTouchInput { swipeUp(durationMillis = 50) } }
        waitForIdle()
        onNodeWithTag("page").performTouchInput { click(Offset(centerX, height - 10.dp.toPx())) }
        assertTrue(barsShown, "The bottom strip ignored the tap")
    }

    @Test
    fun `a tap below a short chapter brings the bars back`() = runComposeUiTest {
        var barsShown = false
        showPage("It was a dark night") { barsShown = !barsShown }
        onNodeWithTag("page").performTouchInput { click(Offset(centerX, height - 10.dp.toPx())) }
        assertTrue(barsShown)
    }

    @Test
    fun `text starts below the bar`() = runComposeUiTest {
        showPage("It was a dark night") {}
        val top = onNodeWithText("It was a dark night", useUnmergedTree = true).getUnclippedBoundsInRoot().top
        assertEquals(68.dp, top)
    }

    private fun ComposeUiTest.showBar(onSettingsClick: (() -> Unit)?) = setContent {
        MaterialTheme { ReaderTopBar(currentChapter = "Chapter 1", onSettingsClick = onSettingsClick, showBlur = false) }
    }

    @Test
    fun `the settings button opens the settings`() = runComposeUiTest {
        var opened = 0
        showBar { opened++ }
        onNodeWithContentDescription("Reader settings").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `there is no settings button without settings`() = runComposeUiTest {
        showBar(null)
        onNodeWithText("Chapter 1").assertIsDisplayed()
        onNodeWithContentDescription("Reader settings").assertDoesNotExist()
    }
}
