package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.AiEnginePreference
import com.programmersbox.kmpuiviews.domain.aitext.AiSettings
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.AlwaysOnAiSettings
import com.programmersbox.kmpuiviews.domain.aitext.on
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Stored by name, so [Gemma] keeps the name it had before it meant any local model file. */
enum class SummaryEngineChoice { Automatic, Nano, Gemma, Provider, Ollama, Template }

/** The engine this choice asks for, or null for Automatic. */
val SummaryEngineChoice.engineId: SummaryEngineId?
    get() = when (this) {
        SummaryEngineChoice.Automatic -> null
        SummaryEngineChoice.Nano -> SummaryEngineId.Nano
        SummaryEngineChoice.Gemma -> SummaryEngineId.Local
        SummaryEngineChoice.Provider -> SummaryEngineId.Provider
        SummaryEngineChoice.Ollama -> SummaryEngineId.Ollama
        SummaryEngineChoice.Template -> SummaryEngineId.Template
    }

/** The choice that asks for this engine. */
val SummaryEngineId.choice: SummaryEngineChoice
    get() = SummaryEngineChoice.entries.first { it.engineId == this }

data class DailyOverviewPrefs(
    val enabled: Boolean,
    val notify: Boolean,
    val minuteOfDay: Int,
    val skipQuiet: Boolean,
    /** The engine the user picked on the Summary engine screen. */
    val engine: SummaryEngineChoice,
    /** What actually runs once the AI settings apply: Template when AI is off, the AI preference for Automatic. */
    val effectiveEngine: SummaryEngineChoice = engine,
)

/**
 * [stored] after the AI settings page: off means numbers only, and Automatic follows the engine
 * preference. A choice or preference [platform] can never have counts as Automatic.
 */
internal fun effectiveEngine(
    stored: SummaryEngineChoice,
    aiEnabled: Boolean,
    disabled: Set<AiToggle>,
    preference: AiEnginePreference,
    platform: List<SummaryEngineId>,
): SummaryEngineChoice {
    if (!aiEnabled || AiToggle.DailyOverview in disabled) return SummaryEngineChoice.Template
    val missing = stored == SummaryEngineChoice.Nano && SummaryEngineId.Nano !in platform ||
            stored == SummaryEngineChoice.Gemma && SummaryEngineId.Local !in platform
    if (stored != SummaryEngineChoice.Automatic && !missing) return stored
    return when (preference.on(platform)) {
        AiEnginePreference.Automatic -> SummaryEngineChoice.Automatic
        AiEnginePreference.Nano -> SummaryEngineChoice.Nano
        AiEnginePreference.Gemma -> SummaryEngineChoice.Gemma
    }
}

@Serializable
data class DailySummary(
    val date: LocalDate,
    val engine: SummaryEngineId,
    val text: String,
)

class DailyOverviewSettings(
    private val dataStoreHandling: DataStoreHandling,
    private val aiSettings: AiSettings = AlwaysOnAiSettings,
    private val platformOrder: List<SummaryEngineId> = platformAutomaticOrder,
) {
    private val stored: Flow<DailyOverviewPrefs> = combine(
        dataStoreHandling.dailyOverviewEnabled.asFlow(),
        dataStoreHandling.dailyOverviewNotify.asFlow(),
        dataStoreHandling.dailyOverviewTime.asFlow(),
        dataStoreHandling.dailyOverviewSkipQuiet.asFlow(),
        dataStoreHandling.dailyOverviewEngine.asFlow(),
    ) { enabled, notify, minuteOfDay, skipQuiet, engine ->
        DailyOverviewPrefs(
            enabled = enabled,
            notify = notify,
            minuteOfDay = minuteOfDay,
            skipQuiet = skipQuiet,
            engine = SummaryEngineChoice.entries.firstOrNull { it.name == engine }
                ?: SummaryEngineChoice.Automatic,
        )
    }

    val prefs: Flow<DailyOverviewPrefs> = combine(
        stored,
        aiSettings.enabled,
        aiSettings.disabled,
        aiSettings.preference,
    ) { prefs, aiEnabled, disabled, preference ->
        prefs.copy(effectiveEngine = effectiveEngine(prefs.engine, aiEnabled, disabled, preference, platformOrder))
    }

    suspend fun setEnabled(v: Boolean) = dataStoreHandling.dailyOverviewEnabled.set(v)
    suspend fun setNotify(v: Boolean) = dataStoreHandling.dailyOverviewNotify.set(v)
    suspend fun setMinuteOfDay(v: Int) = dataStoreHandling.dailyOverviewTime.set(v)
    suspend fun setSkipQuiet(v: Boolean) = dataStoreHandling.dailyOverviewSkipQuiet.set(v)
    suspend fun setEngine(v: SummaryEngineChoice) = dataStoreHandling.dailyOverviewEngine.set(v.name)

    suspend fun cached(): DailySummary? = dataStoreHandling.dailyOverviewCache.get()
        .takeIf { it.isNotEmpty() }
        ?.let { runCatching { json.decodeFromString(DailySummary.serializer(), it) }.getOrNull() }

    suspend fun cache(s: DailySummary) =
        dataStoreHandling.dailyOverviewCache.set(json.encodeToString(DailySummary.serializer(), s))

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
