package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopTranslationSettingsTest {

    private lateinit var settings: DesktopTranslationSettings

    @BeforeTest
    fun setUp() {
        createTestDataStoreHandling()
        settings = DesktopTranslationSettings()
    }

    @Test
    fun `no model picked is not configured`() = runBlocking {
        settings.engineDefaultMigrated.set(true)
        settings.engine.set("Ollama")
        settings.ollamaModel.set("")
        assertFalse(settings.isEngineConfigured())
    }

    @Test
    fun `ollama with a model is configured`() = runBlocking {
        settings.engineDefaultMigrated.set(true)
        settings.engine.set("Ollama")
        settings.ollamaModel.set("qwen2.5:7b")
        assertTrue(settings.isEngineConfigured())
    }

    @Test
    fun `custom reads its own model, not ollama's`() = runBlocking {
        settings.engineDefaultMigrated.set(true)
        settings.engine.set("Custom")
        settings.ollamaModel.set("qwen2.5:7b")
        settings.customServerModel.set("")
        assertFalse(settings.isEngineConfigured())
        settings.customServerModel.set("local-model")
        assertTrue(settings.isEngineConfigured())
    }

    @Test
    fun `fresh install is Bergamot`() = runBlocking {
        assertEquals(EngineKind.Bergamot, settings.engineKind())
        assertTrue(settings.isEngineConfigured())
    }

    @Test
    fun `absent engine with an ollama model stays Ollama`() = runBlocking {
        settings.ollamaModel.set("qwen2.5:7b")
        assertEquals(EngineKind.Ollama, settings.engineKind())
        assertEquals("Ollama", settings.engine.get())
    }

    @Test
    fun `ollama without a model becomes Bergamot`() = runBlocking {
        settings.engine.set("Ollama")
        assertEquals(EngineKind.Bergamot, settings.engineKind())
    }

    @Test
    fun `custom with a server model stays Custom`() = runBlocking {
        settings.engine.set("Custom")
        settings.customServerModel.set("local-model")
        assertEquals(EngineKind.Custom, settings.engineKind())
    }

    @Test
    fun `custom without a server model becomes Bergamot`() = runBlocking {
        settings.engine.set("Custom")
        assertEquals(EngineKind.Bergamot, settings.engineKind())
    }

    @Test
    fun `stored Bergamot reads as Bergamot`() = runBlocking {
        settings.engine.set("Bergamot")
        settings.ollamaModel.set("qwen2.5:7b")
        assertEquals(EngineKind.Bergamot, settings.engineKind())
    }

    @Test
    fun `migration runs once`() = runBlocking {
        assertEquals(EngineKind.Bergamot, settings.engineKind())
        settings.engine.set("Ollama")
        assertEquals(EngineKind.Ollama, settings.engineKind())
    }

    @Test
    fun `unsupported platform is not configured`() = runBlocking {
        val unsupported = DesktopTranslationSettings(bergamotSupported = { false })
        assertFalse(unsupported.isEngineConfigured())
    }
}
