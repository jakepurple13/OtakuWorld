package com.programmersbox.kmpuiviews.translation.ollama

import com.programmersbox.kmpuiviews.ollama.OllamaClient
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.translation.DesktopTranslationSettings
import com.programmersbox.kmpuiviews.translation.EngineKind
import com.programmersbox.kmpuiviews.translation.TranslationUnavailable
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OllamaEngineTest {
    private lateinit var settings: DesktopTranslationSettings

    @BeforeTest
    fun setUp() {
        createTestDataStoreHandling()
        settings = DesktopTranslationSettings()
        runBlocking {
            settings.ollamaUrl.set("http://localhost:11434")
            settings.ollamaModel.set("")
        }
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        OllamaClient(HttpClient(MockEngine(handler))) { settings.ollamaUrl.get() }

    @Test
    fun `engine strips surrounding quotes`() = runBlocking {
        settings.ollamaModel.set("m")
        val c = client { respond("""{"message":{"role":"assistant","content":"\"Hello\"\n"}}""", headers = json) }
        assertEquals("Hello", OllamaEngine(c, settings).translate("konnichiwa", "ja", "en"))
    }

    @Test
    fun `engine without model throws unavailable`() = runBlocking {
        val e = assertFailsWith<TranslationUnavailable> {
            OllamaEngine(client { respond("") }, settings).translate("x", "ja", "en")
        }
        assertEquals("Pick an Ollama model in Settings → Translation", e.message)
    }

    @Test
    fun `engine unreachable throws unavailable`() = runBlocking {
        settings.ollamaModel.set("m")
        val e = assertFailsWith<TranslationUnavailable> {
            OllamaEngine(client { throw IOException("refused") }, settings).translate("x", "ja", "en")
        }
        assertEquals("Can't reach Ollama at http://localhost:11434. Is it running?", e.message)
    }

    @Test
    fun `engine maps request timeout to unavailable`() = runBlocking {
        settings.ollamaModel.set("m")
        settings.ollamaUrl.set("http://localhost:11434/")
        val c = OllamaClient(
            HttpClient(MockEngine { throw HttpRequestTimeoutException("http://localhost:11434/api/chat", 1L) })
        ) { settings.ollamaUrl.get() }
        val e = assertFailsWith<TranslationUnavailable> { OllamaEngine(c, settings).translate("x", "ja", "en") }
        assertEquals("Ollama took too long to answer at http://localhost:11434.", e.message)
    }

    @Test
    fun `engine maps connect timeout to unavailable`() = runBlocking {
        settings.ollamaModel.set("m")
        val c = OllamaClient(
            HttpClient(MockEngine { throw ConnectTimeoutException("connect timed out") })
        ) { settings.ollamaUrl.get() }
        val e = assertFailsWith<TranslationUnavailable> { OllamaEngine(c, settings).translate("x", "ja", "en") }
        assertEquals("Ollama took too long to answer at http://localhost:11434.", e.message)
    }

    @Test
    fun `engine targets empty without model`() = runBlocking {
        val c = client { req ->
            if (req.url.encodedPath == "/api/version") respond("""{"version":"1"}""", headers = json)
            else respond("""{"models":[]}""", headers = json)
        }
        val engine = OllamaEngine(c, settings)
        assertEquals(EngineKind.Ollama, engine.kind)
        assertTrue(engine.targets().isEmpty())
        settings.ollamaModel.set("m")
        assertTrue(engine.targets().isNotEmpty())
    }
}
