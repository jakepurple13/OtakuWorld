package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChangelogParserTest {
    private val versions = ChangelogParser.parse(
        javaClass.getResource("/releasenotes/CHANGELOG.fixture.md")!!.readText()
    )

    @Test
    fun versionsInFileOrder() {
        assertEquals(listOf("Unreleased", "33.1.0", "33.0.0"), versions.map { it.name })
        assertNull(versions[0].date)
        assertEquals(LocalDate(2026, 11, 12), versions[1].date)
    }

    @Test
    fun countsMatchFile() {
        assertEquals(listOf(8, 3, 11), versions.map { it.highlights.size })
        assertEquals(listOf(124, 9, 201), versions.map { v -> v.entries.count { it.kind != ChangeKind.Other } })
        assertEquals(listOf(0, 0, 1), versions.map { v -> v.entries.count { it.kind == ChangeKind.Other } })
    }

    @Test
    fun firstEntryFields() {
        val e = versions[0].entries.first()
        assertEquals(ChangelogApp.Shared, e.app)
        assertEquals(ChangelogPlatform.All, e.platform)
        assertEquals(ChangeKind.New, e.kind)
        assertTrue(e.body.text.startsWith("**Exceptions screen redesigned:** errors are grouped by day"))
        assertTrue(e.body.text.endsWith("keyboard shortcuts and a right-click menu"))
        assertEquals(listOf(2740, 2742), e.body.prs)
    }

    @Test
    fun nestedBulletsCollectedWithPrs() {
        val e = versions[0].entries.first { it.body.text.startsWith("**Settings screens overhaul**") }
        assertEquals(5, e.body.nested.size)
        assertTrue(e.body.nested[0].startsWith("Details and Player settings moved into **Content & Reading**"))
        assertTrue(2764 in e.body.prs)
    }

    @Test
    fun notesJoinedAcrossLines() {
        assertEquals(2, versions[0].notes.size)
        assertTrue(versions[0].notes[0].startsWith("**Upgrade note:** this release moves the local databases forward"))
        assertFalse(versions[0].notes[1].contains("]("))
    }

    @Test
    fun platformAndKindHeadings() {
        val v = versions[0]
        assertTrue(v.entries.any { it.platform == ChangelogPlatform.Android && it.app == ChangelogApp.Shared })
        assertTrue(v.entries.any { it.platform == ChangelogPlatform.Desktop })
        assertTrue(v.entries.any { it.kind == ChangeKind.UnderTheHood && it.platform == ChangelogPlatform.All })
        assertTrue(versions[2].entries.any { it.kind == ChangeKind.Removed })
    }

    @Test
    fun paragraphBecomesOtherEntry() {
        val e = versions[2].entries.single { it.kind == ChangeKind.Other }
        assertEquals(ChangelogApp.NovelWorld, e.app)
        assertEquals(ChangelogPlatform.Android, e.platform)
        assertEquals(
            "No user-facing app-specific changes. Shared logic moved into the new `:novelworld:shared` module",
            e.body.text
        )
        assertEquals(listOf(2505), e.body.prs)
    }

    @Test
    fun inlineLinksBecomeText() {
        val v = ChangelogParser.parse(
            "## [1.0.0] - 2026-01-01\n\n## Shared (all apps)\n\n### All Platforms\n\n#### Bug Fixes\n\n- See [the docs](https://x.y/z) now\n  ([#1](https://github.com/a/b/pull/1))\n"
        )
        assertEquals("See the docs now", v.single().entries.single().body.text)
    }

    @Test
    fun mixedTrailingGroupStripsCommitLinksButKeepsOnlyPrs() {
        val v = ChangelogParser.parse(
            "## [1.0.0] - 2026-01-01\n\n## Shared (all apps)\n\n### All Platforms\n\n#### Bug Fixes\n\n- Bump Kotlin ([#2573](https://github.com/a/b/pull/2573), [e850dba7e](https://github.com/a/b/commit/e850dba7e), [#2525](https://github.com/a/b/pull/2525))\n"
        )
        val body = v.single().entries.single().body
        assertEquals("Bump Kotlin", body.text)
        assertEquals(listOf(2573, 2525), body.prs)
    }

    @Test
    fun emptyAndGarbageInput() {
        assertEquals(emptyList(), ChangelogParser.parse(""))
        assertEquals(emptyList(), ChangelogParser.parse("<!DOCTYPE html><html>404: Not Found</html>"))
    }

    @Test
    fun fromAppName() {
        assertEquals(ChangelogApp.MangaWorld, ChangelogApp.fromAppName("MangaWorld"))
        assertEquals(ChangelogApp.AnimeWorld, ChangelogApp.fromAppName("AnimeWorld Debug"))
        assertNull(ChangelogApp.fromAppName("OtakuManager"))
    }
}
