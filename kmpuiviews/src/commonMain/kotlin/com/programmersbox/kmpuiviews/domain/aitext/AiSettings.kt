package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** The switches on the AI settings page, one per feature. Every one starts on. */
enum class AiToggle(
    /** States facts about the library, so it stays off for a model that gets them wrong. */
    val needsFacts: Boolean = false,
) {
    Tldr,
    ChapterRecap,
    WritingTools,
    ListSuggestions,
    ErrorExplanations,
    UpdateSummary(needsFacts = true),
    DescribeSearch,
    MoodTags,
    DailyOverview(needsFacts = true),
    SuggestedLists,
}

/** [AiSettings.pickedModel] as it is stored. Null for the empty default and for names this version doesn't know. */
fun aiModelIdOf(stored: String): AiModelId? = AiModelId.entries.firstOrNull { it.name == stored }

/**
 * The engines to try on [platform], best first. A picked model file goes first, and a platform without
 * model files (desktop) ignores the pick.
 */
fun engineOrder(picked: AiModelId?, platform: List<SummaryEngineId>): List<SummaryEngineId> =
    if (picked == null || picked == AiModelId.Nano) platform
    else platform.sortedByDescending { it == SummaryEngineId.Local }

interface AiSettings {
    /** The master switch. Off hides every AI feature, Daily overview's summary included. */
    val enabled: Flow<Boolean>
    /** The model to use. Null means the first ready one. */
    val pickedModel: Flow<AiModelId?>
    val disabled: Flow<Set<AiToggle>>

    suspend fun setEnabled(v: Boolean)
    suspend fun setPickedModel(id: AiModelId?)
    suspend fun setFeatureEnabled(t: AiToggle, on: Boolean)
}

/** Everything on, no model picked. For callers built without settings, e.g. older tests. */
object AlwaysOnAiSettings : AiSettings {
    override val enabled: Flow<Boolean> = flowOf(true)
    override val pickedModel: Flow<AiModelId?> = flowOf(null)
    override val disabled: Flow<Set<AiToggle>> = flowOf(emptySet())
    override suspend fun setEnabled(v: Boolean) = Unit
    override suspend fun setPickedModel(id: AiModelId?) = Unit
    override suspend fun setFeatureEnabled(t: AiToggle, on: Boolean) = Unit
}

/**
 * The disabled toggles from storage. Chapter recap lives in the reader's own `novelChapterRecap`
 * key, so the reader switch and the AI page switch are one setting; any stored name for it is ignored.
 */
internal fun storedDisabledToggles(stored: Set<String>, chapterRecap: Boolean): Set<AiToggle> {
    val fromSet = stored.mapNotNullTo(mutableSetOf()) { name ->
        AiToggle.entries.firstOrNull { it.name == name }?.takeIf { it != AiToggle.ChapterRecap }
    }
    if (!chapterRecap) fromSet += AiToggle.ChapterRecap
    return fromSet
}

class DataStoreAiSettings(
    private val dataStore: DataStoreHandling,
    /** Awaited before a setting is read, so no AI runs on settings that haven't been moved yet. */
    private val beforeRead: suspend () -> Unit = {},
) : AiSettings {
    // Every key shares one preferences file, so any write re-emits; only real changes should restart work
    override val enabled: Flow<Boolean> = dataStore.aiEnabled.asFlow()
        .onStart { beforeRead() }
        .distinctUntilChanged()

    override val pickedModel: Flow<AiModelId?> = dataStore.aiModel.asFlow()
        .map(::aiModelIdOf)
        .onStart { beforeRead() }
        .distinctUntilChanged()

    override val disabled: Flow<Set<AiToggle>> = combine(
        dataStore.aiDisabledFeatures.asFlow(),
        dataStore.novelChapterRecap.asFlow(),
        ::storedDisabledToggles,
    ).onStart { beforeRead() }.distinctUntilChanged()

    override suspend fun setEnabled(v: Boolean) = dataStore.aiEnabled.set(v)

    override suspend fun setPickedModel(id: AiModelId?) = dataStore.aiModel.set(id?.name.orEmpty())

    override suspend fun setFeatureEnabled(t: AiToggle, on: Boolean) {
        if (t == AiToggle.ChapterRecap) {
            dataStore.novelChapterRecap.set(on)
            return
        }
        val current = dataStore.aiDisabledFeatures.get()
        dataStore.aiDisabledFeatures.set(if (on) current - t.name else current + t.name)
    }
}
