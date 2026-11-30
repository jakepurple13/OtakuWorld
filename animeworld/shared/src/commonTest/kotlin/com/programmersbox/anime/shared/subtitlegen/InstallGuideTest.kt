package com.programmersbox.anime.shared.subtitlegen

import kotlin.test.Test
import kotlin.test.assertTrue

class InstallGuideTest {
    private fun commands(os: GuideOs) = installGuide(os).mapNotNull { it.command }

    @Test
    fun macInstallsBothWithHomebrew() {
        assertTrue("brew install ffmpeg whisper-cpp" in commands(GuideOs.Mac))
    }

    @Test
    fun windowsInstallsFfmpegWithWinget() {
        assertTrue("winget install Gyan.FFmpeg" in commands(GuideOs.Windows))
    }

    @Test
    fun linuxBuildsWhisperFromSource() {
        assertTrue(commands(GuideOs.Linux).any { it.startsWith("git clone https://github.com/ggml-org/whisper.cpp") })
    }
}
