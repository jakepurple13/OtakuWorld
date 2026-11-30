package com.programmersbox.anime.shared.subtitlegen

import java.io.File
import java.io.IOException

/** The first executable `brew` among [candidates], or null when Homebrew isn't installed. */
fun findBrew(
    candidates: List<File> = listOf(File("/opt/homebrew/bin/brew"), File("/usr/local/bin/brew")),
): File? = candidates.firstOrNull { it.isFile && it.canExecute() }

class Homebrew(val brew: File, private val runner: CommandRunner = ProcessCommandRunner) {

    /** Runs `brew install [formula]`; a non-zero exit fails with the last non-blank output line. */
    suspend fun install(formula: String): Result<Unit> {
        var last: String? = null
        val code = runner.run(listOf(brew.path, "install", formula)) { line ->
            if (line.isNotBlank()) last = line
        }
        return if (code == 0) Result.success(Unit)
        else Result.failure(IOException(last ?: "brew exited with code $code"))
    }
}
