package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/** A pinned ffmpeg build zip holding [exeName] somewhere inside. */
data class FfmpegAsset(val url: String, val sha256: String, val version: String, val sizeLabel: String, val exeName: String)

private fun martinRiedl(path: String, sha256: String, sizeLabel: String) = FfmpegAsset(
    "https://ffmpeg.martin-riedl.de/download/$path/ffmpeg.zip", sha256, path.substringAfterLast('/'), sizeLabel, "ffmpeg",
)

/** The ffmpeg build for [osName] (`os.name`) and [arch] (`os.arch`), or null when there is none. */
fun ffmpegAsset(osName: String, arch: String): FfmpegAsset? {
    val arm = arch == "aarch64" || arch == "arm64"
    val x64 = arch == "amd64" || arch == "x86_64"
    return when {
        // Windows on arm64 runs the x64 build under emulation.
        osName.startsWith("Windows") -> FfmpegAsset(
            "https://github.com/GyanD/codexffmpeg/releases/download/7.1.1/ffmpeg-7.1.1-essentials_build.zip",
            "04861d3339c5ebe38b56c19a15cf2c0cc97f5de4fa8910e4d47e5e6404e4a2d4", "7.1.1", "92 MB", "ffmpeg.exe",
        )
        osName.startsWith("Mac") && arm ->
            martinRiedl("macos/arm64/1795207104_9.1", "1f66e9a690a7f1c9e60b012379f8869c11818d1797f45b21dbb2f2564ba61ae1", "29 MB")
        osName.startsWith("Mac") && x64 ->
            martinRiedl("macos/amd64/1795212433_9.1", "35b3d82cccc2c1d644d49d15f5e57eb913a08ef68f798042c90eecec62c51f1e", "34 MB")
        osName == "Linux" && x64 ->
            martinRiedl("linux/amd64/1795205506_9.1", "707d4fa675932cc310e39e1506ac9224049786119689e345fed1c453a8a0896e", "34 MB")
        osName == "Linux" && arm ->
            martinRiedl("linux/arm64/1795204341_9.1", "e42242dd20b01cf9fe6cff1902b6e5e72be07c2b551d95abc8f332cdb0ff7d86", "29 MB")
        else -> null
    }
}

/**
 * Downloads a pinned ffmpeg build into `<installRoot>/<version>/<exeName>`. The zip goes to `<version>.zip.part`,
 * is checked against its sha256, and the executable is extracted into `<version>.tmp/`, which is renamed into place.
 */
class FfmpegInstaller(
    private val installRoot: File,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    /** The zip to install, or null when this computer has no build (the user installs ffmpeg). */
    val asset: FfmpegAsset? = ffmpegAsset(System.getProperty("os.name"), System.getProperty("os.arch")),
) {
    private val lock = Any()
    private var job: Job? = null

    private val _state = MutableStateFlow(
        when {
            asset == null -> CliInstall.NotNeeded
            installedExe(asset).isFile -> CliInstall.Ready(installedExe(asset))
            else -> CliInstall.Missing
        }
    )
    val state: StateFlow<CliInstall> = _state.asStateFlow()

    private fun installedExe(asset: FfmpegAsset) = File(File(installRoot, asset.version), asset.exeName)

    /**
     * Starts a download unless one is running or ffmpeg is already installed; after a failure this retries.
     * A Ready file that was removed from disk counts as missing.
     */
    fun install() {
        synchronized(lock) {
            val asset = asset ?: return
            if (job?.isActive == true || (_state.value as? CliInstall.Ready)?.file?.isFile == true) return
            _state.value = CliInstall.Installing(0f)
            job = scope.launch(Dispatchers.IO) { run(asset, currentCoroutineContext()[Job]) }
        }
    }

    /** Removes the downloaded ffmpeg; does nothing while a download is running. */
    fun delete() {
        synchronized(lock) {
            val asset = asset ?: return
            if (job?.isActive == true) return
            File(installRoot, asset.version).deleteRecursively()
            _state.value = CliInstall.Missing
        }
    }

    private suspend fun run(asset: FfmpegAsset, self: Job?) {
        val part = File(installRoot, asset.version + ".zip.part")
        val tmp = File(installRoot, asset.version + ".tmp")
        val target = File(installRoot, asset.version)
        var result: CliInstall = CliInstall.Missing
        try {
            installRoot.mkdirs()
            val sha256 = downloadVerified(client, asset.url, part) { _state.value = CliInstall.Installing(it) }
            if (sha256 != asset.sha256) throw IOException("checksum mismatch")
            if (!tmp.deleteRecursively()) throw IOException("Couldn't clear ${tmp.name}")
            tmp.mkdirs()
            val exe = File(tmp, asset.exeName)
            extract(part, asset.exeName, exe)
            if (!exe.isFile) throw IOException("${asset.exeName} missing from the download")
            if (!exe.setExecutable(true)) throw IOException("Couldn't make ${asset.exeName} executable")
            currentCoroutineContext().ensureActive()
            moveIntoPlace(tmp, target) { from, to -> from.renameTo(to) }
            result = CliInstall.Ready(installedExe(asset))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            result = CliInstall.Failed("Download failed: " + (e.message ?: e::class.simpleName))
        } finally {
            part.delete()
            tmp.deleteRecursively()
            // Cleared together with the final state, so install() right after a failure starts a retry.
            synchronized(lock) {
                _state.value = result
                if (job === self) job = null
            }
        }
    }

    /** Copies the first entry whose last path segment is [exeName] to [out]; the entry's path is never used. */
    private suspend fun extract(zip: File, exeName: String, out: File) {
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                currentCoroutineContext().ensureActive()
                if (!entry.isDirectory && entry.name.substringAfterLast('/') == exeName) {
                    out.outputStream().use { input.copyTo(it) }
                    return
                }
            }
        }
    }
}
