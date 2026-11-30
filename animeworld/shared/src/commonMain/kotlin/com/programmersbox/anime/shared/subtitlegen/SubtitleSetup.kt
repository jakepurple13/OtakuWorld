package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.flow.StateFlow

enum class SetupTool { Ffmpeg, WhisperCli, Model }

/** How the app can install a tool on this computer. */
sealed interface InstallMethod {
    data class Download(val sizeLabel: String) : InstallMethod
    data class Homebrew(val formula: String) : InstallMethod
    /** The app can't install it; the user follows the guide. */
    data object Manual : InstallMethod
}

sealed interface ToolState {
    data object Missing : ToolState
    /** [fraction] is null when progress is unknown (Homebrew). */
    data class Installing(val fraction: Float?) : ToolState
    data class Ready(val location: String) : ToolState
    data class Failed(val message: String) : ToolState
}

data class ToolStatus(val tool: SetupTool, val name: String, val state: ToolState, val method: InstallMethod)

enum class GuideOs { Mac, Windows, Linux }

/** The tools subtitle generation needs, and installing them. */
interface SubtitleSetup {
    /** Always ffmpeg, whisper-cli and the model, in that order. */
    val tools: StateFlow<List<ToolStatus>>
    val os: GuideOs

    /** Installs every tool that isn't ready and can be installed, one at a time; does nothing while a run is active. */
    fun installAll()

    /** Looks the tools up again. */
    fun recheck()
}

/** Generating needs ffmpeg and whisper-cli; the model can still download on the first run. */
val List<ToolStatus>.canGenerate: Boolean
    get() = listOf(SetupTool.Ffmpeg, SetupTool.WhisperCli).all { tool -> any { it.tool == tool && it.state is ToolState.Ready } }
