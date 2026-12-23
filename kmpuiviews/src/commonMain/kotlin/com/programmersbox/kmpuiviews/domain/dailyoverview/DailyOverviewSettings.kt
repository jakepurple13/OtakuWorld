package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aitext.AiSettings
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.AlwaysOnAiSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class DailyOverviewPrefs(
    val enabled: Boolean,
    val notify: Boolean,
    val minuteOfDay: Int,
    val skipQuiet: Boolean,
    /** False when the AI settings turn the summary off, which means numbers only. */
    val aiOn: Boolean = true,
)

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
    ) { enabled, notify, minuteOfDay, skipQuiet ->
        DailyOverviewPrefs(enabled, notify, minuteOfDay, skipQuiet)
    }

    val prefs: Flow<DailyOverviewPrefs> = combine(
        stored,
        aiSettings.enabled,
        aiSettings.disabled,
    ) { prefs, aiEnabled, disabled ->
        prefs.copy(aiOn = aiEnabled && AiToggle.DailyOverview !in disabled)
    }

    /** The engine that writes the summary, or Template when AI is off or nothing is ready. */
    suspend fun engine(resolver: EngineResolver): SummaryEngine {
        val platform = if (prefs.first().aiOn) platformOrder else emptyList()
        return resolver.resolve(platform) { aiSettings.pickedModel.first() }
    }

    suspend fun setEnabled(v: Boolean) = dataStoreHandling.dailyOverviewEnabled.set(v)
    suspend fun setNotify(v: Boolean) = dataStoreHandling.dailyOverviewNotify.set(v)
    suspend fun setMinuteOfDay(v: Int) = dataStoreHandling.dailyOverviewTime.set(v)
    suspend fun setSkipQuiet(v: Boolean) = dataStoreHandling.dailyOverviewSkipQuiet.set(v)

    suspend fun cached(): DailySummary? = dataStoreHandling.dailyOverviewCache.get()
        .takeIf { it.isNotEmpty() }
        ?.let { runCatching { json.decodeFromString(DailySummary.serializer(), it) }.getOrNull() }

    suspend fun cache(s: DailySummary) =
        dataStoreHandling.dailyOverviewCache.set(json.encodeToString(DailySummary.serializer(), s))

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
