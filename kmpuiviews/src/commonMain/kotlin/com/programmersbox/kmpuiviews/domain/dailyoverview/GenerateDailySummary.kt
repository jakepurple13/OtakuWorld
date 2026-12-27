package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource
import com.programmersbox.telemetry.events.AiTaskRun
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.fold

/** The cached summary, only when it is for the same date as [facts]. Any other date is stale. */
suspend fun DailyOverviewSettings.cachedFor(facts: DailyFacts): DailySummary? {
    if (facts.hidesTitles) return null
    val cached = cached()?.takeIf { it.date == facts.date } ?: return null
    // AI was turned off after this was written: an AI summary must not be shown anymore
    val aiOff = !prefs.first().aiOn
    return cached.takeUnless { aiOff && it.engine != SummaryEngineId.Template }
}

/** Quiet days, Template resolutions and models that get facts wrong use template text instead. */
suspend fun DailyFacts.needsEngine(engine: SummaryEngine): Boolean =
    !isQuiet && engine.id != SummaryEngineId.Template &&
            (!AiToggle.DailyOverview.needsFacts || engine.traits().factsChecked)

/** A failed cache write must not discard a summary that already finished. */
suspend fun DailyOverviewSettings.cacheOrIgnore(summary: DailySummary) {
    try {
        cache(summary)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}

/**
 * Today's summary for [facts]: the cache when it is for the same date, otherwise a fresh run of the
 * chosen engine. Only a successful run of a real engine is cached. A quiet day, a Template result
 * or an engine failure ends in template text and is not cached, so the next run can try again.
 * [bypassCache] means the user asked for it. Without that, no engine runs after a crash.
 */
suspend fun generateDailySummary(
    facts: DailyFacts,
    resolver: EngineResolver,
    settings: DailyOverviewSettings,
    template: TemplateEngine,
    bypassCache: Boolean,
    analytics: Analytics = NoOpAnalytics,
): DailySummary {
    if (bypassCache) {
        resolver.userStarted()
    } else {
        settings.cachedFor(facts)?.let { return it }
    }
    val templateSummary = suspend {
        DailySummary(facts.date, SummaryEngineId.Template, template.summarize(facts).first())
    }

    // A quiet day never needs the engine, so it is not resolved.
    if (facts.isQuiet) return templateSummary()
    val engine = settings.engine(resolver)
    if (!facts.needsEngine(engine) || resolver.waitsForTap()) return templateSummary()

    val started = TimeSource.Monotonic.markNow()
    fun logAi(outcome: String) = analytics.log(
        AiTaskRun("daily_overview", engine.id.name.lowercase(), outcome, Buckets.durationMs(started.elapsedNow().inWholeMilliseconds))
    )
    val text = try {
        engine.summarize(facts).fold("") { acc, chunk -> acc + chunk }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        logAi(AiTaskRun.ERROR)
        return templateSummary()
    }
    logAi(if (text.isBlank()) AiTaskRun.ERROR else AiTaskRun.SUCCESS)
    if (text.isBlank()) return templateSummary()
    return DailySummary(facts.date, engine.id, text).also { settings.cacheOrIgnore(it) }
}
