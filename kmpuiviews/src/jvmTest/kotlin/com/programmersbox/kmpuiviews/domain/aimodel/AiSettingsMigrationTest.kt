package com.programmersbox.kmpuiviews.domain.aimodel

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.encrypted.EncryptedDataStoreFactory
import com.programmersbox.datastore.encrypted.EncryptedDataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiSettingsMigrationTest {
    private val dataStore = createTestDataStoreHandling()
    private val encrypted = EncryptedDataStoreHandling(
        EncryptedDataStoreFactory(Files.createTempDirectory("aimigration").toString())
    )
    private val aiSettings = DataStoreAiSettings(dataStore)
    private val notices = AiNotices(dataStore)
    private val migration = AiSettingsMigration(dataStore, { encrypted }, aiSettings, notices)
    private val apiKey = stringPreferencesKey("koogApiKey")

    @BeforeTest
    fun setUp() = runBlocking {
        dataStore.dailyOverviewEngine.set("Automatic")
        dataStore.aiDisabledFeatures.set(emptySet())
        dataStore.aiNotices.set(emptySet())
        dataStore.dailyOverviewCache.set("")
        encrypted.dataStore.edit { it.remove(apiKey) }
        Unit
    }

    private suspend fun storedKey() = encrypted.dataStore.data.first()[apiKey]

    @Test
    fun `numbers only turns the daily overview switch off`() = runBlocking {
        dataStore.dailyOverviewEngine.set("Template")

        migration.run()

        assertTrue(AiToggle.DailyOverview in aiSettings.disabled.first())
        assertEquals("Automatic", dataStore.dailyOverviewEngine.get())
        assertEquals(emptyList(), notices.pending.first())
    }

    @Test
    fun `cloud provider shows one notice`() = runBlocking {
        dataStore.dailyOverviewEngine.set("Provider")

        migration.run()

        assertEquals(listOf<AiNotice>(AiNotice.ProviderRemoved), notices.pending.first())
        notices.shown(AiNotice.ProviderRemoved)
        assertEquals(emptyList(), notices.pending.first())
    }

    @Test
    fun `running twice adds nothing`() = runBlocking {
        dataStore.dailyOverviewEngine.set("Template")
        migration.run()
        aiSettings.setFeatureEnabled(AiToggle.DailyOverview, true)

        migration.run()

        assertTrue(AiToggle.DailyOverview !in aiSettings.disabled.first())
        assertEquals(emptyList(), notices.pending.first())
    }

    @Test
    fun `api key is deleted`() = runBlocking {
        encrypted.dataStore.edit { it[apiKey] = "secret" }

        migration.run()

        assertNull(storedKey())
    }

    @Test
    fun `restoring an old backup moves it again`() = runBlocking {
        migration.run()
        dataStore.dailyOverviewEngine.set("Template")
        encrypted.dataStore.edit { it[apiKey] = "secret" }

        migration.run()

        assertTrue(AiToggle.DailyOverview in aiSettings.disabled.first())
        assertNull(storedKey())
    }

    @Test
    fun `ai settings wait for the first run`() = runBlocking {
        dataStore.dailyOverviewEngine.set("Template")
        val gated = DataStoreAiSettings(dataStore) { migration.ensureRun() }

        assertTrue(AiToggle.DailyOverview in gated.disabled.first())
    }

    @Test
    fun `a store that can't be opened doesn't hold up the settings`() = runBlocking {
        var broken = true
        val migration = AiSettingsMigration(
            dataStore,
            { if (broken) error("no keystore") else encrypted },
            aiSettings,
            notices,
        )
        encrypted.dataStore.edit { it[apiKey] = "secret" }
        dataStore.dailyOverviewEngine.set("Template")

        migration.run()
        val gated = DataStoreAiSettings(dataStore) { migration.ensureRun() }
        assertTrue(AiToggle.DailyOverview in gated.disabled.first())
        aiSettings.setFeatureEnabled(AiToggle.DailyOverview, true)
        migration.run()

        assertTrue(AiToggle.DailyOverview !in aiSettings.disabled.first())
        assertEquals("secret", storedKey())
        broken = false
        migration.run()
        assertNull(storedKey())
    }

    @Test
    fun `cached summary written by Provider is ignored, not a crash`() = runBlocking {
        dataStore.dailyOverviewCache.set("""{"date":"2026-11-10","engine":"Provider","text":"old"}""")

        assertNull(DailyOverviewSettings(dataStore).cached())
    }
}
