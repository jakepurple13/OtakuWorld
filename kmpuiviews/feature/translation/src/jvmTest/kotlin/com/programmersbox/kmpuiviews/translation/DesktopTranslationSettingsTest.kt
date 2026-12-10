package com.programmersbox.kmpuiviews.translation

import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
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
        settings.engine.set("Ollama")
        settings.ollamaModel.set("")
        assertFalse(settings.isEngineConfigured())
    }

    @Test
    fun `ollama with a model is configured`() = runBlocking {
        settings.engine.set("Ollama")
        settings.ollamaModel.set("qwen2.5:7b")
        assertTrue(settings.isEngineConfigured())
    }

    @Test
    fun `custom reads its own model, not ollama's`() = runBlocking {
        settings.engine.set("Custom")
        settings.ollamaModel.set("qwen2.5:7b")
        settings.customServerModel.set("")
        assertFalse(settings.isEngineConfigured())
        settings.customServerModel.set("local-model")
        assertTrue(settings.isEngineConfigured())
    }

    @Test
    fun `unknown stored engine reads as Ollama`() = runBlocking {
        settings.engine.set("Bergamot")
        settings.ollamaModel.set("qwen2.5:7b")
        assertTrue(settings.isEngineConfigured())
    }
}
