package com.programmersbox.kmpuiviews.domain.aimodel

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.encrypted.EncryptedDataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.AiSettings
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Moves the model choice an old backup brought back. Runs after [AiSettingsMigration]. */
fun interface ModelChoiceMigration {
    suspend fun run()
}

/**
 * Moves AI settings written by the Koog versions of the app. Safe to run again: it only acts on old
 * values, which come back when an old backup is restored. The old AI Helper company and model keys
 * stay, because desktop still carries its Ollama model over from them.
 */
class AiSettingsMigration(
    private val dataStore: DataStoreHandling,
    /** Looked up only when needed: opening it throws when its key is gone, e.g. restored to a new phone. */
    private val encrypted: () -> EncryptedDataStoreHandling,
    private val aiSettings: AiSettings,
    private val notices: AiNotices,
) {
    private val mutex = Mutex()
    private var ran = false

    suspend fun run() = mutex.withLock {
        move()
        ran = true
    }

    /** Runs only if it hasn't yet in this process. A failure is left for the next call. */
    suspend fun ensureRun() = mutex.withLock {
        if (ran) return@withLock
        try {
            move()
            ran = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun move() {
        // The daily overview's own engine choice is gone. A Nano or Gemma pick there is dropped.
        val engine = dataStore.dailyOverviewEngine.get()
        if (engine != AUTOMATIC) {
            when (engine) {
                "Template" -> aiSettings.setFeatureEnabled(AiToggle.DailyOverview, false)
                "Provider" -> notices.add(AiNotice.ProviderRemoved)
            }
            dataStore.dailyOverviewEngine.set(AUTOMATIC)
        }
        deleteApiKey()
    }

    /** A failure here must not hold up the settings. The next start or restore tries again. */
    private suspend fun deleteApiKey() {
        try {
            encrypted().dataStore.edit { it.remove(API_KEY) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    internal companion object {
        private const val AUTOMATIC = "Automatic"
        val API_KEY = stringPreferencesKey("koogApiKey")
    }
}
