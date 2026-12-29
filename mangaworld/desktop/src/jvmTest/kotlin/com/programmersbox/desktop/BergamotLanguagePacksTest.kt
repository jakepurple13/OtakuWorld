package com.programmersbox.desktop

import com.programmersbox.kmpuiviews.translation.EngineKind
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.TranslatorPackUnavailable
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotDownload
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotDownloadError
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotFile
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotIndexUnavailable
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotInstallDeleted
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotNoRoute
import com.programmersbox.kmpuiviews.translation.bergamot.BergamotPair
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BergamotLanguagePacksTest {
    private fun pair(from: String, to: String, bytes: Long) =
        BergamotPair(from, to, listOf(BergamotFile("$from$to", "model", "https://cdn.test/$from$to", "", bytes)))

    private val library = BergamotDownload.Library(7_000_000)
    private val jaEn = BergamotDownload.Direction(pair("ja", "en", 30_000_000))
    private val enEs = BergamotDownload.Direction(pair("en", "es", 40_000_000))

    private val fetched = mutableListOf<BergamotDownload>()

    private fun packs(
        engine: EngineKind = EngineKind.Bergamot,
        missing: suspend (String, String) -> List<BergamotDownload> = { _, _ -> listOf(library, jaEn, enEs) },
        missingLibrary: suspend () -> BergamotDownload? = { library },
        download: suspend (BergamotDownload, (Long, Long) -> Unit) -> Unit = { item, onBytes ->
            fetched += item
            onBytes(item.bytes / 2, item.bytes)
            onBytes(item.bytes, item.bytes)
        },
    ) = BergamotLanguagePacks(engineKind = { engine }, list = missing, library = missingLibrary, fetch = download)

    @Test
    fun `empty when engine is not Bergamot`() = runBlocking<Unit> {
        var asked = false
        val packs = packs(EngineKind.Ollama, missing = { _, _ -> asked = true; listOf(library) })
        assertEquals(emptyList(), packs.missing("ja", "en"))
        assertEquals(emptySet(), packs.missingOf(listOf("ja", "en")))
        assertFalse(asked)
    }

    @Test
    fun `lists library and directions with bytes`() = runBlocking<Unit> {
        val packs = packs()
        val listed = packs.missing("ja", "es")
        assertEquals(
            listOf(
                TranslatorPack("library", "Offline translator", 7_000_000),
                TranslatorPack("ja-en", "Japanese → English model", 30_000_000),
                TranslatorPack("en-es", "English → Spanish model", 40_000_000),
            ),
            listed,
        )
        // Bergamot is never in the reader's To-list pack check.
        assertEquals(emptySet(), packs.missingOf(listOf("ja", "es")))

        val seen = mutableListOf<Long>()
        packs.download(listed[1]) { seen += it }
        assertEquals(listOf<BergamotDownload>(jaEn), fetched)
        assertEquals(listOf(15_000_000L, 30_000_000L), seen)
    }

    @Test
    fun `no route maps to non-retryable`() = runBlocking<Unit> {
        val packs = packs(missing = { s, t -> throw BergamotNoRoute(s, t) })
        val e = assertFailsWith<TranslatorPackUnavailable> { packs.missing("tl", "en") }
        assertFalse(e.retryable)
        assertEquals(BergamotNoRoute("tl", "en").message, e.message)
    }

    @Test
    fun `offline index maps to retryable`() = runBlocking<Unit> {
        val packs = packs(missing = { _, _ -> throw BergamotIndexUnavailable("index down") })
        val e = assertFailsWith<TranslatorPackUnavailable> { packs.missing("ja", "en") }
        assertTrue(e.retryable)
        assertEquals("Couldn't load the offline model list. Check your connection and retry.", e.message)
    }

    @Test
    fun `deleted during download says so and is retryable`() = runBlocking<Unit> {
        val packs = packs(download = { _, _ -> throw BergamotInstallDeleted("ja-en") })
        val pack = packs.missing("ja", "en")[1]
        val e = assertFailsWith<TranslatorPackUnavailable> { packs.download(pack) }
        assertTrue(e.retryable)
        assertEquals("The Japanese → English model was deleted in Settings. Retry to download it again.", e.message)
    }

    @Test
    fun `download io failure keeps its reason and is retryable`() = runBlocking<Unit> {
        val packs = packs(download = { _, _ -> throw BergamotDownloadError("The downloaded model file is damaged. Try again.") })
        val pack = packs.missing("ja", "en")[1]
        val e = assertFailsWith<TranslatorPackUnavailable> { packs.download(pack) }
        assertTrue(e.retryable)
        assertEquals("Couldn't download the Japanese → English model: The downloaded model file is damaged. Try again.", e.message)
    }

    @Test
    fun `timeouts keep the generic message`() = runBlocking<Unit> {
        val timeouts = listOf(
            SocketTimeoutException("Socket timeout has expired [url=https://cdn.test/x, socket_timeout=60000] ms"),
            ConnectTimeoutException("Connect timeout has expired [url=https://cdn.test/x, connect_timeout=10000 ms]"),
            HttpRequestTimeoutException("https://cdn.test/x", 60_000),
        )
        timeouts.forEach { error ->
            val packs = packs(download = { _, _ -> throw error })
            val pack = packs.missing("ja", "en")[1]
            val e = assertFailsWith<TranslatorPackUnavailable> { packs.download(pack) }
            assertTrue(e.retryable)
            assertEquals("Couldn't download the Japanese → English model. Check your connection and retry.", e.message, error::class.simpleName)
        }
    }

    @Test
    fun `download io failure without a reason is the generic message`() = runBlocking<Unit> {
        listOf(BergamotDownloadError(""), BergamotDownloadError(" "), IOException("some library text")).forEach { error ->
            val packs = packs(download = { _, _ -> throw error })
            val pack = packs.missing("ja", "en")[1]
            val e = assertFailsWith<TranslatorPackUnavailable> { packs.download(pack) }
            assertTrue(e.retryable)
            assertEquals("Couldn't download the Japanese → English model. Check your connection and retry.", e.message)
        }
    }

    @Test
    fun `auto-detect lists the library while it is missing, and it downloads`() = runBlocking<Unit> {
        var installed = false
        val packs = packs(missingLibrary = { library.takeUnless { installed } })
        val listed = packs.missingForAnyLanguage("en")
        assertEquals(listOf(TranslatorPack("library", "Offline translator", 7_000_000)), listed)
        packs.download(listed!!.single()) {}
        assertEquals(listOf<BergamotDownload>(library), fetched)

        installed = true
        assertEquals(emptyList(), packs.missingForAnyLanguage("en"), "models still follow for the detected language")
    }

    @Test
    fun `auto-detect lists nothing for other engines`() = runBlocking<Unit> {
        assertEquals(null, packs(EngineKind.Ollama).missingForAnyLanguage("en"))
    }
}
