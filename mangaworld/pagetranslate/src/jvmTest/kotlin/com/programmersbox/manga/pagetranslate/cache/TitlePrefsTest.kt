package com.programmersbox.manga.pagetranslate.cache

import com.programmersbox.manga.pagetranslate.model.LetterStyle
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TitlePrefsTest {
    private fun file() = File(createTempDirectory("tp").toFile().also { it.deleteOnExit() }, "prefs.json")

    @Test
    fun titlePrefs_persistAcrossInstances() = runTest {
        val f = file()
        val a = TitleTranslation(true, "ja", "en")
        TitlePrefs(f.absolutePath).set("u1", a)
        TitlePrefs(f.absolutePath).set("u2", TitleTranslation(false, null, null))
        val b = TitlePrefs(f.absolutePath)
        assertEquals(a, b.get("u1"))
        assertEquals(TitleTranslation(false, null, null), b.get("u2"))
        assertNull(b.get("u3"))
    }

    @Test
    fun titlePrefs_corruptFile_readsAsEmpty() = runTest {
        val f = file()
        f.writeText("{garbage")
        val p = TitlePrefs(f.absolutePath)
        assertNull(p.get("u1"))
        val v = TitleTranslation(true, null, "en")
        p.set("u1", v)
        assertEquals(v, TitlePrefs(f.absolutePath).get("u1"))
    }

    @Test
    fun recentTargets_mostRecentFirst_noDuplicates_lastFive_persisted() = runTest {
        val f = file()
        val p = TitlePrefs(f.absolutePath)
        listOf("es", "de", "fr", "es", "it", "pt", "ko").forEach { p.addRecentTarget(it) }
        assertEquals(listOf("ko", "pt", "it", "es", "fr"), TitlePrefs(f.absolutePath).recentTargets())
        // Kept apart from the titles.
        assertNull(p.get("ko"))
    }

    @Test
    fun oldFileWithoutStyleOrRemember_readsDefaults() = runTest {
        val f = file()
        f.writeText("""{"u1":{"enabled":true,"source":"ja","target":"en"}}""")
        val read = TitlePrefs(f.absolutePath).get("u1")
        assertEquals(TitleTranslation(true, "ja", "en", style = LetterStyle(), remember = true), read)
    }

    @Test
    fun `an existing titles file keeps languages, style and on state`() = runTest {
        val f = file()
        // As MangaWorld v34 writes it.
        f.writeText("""{"https://m/1":{"enabled":true,"source":"ja","target":"es","style":{"sfx":false,"size":0.7},"remember":false}}""")
        val prefs = TitlePrefs(f.absolutePath)
        assertEquals(TitleTranslation(true, "ja", "es", LetterStyle(size = 0.7f, sfx = false), remember = false), prefs.get("https://m/1"))
    }

    @Test
    fun pageTranslatePrefs_chapterPromptSeen_defaultsFalse_persists() = runTest {
        val f = file()
        assertEquals(false, PageTranslatePrefs(f.absolutePath).chapterPromptSeen())
        PageTranslatePrefs(f.absolutePath).setChapterPromptSeen()
        assertEquals(true, PageTranslatePrefs(f.absolutePath).chapterPromptSeen())
    }
}
