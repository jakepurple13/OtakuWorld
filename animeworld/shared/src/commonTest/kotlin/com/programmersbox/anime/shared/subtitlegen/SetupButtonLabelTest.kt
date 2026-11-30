package com.programmersbox.anime.shared.subtitlegen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SetupButtonLabelTest {
    private val download = InstallMethod.Download("12 MB")

    private fun tools(
        whisperMethod: InstallMethod,
        ffmpeg: ToolState = ToolState.Missing,
        model: ToolState = ToolState.Missing,
    ) = listOf(
        ToolStatus(SetupTool.Ffmpeg, "ffmpeg", ffmpeg, download),
        ToolStatus(SetupTool.WhisperCli, "whisper-cli", ToolState.Missing, whisperMethod),
        ToolStatus(SetupTool.Model, "base model", model, download),
    )

    @Test
    fun allMissingAndInstallable() {
        assertEquals("Install everything", setupButtonLabel(tools(InstallMethod.Homebrew("whisper-cpp"))))
    }

    @Test
    fun manualWhisperLeavesTwoOfThree() {
        assertEquals("Install 2 of 3", setupButtonLabel(tools(InstallMethod.Manual)))
    }

    @Test
    fun onlyManualMissingHasNoButton() {
        val ready = ToolState.Ready("/usr/bin/x")
        assertNull(setupButtonLabel(tools(InstallMethod.Manual, ffmpeg = ready, model = ready)))
    }
}
