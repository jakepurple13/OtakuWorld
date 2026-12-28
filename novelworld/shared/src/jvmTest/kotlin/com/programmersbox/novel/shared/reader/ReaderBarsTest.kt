package com.programmersbox.novel.shared.reader

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalAnimationApi::class)
class ReaderBarsTest {
    @Test
    fun `text starts below the bar and stays put when the bar hides`() = runComposeUiTest {
        var showBar by mutableStateOf(true)
        setContent {
            Scaffold(topBar = { if (showBar) Box(Modifier.fillMaxWidth().height(64.dp)) }) { p ->
                Text("It was a dark night", Modifier.padding(rememberBarPadding(p)))
            }
        }
        val textTop = { onNodeWithText("It was a dark night").getUnclippedBoundsInRoot().top }

        waitForIdle()
        assertEquals(64.dp, textTop())

        showBar = false
        waitForIdle()
        assertEquals(64.dp, textTop())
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
