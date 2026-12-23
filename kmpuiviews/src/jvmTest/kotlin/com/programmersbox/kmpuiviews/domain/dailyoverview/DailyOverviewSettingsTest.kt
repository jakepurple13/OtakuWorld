package com.programmersbox.kmpuiviews.domain.dailyoverview

import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import com.programmersbox.kmpuiviews.domain.aitext.AiEnginePreference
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
    private val desktop = listOf(SummaryEngineId.Ollama)
    private val settings = DailyOverviewSettings(handling, platformOrder = android)

    @Test
    fun defaultsMatchConstraints() = runTest {
        assertEquals(
            DailyOverviewPrefs(
                enabled = true,
                notify = false,
                minuteOfDay = 480,
                skipQuiet = true,
                effectiveEngine = SummaryEngineChoice.Automatic,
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
            DailyOverviewPrefs(false, true, 615, false),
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

    private fun withAi(ai: InMemoryAiSettings, platform: List<SummaryEngineId> = android) =
        DailyOverviewSettings(handling, ai, platform)

    @Test
    fun `saved gemma or nano preference on desktop is automatic`() = runTest {
        listOf(AiEnginePreference.Gemma, AiEnginePreference.Nano).forEach { preference ->
            val prefs = withAi(InMemoryAiSettings(preference = preference), desktop).prefs.first()
            assertEquals(SummaryEngineChoice.Automatic, prefs.effectiveEngine, preference.name)
        }
    }

    @Test
    fun `master off forces numbers only`() = runTest {
        val prefs = withAi(InMemoryAiSettings(enabled = false)).prefs.first()
        assertEquals(SummaryEngineChoice.Template, prefs.effectiveEngine)
    }

    @Test
    fun `daily toggle off forces numbers only`() = runTest {
        val prefs = withAi(InMemoryAiSettings(disabled = setOf(AiToggle.DailyOverview))).prefs.first()
        assertEquals(SummaryEngineChoice.Template, prefs.effectiveEngine)
    }

    @Test
    fun `automatic follows ai preference`() = runTest {
        val prefs = withAi(InMemoryAiSettings(preference = AiEnginePreference.Gemma)).prefs.first()
        assertEquals(SummaryEngineChoice.Gemma, prefs.effectiveEngine)
    }

    @Test
    fun `an old stored engine does not override the preference`() = runTest {
        handling.dailyOverviewEngine.set("Ollama")
        val prefs = withAi(InMemoryAiSettings(preference = AiEnginePreference.Nano)).prefs.first()
        assertEquals(SummaryEngineChoice.Nano, prefs.effectiveEngine)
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
