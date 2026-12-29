package com.programmersbox.novel.shared.reader

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalAnimationApi::class)
class ReaderBarsTest {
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
