package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AiSettingsTest {
    private val android = listOf(SummaryEngineId.Nano, SummaryEngineId.Local)
    private val desktop = listOf(SummaryEngineId.Ollama)

    @Test
    fun `picked model file goes before Nano`() {
        assertEquals(android, engineOrder(null, android))
        assertEquals(android, engineOrder(AiModelId.Nano, android))
        listOf(AiModelId.Qwen3, AiModelId.Qwen3Light, AiModelId.Own).forEach {
            assertEquals(listOf(SummaryEngineId.Local, SummaryEngineId.Nano), engineOrder(it, android), it.name)
        }
    }

    @Test
    fun `a platform without model files ignores the pick`() {
        AiModelId.entries.forEach { assertEquals(desktop, engineOrder(it, desktop), it.name) }
    }

    @Test
    fun `picked model is stored by name`() = runTest {
        val dataStore = createTestDataStoreHandling()
        val settings = DataStoreAiSettings(dataStore)
        assertNull(settings.pickedModel.first())
        settings.setPickedModel(AiModelId.Qwen3Light)
        assertEquals("Qwen3Light", dataStore.aiModel.get())
        assertEquals(AiModelId.Qwen3Light, settings.pickedModel.first())
        settings.setPickedModel(null)
        assertNull(settings.pickedModel.first())
    }

    @Test
    fun `old or unknown stored values mean no pick`() = runTest {
        val dataStore = createTestDataStoreHandling()
        dataStore.aiEnginePreference.set("Gemma")
        dataStore.aiModel.set("Gemma")
        assertNull(DataStoreAiSettings(dataStore).pickedModel.first())
    }

    @Test
    fun `automatic features and the ones that need facts`() {
        val all = listOf(
            AiFeature.Recap, AiFeature.Tldr, AiFeature.Proofread, AiFeature.Rewrite(RewriteStyle.Shorten), AiFeature.ListNames,
            AiFeature.ListDescription, AiFeature.TrySample, AiFeature.UpdateSummary, AiFeature.SearchKeywords, AiFeature.MoodTags,
            AiFeature.ListMoods, AiFeature.SuggestedListMoods, AiFeature.ExplainError, AiFeature.ExplainException,
            AiFeature.ExceptionDigest,
        )
        assertEquals(listOf<AiFeature<*>>(AiFeature.UpdateSummary, AiFeature.SuggestedListMoods), all.filter { it.automatic })
        assertEquals(listOf<AiFeature<*>>(AiFeature.UpdateSummary), all.filter { it.needsFacts })
    }

    @Test
    fun `chapter recap toggle uses the reader key`() {
        assertEquals(setOf(AiToggle.ChapterRecap), storedDisabledToggles(emptySet(), chapterRecap = false))
        assertEquals(emptySet(), storedDisabledToggles(emptySet(), chapterRecap = true))
        // A stray ChapterRecap in the stored set is ignored: the reader key wins
        assertEquals(emptySet(), storedDisabledToggles(setOf("ChapterRecap"), chapterRecap = true))
    }

    @Test
    fun `stored names map to toggles and unknown names are dropped`() {
        assertEquals(
            setOf(AiToggle.Tldr, AiToggle.DailyOverview),
            storedDisabledToggles(setOf("Tldr", "DailyOverview", "NoLongerExists"), chapterRecap = true),
        )
    }

    @Test
    fun `features map to their toggles`() {
        assertEquals(AiToggle.Tldr, AiFeature.Tldr.toggle)
        // The reader gates the recap bar with its own switch (the same setting), so the engine stays available
        kotlin.test.assertNull(AiFeature.Recap.toggle as AiToggle?)
        assertEquals(AiToggle.WritingTools, AiFeature.Proofread.toggle)
        assertEquals(AiToggle.WritingTools, AiFeature.Rewrite(RewriteStyle.Emojify).toggle)
        assertEquals(AiToggle.ListSuggestions, AiFeature.ListNames.toggle)
        assertEquals(AiToggle.ListSuggestions, AiFeature.ListDescription.toggle)
        assertEquals(AiToggle.ErrorExplanations, AiFeature.ExplainError.toggle)
        assertEquals(AiToggle.UpdateSummary, AiFeature.UpdateSummary.toggle)
        assertEquals(AiToggle.DescribeSearch, AiFeature.SearchKeywords.toggle)
        assertEquals(null, AiFeature.TrySample.toggle)
    }
}
