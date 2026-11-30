package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A Gyan-like zip: ffmpeg under `bin/`, plus files the installer must skip. */
private fun testFfmpegZip(): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        listOf(
            "ffmpeg-7.1.1-essentials_build/bin/ffmpeg" to "ffmpeg",
            "ffmpeg-7.1.1-essentials_build/bin/ffprobe" to "ffprobe",
            "ffmpeg-7.1.1-essentials_build/README.txt" to "readme",
        ).forEach { (name, body) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(body.encodeToByteArray())
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

class FfmpegInstallerTest {
    private val root = createTempDirectory("ffmpeg-installer-test").toFile()
    private val installRoot = File(root, "data/ffmpeg")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer().apply { start() }
    private val zip = testFfmpegZip()

    private fun installer(sha256: String = sha256Hex(zip)) = FfmpegInstaller(
        installRoot = installRoot,
        client = OkHttpClient(),
        scope = scope,
        asset = FfmpegAsset(server.url("/ffmpeg.zip").toString(), sha256, "7.1.1", "1 MB", "ffmpeg"),
    )

    private fun serve(body: ByteArray) = server.enqueue(MockResponse.Builder().body(Buffer().write(body)).build())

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
    fun installsAndMarksExecutable() {
        serve(zip)
        val installer = installer()
        assertEquals(CliInstall.Missing, installer.state.value)
        installer.install()
        waitFor { installer.state.value !is CliInstall.Installing }

        val exe = File(installRoot, "7.1.1/ffmpeg")
        assertEquals(CliInstall.Ready(exe), installer.state.value)
        assertEquals("ffmpeg", exe.readText())
        assertTrue(exe.canExecute())
        assertEquals(setOf("ffmpeg"), File(installRoot, "7.1.1").list()!!.toSet())
        assertEquals(listOf("7.1.1"), installRoot.list()!!.toList())
        assertEquals("/ffmpeg.zip", server.takeRequest().url.encodedPath)
    }

    @Test
    fun checksumMismatchFails() {
        serve(zip + byteArrayOf(1))
        val installer = installer()
        installer.install()
        waitFor { installer.state.value !is CliInstall.Installing }

        assertEquals(CliInstall.Failed("Download failed: checksum mismatch"), installer.state.value)
        assertTrue(installRoot.list().orEmpty().isEmpty())
    }

    @Test
    fun retryAfterFailureSucceeds() {
        server.enqueue(MockResponse.Builder().code(500).build())
        val installer = installer()
        installer.install()
        waitFor { installer.state.value !is CliInstall.Installing }
        assertEquals(CliInstall.Failed("Download failed: HTTP 500"), installer.state.value)

        serve(zip)
        installer.install()
        waitFor { installer.state.value !is CliInstall.Installing }
        assertEquals(CliInstall.Ready(File(installRoot, "7.1.1/ffmpeg")), installer.state.value)
    }

    @Test
    fun reinstallsAfterTheFileWasRemoved() {
        serve(zip)
        serve(zip)
        val installer = installer()
        installer.install()
        waitFor { installer.state.value !is CliInstall.Installing }
        val exe = File(installRoot, "7.1.1/ffmpeg")
        assertEquals(CliInstall.Ready(exe), installer.state.value)

        exe.delete()
        installer.install()
        waitFor { installer.state.value !is CliInstall.Installing }

        assertEquals(CliInstall.Ready(exe), installer.state.value)
        assertTrue(exe.isFile)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun deleteReturnsToMissing() {
        File(installRoot, "7.1.1").mkdirs()
        File(installRoot, "7.1.1/ffmpeg").writeText("ffmpeg")
        val installer = installer()
        assertEquals(CliInstall.Ready(File(installRoot, "7.1.1/ffmpeg")), installer.state.value)

        installer.delete()

        assertEquals(CliInstall.Missing, installer.state.value)
        assertTrue(installRoot.list().orEmpty().isEmpty())
    }

    @Test
    fun assetTable() {
        assertEquals("ffmpeg.exe", ffmpegAsset("Windows 11", "aarch64")!!.exeName)
        assertEquals("ffmpeg.exe", ffmpegAsset("Windows 10", "amd64")!!.exeName)
        assertEquals("ffmpeg", ffmpegAsset("Mac OS X", "aarch64")!!.exeName)
        assertEquals("ffmpeg", ffmpegAsset("Mac OS X", "x86_64")!!.exeName)
        assertEquals("ffmpeg", ffmpegAsset("Linux", "amd64")!!.exeName)
        assertEquals("ffmpeg", ffmpegAsset("Linux", "aarch64")!!.exeName)
        assertNull(ffmpegAsset("SunOS", "sparc"))
        assertNull(ffmpegAsset("Linux", "x86"))
        assertNull(FfmpegInstaller(installRoot, OkHttpClient(), scope, asset = null).asset)
        assertEquals(CliInstall.NotNeeded, FfmpegInstaller(installRoot, OkHttpClient(), scope, asset = null).state.value)
    }
}
