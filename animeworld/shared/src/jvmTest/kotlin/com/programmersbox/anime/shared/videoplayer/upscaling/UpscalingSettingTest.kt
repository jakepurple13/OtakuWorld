package com.programmersbox.anime.shared.videoplayer.upscaling

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class UpscalingSettingTest {
    @Test
    fun noneShowsReasonAndOff() = runComposeUiTest {
        var changed = false
        setContent {
            MaterialTheme {
                UpscalingSettingContent(Upscaling.Anime4k, UpscalingSupport.None, false, onModeChange = { changed = true })
            }
        }
        onNodeWithText("This computer can't run upscaling, so it stays off.").assertExists()
        onNodeWithText("Off").assertIsSelected()
        onNodeWithText("FSR").assertIsNotEnabled()
        onNodeWithText("Off").assertIsNotEnabled()
        onNodeWithText("Off").performClick()
        assertFalse(changed)
    }

    @Test
    fun fsrOnlyCoercesSavedAnime4k() = runComposeUiTest {
        setContent {
            MaterialTheme {
                UpscalingSettingContent(Upscaling.Anime4k, UpscalingSupport.FsrOnly, false, onModeChange = {})
            }
        }
        onNodeWithText("FSR").assertIsSelected()
        onNodeWithText("Light GPU cost").assertExists()
    }

    @Test
    fun fsrOnlyDisablesAnime4kOnly() = runComposeUiTest {
        setContent {
            MaterialTheme {
                UpscalingSettingContent(Upscaling.Off, UpscalingSupport.FsrOnly, false, onModeChange = {})
            }
        }
        onNodeWithText("FSR").assertIsEnabled()
        onNodeWithText("Anime4K").assertIsNotEnabled()
    }

    @Test
    fun infoSwapsWithMode() = runComposeUiTest {
        var mode by mutableStateOf(Upscaling.Fsr)
        setContent {
            MaterialTheme {
                UpscalingSettingContent(mode, UpscalingSupport.Full, false, onModeChange = {})
            }
        }
        onNodeWithText("Light GPU cost").assertExists()
        onNodeWithText(Upscaling.Fsr.description).assertExists()
        mode = Upscaling.Anime4k
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        onNodeWithText("Heavy GPU cost").assertExists()
    }

    @Test
    fun phoneWarningOnlyOnPhone() = runComposeUiTest {
        var phone by mutableStateOf(true)
        setContent {
            MaterialTheme {
                UpscalingSettingContent(Upscaling.Anime4k, UpscalingSupport.Full, phone, onModeChange = {})
            }
        }
        onNodeWithText("Uses more battery and can drop frames on older phones.").assertExists()
        phone = false
        waitForIdle()
        onNodeWithText("Uses more battery and can drop frames on older phones.").assertDoesNotExist()
    }
}
