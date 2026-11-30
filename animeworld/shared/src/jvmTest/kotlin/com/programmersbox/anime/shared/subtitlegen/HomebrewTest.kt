package com.programmersbox.anime.shared.subtitlegen

import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomebrewTest {

    @Test
    fun findsBrewByAbsolutePath() {
        val dir = createTempDirectory("brew").toFile()
        try {
            val missing = File(dir, "missing")
            val notExec = File(dir, "notexec").apply { writeText("x"); setExecutable(false) }
            val exec = File(dir, "brew").apply { writeText("x"); setExecutable(true) }
            assertEquals(exec, findBrew(listOf(missing, notExec, exec)))
            assertNull(findBrew(listOf(missing, notExec)))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun installRunsBrewInstall() = runBlocking {
        val brew = File("/fake/brew")
        val calls = mutableListOf<List<String>>()
        val result = Homebrew(brew) { args, _ -> calls += args; 0 }.install("ffmpeg")
        assertTrue(result.isSuccess)
        assertEquals(listOf(listOf(brew.path, "install", "ffmpeg")), calls)
    }

    @Test
    fun failureCarriesLastLine() = runBlocking {
        val line = "Error: Another active Homebrew process is already in progress."
        val result = Homebrew(File("/fake/brew")) { _, onLine ->
            onLine("==> Fetching ffmpeg")
            onLine(line)
            onLine("  ")
            1
        }.install("ffmpeg")
        val error = result.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(line, error.message)
    }
}
