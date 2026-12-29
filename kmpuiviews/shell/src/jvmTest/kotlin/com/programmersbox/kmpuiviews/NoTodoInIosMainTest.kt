package com.programmersbox.kmpuiviews

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `TODO()` and `error("No iOS ...")` crash the app when they are reached, so no iosMain source set may have one. */
class NoTodoInIosMainTest {

    /** The first folder with the settings script, going up from this module. Gradle and the IDE both start inside the repository. */
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").exists() }
        ?: error("No settings.gradle.kts above ${File("").absolutePath}")

    private val iosSources = root.walkTopDown()
        .onEnter { it == root || (!it.name.startsWith(".") && it.name != "build") }
        .filter { it.extension == "kt" && "/src/iosMain/" in it.invariantSeparatorsPath }
        .toList()

    private val unfinished = Regex("""\bTODO\s*\(|\berror\s*\(\s*"No iOS""")

    /** The line without its comment, so a note about TODO() isn't taken for a call. */
    private fun String.code() = trimStart().takeUnless { it.startsWith("*") || it.startsWith("/*") }.orEmpty().substringBefore("//")

    @Test
    fun `the scan finds the modules it is meant to check`() {
        val modules = iosSources.map { it.relativeTo(root).invariantSeparatorsPath.substringBefore("/src/iosMain/") }.toSet()
        val expected = setOf("kmpuiviews", "kmpuiviews/shell", "sharedcomponents", "mangaworld/shared", "animeworld/shared", "novelworld/shared")

        assertTrue(modules.containsAll(expected), "Scanned $root and found only $modules")
    }

    @Test
    fun `no iosMain source has an unfinished call`() {
        val found = iosSources.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                "${file.relativeTo(root).invariantSeparatorsPath}:${index + 1}".takeIf { unfinished.containsMatchIn(line.code()) }
            }
        }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `the pattern matches calls and nothing else`() {
        val matched = listOf(
            "    TODO(\"Not yet implemented\")",
            "fun a() = TODO()",
            "error(\"No iOS implementation\")",
            "// TODO: write this",
            " * Calls TODO() on purpose.",
            "val x = 1 // was TODO()",
            "error(\"Failed to encode\")",
        ).filter { unfinished.containsMatchIn(it.code()) }

        assertEquals(3, matched.size, "$matched")
    }
}
