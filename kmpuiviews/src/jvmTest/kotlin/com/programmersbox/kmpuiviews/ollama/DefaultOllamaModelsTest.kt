package com.programmersbox.kmpuiviews.ollama

import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.OllamaChoice
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModelsState
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultOllamaModelsTest {
    private lateinit var dataStore: DataStoreHandling

    // AI Helper's stored keys
    private val koogCompany get() = DataStoreHandler(stringPreferencesKey("koogCompany"), "")
    private val koogModel get() = DataStoreHandler(stringPreferencesKey("koogModel"), "")

    @BeforeTest
    fun setUp() {
        dataStore = createTestDataStoreHandling()
        runBlocking {
            dataStore.aiOllamaModel.set("")
            koogCompany.set("")
            koogModel.set("")
        }
    }

    private fun client(up: Boolean = true) = OllamaClient(
        HttpClient(MockEngine { request ->
            if (!up) throw IOException("refused")
            if (request.url.encodedPath == "/api/version") respond("""{"version":"1"}""")
            else respond("""{"models":[{"name":"llama3.2:latest","size":2000000000},{"name":"qwen3:4b","size":500}]}""")
        })
    ) { "http://localhost:11434/" }

    private val installed = listOf(OllamaChoice("llama3.2:latest", 2_000_000_000), OllamaChoice("qwen3:4b", 500))

    private suspend fun refreshed(up: Boolean = true) = DefaultOllamaModels(client(up), dataStore).also { it.refresh() }

    @Test
    fun `lists installed models with the picked one selected`() = runBlocking {
        dataStore.aiOllamaModel.set("llama3.2")

        assertEquals(
            OllamaModelsState.Running("http://localhost:11434", installed, "llama3.2:latest"),
            refreshed().state.value,
        )
    }

    @Test
    fun `server down is not running`() = runBlocking {
        assertEquals(OllamaModelsState.NotRunning("http://localhost:11434"), refreshed(up = false).state.value)
    }

    @Test
    fun `select stores the model and marks it`() = runBlocking {
        val models = refreshed()

        models.select("qwen3:4b")

        assertEquals("qwen3:4b", dataStore.aiOllamaModel.get())
        assertEquals("qwen3:4b", (models.state.value as OllamaModelsState.Running).selected)
    }

    @Test
    fun `old AI Helper Ollama model carries over`() = runBlocking {
        koogCompany.set("Ollama")
        koogModel.set("qwen3:4b")

        assertEquals("qwen3:4b", (refreshed().state.value as OllamaModelsState.Running).selected)
        assertEquals("qwen3:4b", dataStore.aiOllamaModel.get())
    }

    @Test
    fun `a cloud company is not copied`() = runBlocking {
        koogCompany.set("Google")
        koogModel.set("gemini-2.5-flash")

        assertEquals(null, (refreshed().state.value as OllamaModelsState.Running).selected)
        assertEquals("", dataStore.aiOllamaModel.get())
    }

    @Test
    fun `a model picked here is not overwritten by the old one`() = runBlocking {
        dataStore.aiOllamaModel.set("llama3.2")
        koogCompany.set("Ollama")
        koogModel.set("qwen3:4b")

        assertEquals("llama3.2", dataStore.ollamaModelChoice())
    }
}
