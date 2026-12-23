package com.programmersbox.kmpuiviews.domain.dailyoverview

import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DailyOverviewSettingsTest {
    private val handling = createTestDataStoreHandling()
    private val android = listOf(SummaryEngineId.Nano, SummaryEngineId.Local)
    private val settings = DailyOverviewSettings(handling, platformOrder = android)

    @Test
    fun defaultsMatchConstraints() = runTest {
        assertEquals(
            DailyOverviewPrefs(
                enabled = true,
                notify = false,
                minuteOfDay = 480,
                skipQuiet = true,
                engineOrder = android,
            ),
            settings.prefs.first()
        )
        assertNull(settings.cached())
    }

    @Test
    fun settersRoundTrip() = runTest {
        settings.setEnabled(false)
        settings.setNotify(true)
        settings.setMinuteOfDay(615)
        settings.setSkipQuiet(false)
        assertEquals(
            DailyOverviewPrefs(false, true, 615, false, engineOrder = android),
            settings.prefs.first()
        )
    }

    @Test
    fun cacheRoundTrips() = runTest {
        val s = DailySummary(LocalDate(2026, 11, 10), SummaryEngineId.Template, "hello")
        settings.cache(s)
        assertEquals(s, settings.cached())
    }

    @Test
    fun corruptCacheReadsAsNull() = runTest {
        handling.dailyOverviewCache.set("{not json")
        assertNull(settings.cached())
    }

    private fun withAi(ai: InMemoryAiSettings) = DailyOverviewSettings(handling, ai, android)

    @Test
    fun `master off forces numbers only`() = runTest {
        val prefs = withAi(InMemoryAiSettings(enabled = false)).prefs.first()
        assertEquals(emptyList(), prefs.engineOrder)
    }

    @Test
    fun `daily toggle off forces numbers only`() = runTest {
        val prefs = withAi(InMemoryAiSettings(disabled = setOf(AiToggle.DailyOverview))).prefs.first()
        assertEquals(emptyList(), prefs.engineOrder)
    }

    @Test
    fun `picked model file goes first`() = runTest {
        val prefs = withAi(InMemoryAiSettings(pickedModel = AiModelId.Own)).prefs.first()
        assertEquals(listOf(SummaryEngineId.Local, SummaryEngineId.Nano), prefs.engineOrder)
    }

    @Test
    fun `an old stored engine does not override the pick`() = runTest {
        handling.dailyOverviewEngine.set("Gemma")
        val prefs = withAi(InMemoryAiSettings(pickedModel = AiModelId.Nano)).prefs.first()
        assertEquals(android, prefs.engineOrder)
    }

    @Test
    fun `chapter recap switch writes the reader key`() = runTest {
        val ai = DataStoreAiSettings(handling)
        ai.setFeatureEnabled(AiToggle.ChapterRecap, false)
        assertEquals(false, handling.novelChapterRecap.get())
        assertEquals(setOf(AiToggle.ChapterRecap), ai.disabled.first())
        ai.setFeatureEnabled(AiToggle.Tldr, false)
        assertEquals(setOf(AiToggle.ChapterRecap, AiToggle.Tldr), ai.disabled.first())
    }

    @Test
    fun `unrelated writes do not re-emit ai settings`() = runTest {
        val ai = DataStoreAiSettings(handling)
        val emissions = java.util.concurrent.atomic.AtomicInteger()
        val job = backgroundScope.launch(Dispatchers.Default) { ai.disabled.collect { emissions.incrementAndGet() } }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (emissions.get() == 0) delay(10) } }
        handling.dailyOverviewCache.set("unrelated")
        handling.dailyOverviewSkipQuiet.set(false)
        withContext(Dispatchers.Default) { delay(500) }
        assertEquals(1, emissions.get())
        job.cancel()
    }
}
