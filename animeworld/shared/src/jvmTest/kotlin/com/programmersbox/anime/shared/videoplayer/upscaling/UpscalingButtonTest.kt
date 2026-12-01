package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class UpscalingButtonTest {
    @Test
    fun hiddenWhenUnsupported() = runComposeUiTest {
        setContent {
            MaterialTheme {
                UpscalingButton(Upscaling.Off, UpscalingSupport.None, false, {}, {}, {})
            }
        }
        onAllNodes(hasContentDescription("Upscaling", substring = true)).assertCountEquals(0)
    }

    @Test
    fun descriptionNamesMode() = runComposeUiTest {
        setContent {
            MaterialTheme {
                UpscalingButton(Upscaling.Fsr, UpscalingSupport.Full, false, {}, {}, {})
            }
        }
        onNodeWithContentDescription("Upscaling: FSR").assertExists()
    }

    @Test
    fun anime4kDisabledWhenFsrOnly() = runComposeUiTest {
        setContent {
            MaterialTheme {
                UpscalingButton(Upscaling.Off, UpscalingSupport.FsrOnly, false, {}, {}, {})
            }
        }
        onNodeWithContentDescription("Upscaling: Off").performClick()
        onNodeWithText("Anime4K").assertIsNotEnabled()
        onNodeWithText("This computer can't run Anime4K.").assertExists()
    }

    @Test
    fun pickingCallsBack() = runComposeUiTest {
        var picked: Upscaling? = null
        setContent {
            MaterialTheme {
                UpscalingButton(Upscaling.Off, UpscalingSupport.Full, false, { picked = it }, {}, {})
            }
        }
        onNodeWithContentDescription("Upscaling: Off").performClick()
        onNodeWithText("FSR").performClick()
        assertEquals(Upscaling.Fsr, picked)
    }

    @Test
    fun openChangeReported() = runComposeUiTest {
        val events = mutableListOf<Boolean>()
        setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        UpscalingButton(Upscaling.Off, UpscalingSupport.Full, false, {}, {}, { events += it })
                    }
                }
            }
        }
        onNodeWithContentDescription("Upscaling: Off").performClick()
        assertEquals(listOf(true), events)
        onAllNodes(isRoot())[0].performMouseInput { click(topLeft + androidx.compose.ui.geometry.Offset(2f, 2f)) }
        waitForIdle()
        assertEquals(listOf(true, false), events)
    }
}
