package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.ollama.OllamaClient
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OllamaEngineTest {
    private lateinit var dataStore: DataStoreHandling
    private val requests = mutableListOf<HttpRequestData>()

    @BeforeTest
    fun setUp() {
        dataStore = createTestDataStoreHandling()
        runBlocking { dataStore.aiOllamaModel.set("") }
    }

    private fun engine(
        installed: List<String> = listOf("llama3.2:latest"),
        chat: String = "",
        baseUrl: String = "http://localhost:11434",
    ) = OllamaEngine(
        OllamaClient(
            HttpClient(MockEngine { request ->
                requests += request
                when (request.url.encodedPath) {
                    "/api/version" -> respond("""{"version":"1"}""")
                    "/api/tags" -> respond("""{"models":[${installed.joinToString(",") { """{"name":"$it"}""" }}]}""")
                    else -> respond(chat)
                }
            })
        ) { baseUrl },
        dataStore,
    )

    private suspend fun pick(model: String) = dataStore.aiOllamaModel.set(model)

    @Test
    fun `server down asks for setup`() = runBlocking {
        val engine = OllamaEngine(
            OllamaClient(HttpClient(MockEngine { throw IOException("refused") })) { "http://localhost:11434" },
            dataStore,
        )

        assertEquals(EngineStatus.NeedsSetup("Ollama isn't running"), engine.status())
    }

    @Test
    fun `no model picked asks for one`() = runBlocking {
        assertEquals(EngineStatus.NeedsSetup("Pick an Ollama model in Settings › Integrations › AI"), engine().status())
    }

    @Test
    fun `picked model without tag matches latest`() = runBlocking {
        pick("llama3.2")

        val engine = engine()

        assertEquals(EngineStatus.Ready, engine.status())
        assertEquals(SummaryEngineId.Ollama, engine.id)
        assertTrue(engine.onDevice)
        assertEquals("Ollama · llama3.2", engine.label())
    }

    @Test
    fun `picked model was deleted asks for one`() = runBlocking {
        pick("gemma4:26b")

        assertEquals(EngineStatus.NeedsSetup("Pick an Ollama model in Settings › Integrations › AI"), engine().status())
    }

    @Test
    fun `streams deltas in order`() = runBlocking {
        pick("llama3.2")
        val body = """
            {"message":{"role":"assistant","content":"Hel"},"done":false}
            {"message":{"role":"assistant","content":"lo"},"done":false}
            {"message":{"role":"assistant","content":""},"done":true}
        """.trimIndent()

        assertEquals(listOf("Hel", "lo"), engine(chat = body).generate("S", "U").toList())
    }

    @Test
    fun `error line fails the flow`() = runBlocking {
        pick("llama3.2")

        val e = assertFailsWith<IllegalStateException> {
            engine(chat = """{"error":"boom"}""").generate("S", "U").toList()
        }

        assertEquals("boom", e.message)
    }

    @Test
    fun `uses the address set for translation`() = runBlocking {
        pick("llama3.2")

        engine(baseUrl = "http://box:1234").status()

        assertEquals(setOf("box:1234"), requests.map { "${it.url.host}:${it.url.port}" }.toSet())
    }
}
