package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.io.File

/**
 * The subtitle tools on this computer. Each tool gets an install method (Homebrew on a Mac that has it, else a
 * pinned download when there is one for this computer, else manual); [installAll] installs the missing ones in order.
 */
class DesktopSubtitleSetup(
    private val scope: CoroutineScope,
    override val os: GuideOs,
    private val brew: Homebrew?,
    private val findFfmpeg: suspend () -> File?,
    private val ffmpegInstaller: FfmpegInstaller?,
    private val findWhisper: suspend () -> File?,
    private val whisperInstaller: WhisperCliInstaller?,
    private val model: StateFlow<ModelSummary>,
    private val downloadModel: suspend ((Float) -> Unit) -> Unit,
) : SubtitleSetup {

    private val useBrew = brew != null && os == GuideOs.Mac
    private val ffmpegMethod = when {
        useBrew -> InstallMethod.Homebrew("ffmpeg")
        ffmpegInstaller?.asset != null -> InstallMethod.Download(ffmpegInstaller.asset.sizeLabel)
        else -> InstallMethod.Manual
    }
    private val whisperMethod = when {
        useBrew -> InstallMethod.Homebrew("whisper-cpp")
        whisperInstaller?.asset != null -> InstallMethod.Download(whisperInstaller.asset.sizeLabel)
        else -> InstallMethod.Manual
    }

    private val lock = Any()
    private var run: Job? = null

    /** True while an [installAll] run is going; [installAll] does nothing until it ends. */
    internal val installing: Boolean get() = synchronized(lock) { run?.isActive == true }
    private val states = mutableMapOf<SetupTool, ToolState>(
        SetupTool.Ffmpeg to ToolState.Missing,
        SetupTool.WhisperCli to ToolState.Missing,
        SetupTool.Model to (modelState(model.value) ?: ToolState.Missing),
    )

    private val _tools = MutableStateFlow(build())
    override val tools: StateFlow<List<ToolStatus>> = _tools.asStateFlow()

    init {
        scope.launch { model.collect { summary -> found(SetupTool.Model, modelState(summary)) } }
        recheck()
    }

    override fun installAll() {
        synchronized(lock) {
            if (run?.isActive == true) return
            run = scope.launch {
                for (status in tools.value) {
                    val current = synchronized(lock) { states.getValue(status.tool) }
                    if (current is ToolState.Ready || status.method == InstallMethod.Manual) continue
                    val result = try {
                        install(status.tool, status.method)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ToolState.Failed(e.message ?: e::class.simpleName.orEmpty())
                    }
                    set(status.tool, result)
                }
                lookUp()
            }
        }
    }

    override fun recheck() {
        scope.launch { lookUp() }
    }

    private suspend fun lookUp() {
        found(SetupTool.Ffmpeg, findFfmpeg()?.let { ToolState.Ready(it.path) })
        found(SetupTool.WhisperCli, findWhisper()?.let { ToolState.Ready(it.path) })
        found(SetupTool.Model, modelState(model.value))
    }

    /** Installs [tool]; returns its state afterwards. */
    private suspend fun install(tool: SetupTool, method: InstallMethod): ToolState = when (method) {
        is InstallMethod.Homebrew -> {
            set(tool, ToolState.Installing(null))
            brew!!.install(method.formula).getOrThrow()
            val file = if (tool == SetupTool.Ffmpeg) findFfmpeg() else findWhisper()
            file?.let { ToolState.Ready(it.path) } ?: ToolState.Missing
        }
        is InstallMethod.Download -> when (tool) {
            SetupTool.Ffmpeg -> download(tool, ffmpegInstaller!!.state) { ffmpegInstaller.install() }
            SetupTool.WhisperCli -> download(tool, whisperInstaller!!.state) { whisperInstaller.install() }
            SetupTool.Model -> {
                set(tool, ToolState.Installing(0f))
                downloadModel { set(tool, ToolState.Installing(it)) }
                ToolState.Ready(MODEL_READY)
            }
        }
        InstallMethod.Manual -> error("Manual tools aren't installed")
    }

    /** Starts an installer and waits for it to finish, mirroring its progress. */
    private suspend fun download(tool: SetupTool, state: StateFlow<CliInstall>, start: () -> Unit): ToolState {
        start()
        val end = state
            .onEach { if (it is CliInstall.Installing) set(tool, ToolState.Installing(it.fraction)) }
            .first { it !is CliInstall.Installing }
        return when (end) {
            is CliInstall.Ready -> ToolState.Ready(end.file.path)
            is CliInstall.Failed -> ToolState.Failed(end.message)
            else -> ToolState.Missing
        }
    }

    private fun set(tool: SetupTool, state: ToolState) = synchronized(lock) {
        states[tool] = state
        _tools.value = build()
    }

    /** A lookup result: Ready when found; otherwise an install in progress or its failure stays shown. */
    private fun found(tool: SetupTool, ready: ToolState?) = synchronized(lock) {
        val current = states.getValue(tool)
        states[tool] = ready ?: if (current is ToolState.Installing || current is ToolState.Failed) current else ToolState.Missing
        _tools.value = build()
    }

    private fun modelState(summary: ModelSummary): ToolState? = if (summary.downloaded) ToolState.Ready(MODEL_READY) else null

    /** Call with [lock] held, except from the constructor. */
    private fun build(): List<ToolStatus> {
        val summary = model.value
        return listOf(
            ToolStatus(SetupTool.Ffmpeg, "ffmpeg", states.getValue(SetupTool.Ffmpeg), ffmpegMethod),
            ToolStatus(SetupTool.WhisperCli, "whisper-cli", states.getValue(SetupTool.WhisperCli), whisperMethod),
            ToolStatus(SetupTool.Model, "${summary.name} model", states.getValue(SetupTool.Model), InstallMethod.Download(summary.sizeLabel)),
        )
    }

    private companion object {
        const val MODEL_READY = "Downloaded"
    }
}
