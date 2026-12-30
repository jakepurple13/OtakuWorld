package com.programmersbox.kmpuiviews.translation

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Serializable
private data class Sample(val a: Int, val b: String? = null)

class TitleMapFileTest {
    private fun file() = File(createTempDirectory("tmf").toFile().also { it.deleteOnExit() }, "titles.json")

    private fun map(f: File) = TitleMapFile(f.absolutePath, Sample.serializer())

    @Test
    fun `values survive a new instance`() = runTest {
        val f = file()
        map(f).set("u", Sample(1))
        assertEquals(Sample(1), map(f).get("u"))
    }

    @Test
    fun `a damaged file reads as empty and can be saved again`() = runTest {
        val f = file()
        f.writeText("{\"u\":")
        val map = map(f)
        assertNull(map.get("u"))
        map.set("u", Sample(2, "x"))
        assertEquals(Sample(2, "x"), map(f).get("u"))
    }

    @Test
    fun `unknown fields are ignored`() = runTest {
        val f = file()
        f.writeText("""{"u":{"a":1,"z":9}}""")
        assertEquals(Sample(1), map(f).get("u"))
    }

    @Test
    fun `recent targets keep the last five, newest first`() = runTest {
        val f = file()
        val map = map(f)
        listOf("en", "es", "fr", "de", "it", "ja").forEach { map.addRecentTarget(it) }
        assertEquals(listOf("ja", "it", "de", "fr", "es"), map(f).recentTargets())
        map.addRecentTarget("fr")
        assertEquals(listOf("fr", "ja", "it", "de", "es"), map(f).recentTargets())
    }
}
