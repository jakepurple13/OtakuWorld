package com.programmersbox.kmpuiviews.translation

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandlerNullable
import com.programmersbox.kmpuiviews.translation.bergamot.bergamotPlatformKey
import com.programmersbox.kmpuiviews.translation.bergamot.pinnedBergamotLibraries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DesktopTranslationSettings(
    private val bergamotSupported: () -> Boolean = { bergamotPlatformKey() in pinnedBergamotLibraries },
) {
    /** [EngineKind] name. An unknown stored value reads as Bergamot, the default. */
    val engine = DataStoreHandler(
        key = stringPreferencesKey(ENGINE_KEY),
        defaultValue = EngineKind.Bergamot.name
    )

    /** True once the one-time move to the Bergamot default has run (see [engineKind]). */
    val engineDefaultMigrated = DataStoreHandler(
        key = booleanPreferencesKey("translationEngineBergamotDefault"),
        defaultValue = false
    )

    val ollamaUrl = DataStoreHandler(
        key = stringPreferencesKey("translationOllamaUrl"),
        defaultValue = "http://localhost:11434"
    )

    val ollamaModel = DataStoreHandler(
        key = stringPreferencesKey("translationOllamaModel"),
        defaultValue = ""
    )

    val customServerUrl = DataStoreHandler(
        key = stringPreferencesKey("translationCustomServerUrl"),
        defaultValue = "http://localhost:1234/v1"
    )

    val customServerModel = DataStoreHandler(
        key = stringPreferencesKey("translationCustomServerModel"),
        defaultValue = ""
    )

    val customServerKey = DataStoreHandler(
        key = stringPreferencesKey("translationCustomServerKey"),
        defaultValue = ""
    )

    private val rawEngine = DataStoreHandlerNullable(stringPreferencesKey(ENGINE_KEY))
    private val migrationLock = Mutex()

    /** Runs the one-time default migration first, then reads the engine. An unknown stored value reads as Bergamot. */
    suspend fun engineKind(): EngineKind {
        migrateEngineDefault()
        return parseEngine(engine.get())
    }

    fun engineKindFlow(): Flow<EngineKind> = flow {
        migrateEngineDefault()
        emitAll(engine.asFlow().map(::parseEngine))
    }.distinctUntilChanged()

    /** Keeps a working Ollama/Custom setup (engine plus a picked model); everyone else moves to Bergamot, once. */
    private suspend fun migrateEngineDefault() {
        if (engineDefaultMigrated.get()) return
        migrationLock.withLock {
            if (engineDefaultMigrated.get()) return
            val stored = rawEngine.getOrNull()
            val keep = (stored ?: EngineKind.Ollama.name) == EngineKind.Ollama.name && ollamaModel.get().isNotBlank() ||
                stored == EngineKind.Custom.name && customServerModel.get().isNotBlank()
            engine.set(if (keep) stored ?: EngineKind.Ollama.name else EngineKind.Bergamot.name)
            engineDefaultMigrated.set(true)
        }
    }

    private fun parseEngine(name: String): EngineKind =
        runCatching { EngineKind.valueOf(name) }.getOrDefault(EngineKind.Bergamot)

    /** True when the selected engine can translate: Bergamot needs a supported platform, the others a picked model. */
    suspend fun isEngineConfigured(): Boolean =
        when (engineKind()) {
            EngineKind.Bergamot -> bergamotSupported()
            EngineKind.Ollama -> ollamaModel.get().isNotBlank()
            EngineKind.Custom -> customServerModel.get().isNotBlank()
        }

    private companion object {
        const val ENGINE_KEY = "translationEngine"
    }
}
