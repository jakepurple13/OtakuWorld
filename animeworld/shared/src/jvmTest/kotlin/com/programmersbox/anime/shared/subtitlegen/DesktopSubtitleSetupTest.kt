package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSubtitleSetupTest {
    private val root = createTempDirectory("subtitle-setup-test").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<String>()
    private val order = CopyOnWriteArrayList<String>()
    private val model = MutableStateFlow(ModelSummary("Small", false, "466 MB", translatesWell = true, englishOnly = false))
    private val ffmpegZip = ffmpegZip()
    private val whisperZip = testWhisperZip()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += path
                if ("ffmpeg" in path) order += "ffmpeg"
                val body = if ("ffmpeg" in path) ffmpegZip else whisperZip
                return MockResponse.Builder().body(Buffer().write(body)).build()
            }
        }
        server.start()
    }

    private fun ffmpegInstaller(withAsset: Boolean = true) = FfmpegInstaller(
        installRoot = File(root, "ffmpeg"),
        client = OkHttpClient(),
        scope = scope,
        asset = if (withAsset) FfmpegAsset(server.url("/ffmpeg.zip").toString(), sha256Hex(ffmpegZip), "9.1", "29 MB", "ffmpeg") else null,
    )

    private fun whisperInstaller(withAsset: Boolean) = WhisperCliInstaller(
        installRoot = File(root, "whisper-cli"),
        client = OkHttpClient(),
        scope = scope,
        isWindows = withAsset,
        arch = "amd64",
        baseUrl = server.url("/").toString(),
        asset = if (withAsset) testWhisperAsset(whisperZip) else null,
    )

    /** Records each `brew install`; a formula in [failures] prints its lines and exits 1. */
    private inner class FakeBrewRunner(
        val gate: CompletableDeferred<Unit>? = null,
        val failures: Map<String, List<String>> = emptyMap(),
    ) : CommandRunner {
        val installed = CopyOnWriteArrayList<String>()
        override suspend fun run(args: List<String>, onLine: (String) -> Unit): Int {
            val formula = args.last()
            order += formula
            gate?.await()
            failures[formula]?.let { lines -> lines.forEach(onLine); return 1 }
            installed += formula
            return 0
        }
    }

    private fun setup(
        os: GuideOs,
        brew: Homebrew? = null,
        findFfmpeg: suspend () -> File? = { null },
        ffmpegInstaller: FfmpegInstaller? = null,
        findWhisper: suspend () -> File? = { null },
        whisperInstaller: WhisperCliInstaller? = null,
        downloadModel: suspend ((Float) -> Unit) -> Unit = { progress ->
            order += "model"
            progress(0.5f)
            model.update { it.copy(downloaded = true) }
        },
    ) = DesktopSubtitleSetup(
        scope = scope,
        os = os,
        brew = brew,
        findFfmpeg = findFfmpeg,
        ffmpegInstaller = ffmpegInstaller,
        findWhisper = findWhisper,
        whisperInstaller = whisperInstaller,
        model = model,
        downloadModel = downloadModel,
    )

    private fun SubtitleSetup.state(tool: SetupTool) = tools.value.first { it.tool == tool }.state
    private fun SubtitleSetup.method(tool: SetupTool) = tools.value.first { it.tool == tool }.method

    private fun waitFor(block: () -> Boolean) = runBlocking {
        withTimeout(10_000) { while (!block()) delay(20) }
    }

    @AfterTest
    fun cleanup() {
        scope.cancel()
        server.close()
        root.deleteRecursively()
    }

    @Test
    fun macWithBrewUsesHomebrew() {
        val setup = setup(GuideOs.Mac, brew = Homebrew(File("/fake/brew"), FakeBrewRunner()), ffmpegInstaller = ffmpegInstaller())
        assertEquals(listOf(SetupTool.Ffmpeg, SetupTool.WhisperCli, SetupTool.Model), setup.tools.value.map { it.tool })
        assertEquals(listOf("ffmpeg", "whisper-cli", "Small model"), setup.tools.value.map { it.name })
        assertEquals(InstallMethod.Homebrew("ffmpeg"), setup.method(SetupTool.Ffmpeg))
        assertEquals(InstallMethod.Homebrew("whisper-cpp"), setup.method(SetupTool.WhisperCli))
        assertEquals(InstallMethod.Download("466 MB"), setup.method(SetupTool.Model))
        assertEquals(GuideOs.Mac, setup.os)
    }

    @Test
    fun macWithoutBrewMarksWhisperManual() {
        val setup = setup(GuideOs.Mac, ffmpegInstaller = ffmpegInstaller(), whisperInstaller = whisperInstaller(false))
        assertEquals(InstallMethod.Download("29 MB"), setup.method(SetupTool.Ffmpeg))
        assertEquals(InstallMethod.Manual, setup.method(SetupTool.WhisperCli))
        assertEquals(InstallMethod.Download("466 MB"), setup.method(SetupTool.Model))
    }

    @Test
    fun windowsDownloadsBoth() {
        val setup = setup(GuideOs.Windows, ffmpegInstaller = ffmpegInstaller(), whisperInstaller = whisperInstaller(true))
        assertEquals(InstallMethod.Download("29 MB"), setup.method(SetupTool.Ffmpeg))
        assertEquals(InstallMethod.Download("9 MB"), setup.method(SetupTool.WhisperCli))
    }

    @Test
    fun linuxMarksWhisperManual() {
        val setup = setup(GuideOs.Linux, ffmpegInstaller = ffmpegInstaller(), whisperInstaller = whisperInstaller(false))
        assertEquals(InstallMethod.Download("29 MB"), setup.method(SetupTool.Ffmpeg))
        assertEquals(InstallMethod.Manual, setup.method(SetupTool.WhisperCli))
        // No ffmpeg build for this computer either: the user installs it.
        val noBuild = setup(GuideOs.Linux, ffmpegInstaller = ffmpegInstaller(withAsset = false))
        assertEquals(InstallMethod.Manual, noBuild.method(SetupTool.Ffmpeg))
    }

    @Test
    fun installAllRunsInOrderAndSkipsManual() {
        val ffmpeg = ffmpegInstaller()
        var ffmpegReadyBeforeModel = false
        val setup = setup(
            GuideOs.Linux,
            findFfmpeg = { (ffmpeg.state.value as? CliInstall.Ready)?.file },
            ffmpegInstaller = ffmpeg,
            whisperInstaller = whisperInstaller(false),
            downloadModel = {
                ffmpegReadyBeforeModel = ffmpeg.state.value is CliInstall.Ready
                order += "model"
                model.update { it.copy(downloaded = true) }
            },
        )
        setup.installAll()
        waitFor { setup.state(SetupTool.Model) is ToolState.Ready && setup.state(SetupTool.Ffmpeg) is ToolState.Ready }

        assertEquals(listOf("ffmpeg", "model"), order)
        assertTrue(ffmpegReadyBeforeModel)
        assertEquals(ToolState.Ready(File(root, "ffmpeg/9.1/ffmpeg").path), setup.state(SetupTool.Ffmpeg))
        assertEquals(ToolState.Missing, setup.state(SetupTool.WhisperCli))
        assertEquals(listOf("/ffmpeg.zip"), requests)
    }

    @Test
    fun installAllTwiceRunsOnce() {
        val gate = CompletableDeferred<Unit>()
        val runner = FakeBrewRunner(gate)
        var downloads = 0
        val setup = setup(
            GuideOs.Mac,
            brew = Homebrew(File("/fake/brew"), runner),
            findFfmpeg = { if ("ffmpeg" in runner.installed) File("/opt/homebrew/bin/ffmpeg") else null },
            findWhisper = { if ("whisper-cpp" in runner.installed) File("/opt/homebrew/bin/whisper-cli") else null },
            downloadModel = { downloads++; model.update { it.copy(downloaded = true) } },
        )
        setup.installAll()
        waitFor { order.isNotEmpty() }
        assertEquals(ToolState.Installing(null), setup.state(SetupTool.Ffmpeg))
        setup.installAll()
        gate.complete(Unit)
        waitFor { setup.tools.value.all { it.state is ToolState.Ready } }

        assertEquals(listOf("ffmpeg", "whisper-cpp"), order)
        assertEquals(1, downloads)
        assertEquals(ToolState.Ready("/opt/homebrew/bin/ffmpeg"), setup.state(SetupTool.Ffmpeg))
        assertEquals(ToolState.Ready("/opt/homebrew/bin/whisper-cli"), setup.state(SetupTool.WhisperCli))
    }

    @Test
    fun failureContinuesToNextTool() {
        val line = "Error: Another active Homebrew process is already in progress."
        val runner = FakeBrewRunner(failures = mapOf("ffmpeg" to listOf("==> Fetching ffmpeg", line)))
        val setup = setup(
            GuideOs.Mac,
            brew = Homebrew(File("/fake/brew"), runner),
            findWhisper = { if ("whisper-cpp" in runner.installed) File("/opt/homebrew/bin/whisper-cli") else null },
        )
        setup.installAll()
        waitFor { setup.state(SetupTool.Model) is ToolState.Ready }

        assertEquals(listOf("ffmpeg", "whisper-cpp", "model"), order)
        // The final recheck keeps the failure: ffmpeg is still not found.
        waitFor { setup.state(SetupTool.WhisperCli) is ToolState.Ready }
        assertEquals(ToolState.Failed(line), setup.state(SetupTool.Ffmpeg))

        // Installing again retries the failed tool only. Whisper shows Ready before the run's final
        // lookup ends, and installAll is ignored while a run is going, so wait for it to end.
        waitFor { !setup.installing }
        order.clear()
        setup.installAll()
        waitFor { setup.state(SetupTool.Ffmpeg) is ToolState.Failed && order.isNotEmpty() }
        assertEquals(listOf("ffmpeg"), order)
    }

    @Test
    fun recheckFlipsToReady() {
        var ffmpeg: File? = null
        val setup = setup(GuideOs.Linux, findFfmpeg = { ffmpeg }, ffmpegInstaller = ffmpegInstaller())
        waitFor { setup.state(SetupTool.Ffmpeg) == ToolState.Missing }
        ffmpeg = File("/usr/bin/ffmpeg")
        setup.recheck()
        waitFor { setup.state(SetupTool.Ffmpeg) == ToolState.Ready("/usr/bin/ffmpeg") }
        assertFalse(setup.tools.value.canGenerate)
    }

    @Test
    fun canGenerateNeedsFfmpegAndWhisper() {
        val ready = ToolState.Ready("/x")
        fun list(ffmpeg: ToolState, whisper: ToolState, model: ToolState) = listOf(
            ToolStatus(SetupTool.Ffmpeg, "ffmpeg", ffmpeg, InstallMethod.Manual),
            ToolStatus(SetupTool.WhisperCli, "whisper-cli", whisper, InstallMethod.Manual),
            ToolStatus(SetupTool.Model, "Small model", model, InstallMethod.Download("466 MB")),
        )
        assertTrue(list(ready, ready, ToolState.Missing).canGenerate)
        assertFalse(list(ready, ToolState.Missing, ready).canGenerate)
        assertFalse(list(ToolState.Installing(0.5f), ready, ready).canGenerate)
        assertFalse(list(ready, ToolState.Failed("x"), ready).canGenerate)
    }

    private fun ffmpegZip(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("bin/ffmpeg"))
            zip.write("ffmpeg".encodeToByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }
}
