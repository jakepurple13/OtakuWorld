package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.kmpuiviews.translation.statedLanguage
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderLookupTest {
    private val store = UserReaderStore(createTempDirectory("rl").toFile().also { it.deleteOnExit() }.absolutePath)
    private val lookup = ReaderLookup(store)

    private fun reader(id: String, vararg languages: String) = UserReader(
        id = id, name = "Reader $id", languages = languages.toList(), model = "readers/$id/model.onnx",
        dictionary = "readers/$id/dict.txt", modelBytes = 10, dictionaryBytes = 2, modelSha256 = "abcdef0123456789",
        source = ReaderSource.Files, addedAt = 1, updatedAt = 1,
    ).also(store::save)

    @Test
    fun uncoveredLanguageIsNull() = assertNull(lookup.scriptFor("ko"))

    @Test
    fun userReaderOwnsItsLanguage() {
        val r = reader("a", "ko")
        assertEquals(r, assertIs<SourceScript.User>(lookup.scriptFor("ko")).reader)
        assertEquals("Reader a", lookup.readerLabel(SourceScript.User(r)))
        assertNull(lookup.readerLabel(SourceScript.PaddleBuiltIn))
    }

    @Test
    fun userReaderBeatsBuiltInForLatin() {
        reader("a", "en")
        assertIs<SourceScript.User>(lookup.scriptFor("en"))
        assertEquals(SourceScript.PaddleBuiltIn, lookup.builtInScriptFor("en"))
        assertEquals(SourceScript.PaddleBuiltIn, lookup.scriptFor("es"))
    }

    @Test
    fun japaneseStaysBuiltIn() {
        reader("a", "ja")
        assertEquals(SourceScript.Japanese, lookup.scriptFor("ja"))
        assertEquals(SourceScript.Japanese, lookup.builtInScriptFor("ja"))
    }

    @Test
    fun scriptsForUncoveredIsNull() {
        assertNull(lookup.scriptsFor("ko"))
        assertEquals(listOf(SourceScript.Japanese, SourceScript.PaddleBuiltIn), lookup.scriptsFor(null))
        assertEquals(listOf(SourceScript.PaddleBuiltIn), lookup.scriptsFor("en-US"))
    }

    @Test
    fun coveredIncludesUserLanguages() {
        reader("a", "ko", "en")
        val covered = lookup.covered()
        assertTrue("ko" in covered)
        assertTrue("ja" in covered)
        assertEquals(covered.distinct(), covered)
    }

    @Test
    fun fromRows_oneRowPerCoveredLanguage_namedByItsOwner() {
        reader("a", "ko", "en", "ja")
        val rows = lookup.fromRows()
        assertEquals(lookup.covered().sorted(), rows.map { it.code }.sorted())
        assertEquals(FromRow("ko", "Reader a"), rows.single { it.code == "ko" })
        // A user reader can own a built-in language, but never Japanese.
        assertEquals(FromRow("en", "Reader a"), rows.single { it.code == "en" })
        assertEquals(FromRow("ja", null), rows.single { it.code == "ja" })
        assertEquals(FromRow("zh", null), rows.single { it.code == "zh" })
    }

    @Test
    fun requiredForUserIncludesBuiltInPaddleAndReaderFiles() {
        val r = reader("a", "ko")
        val files = ModelManifest.required(SourceScript.User(r))
        val names = files.map { it.name }
        assertTrue(names.containsAll(ModelManifest.required(SourceScript.PaddleBuiltIn).map { it.name }))
        assertTrue("paddle_v6_small_det.onnx" in names)
        assertTrue("readers/a/model.onnx" in names)
        assertTrue("readers/a/dict.txt" in names)
        val model = files.single { it.name == "readers/a/model.onnx" }
        assertEquals(10, model.bytes)
        assertEquals("abcdef0123456789", model.sha256)
        assertEquals("", files.single { it.name == "readers/a/dict.txt" }.sha256)
    }

    @Test
    fun statedLanguage_normalizesAndAliases() {
        assertEquals("tl", statedLanguage("fil"))
        assertEquals("tl", statedLanguage("FIL_ph"))
        assertEquals("no", statedLanguage("nb"))
        assertEquals("no", statedLanguage("nn-NO"))
        assertEquals("ko", statedLanguage(" KO_kr "))
        assertEquals(null, statedLanguage("all"))
        assertEquals(null, statedLanguage(""))
        assertEquals(null, statedLanguage(null))
    }

    @Test
    fun hasBuiltInReader_onlyForBuiltInLanguages() {
        reader("a", "ko")
        assertTrue(lookup.hasBuiltInReader("ja"))
        assertTrue(lookup.hasBuiltInReader("tl"))
        assertFalse(lookup.hasBuiltInReader("ko"))
    }
}
