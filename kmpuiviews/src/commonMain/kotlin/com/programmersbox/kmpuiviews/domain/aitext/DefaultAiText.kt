package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import com.programmersbox.telemetry.events.AiTaskRun
import com.programmersbox.telemetry.Buckets
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.platformAutomaticOrder
import com.programmersbox.kmpuiviews.utils.dispatchIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration

/**
 * Bound as a Koin single, so [generationLock] is process-wide: only one generation runs at a
 * time across all features (a local model takes one to two GB).
 */
class DefaultAiText(
    engines: List<SummaryEngine>,
    private val nanoTools: NanoTools?,
    private val settings: AiSettings = AlwaysOnAiSettings,
    order: List<SummaryEngineId> = platformAutomaticOrder,
    private val generationLock: Mutex = Mutex(),
    private val analytics: Analytics = NoOpAnalytics,
) : AiText {
    // The non-AI template is never used, whatever the order says.
    private val onDeviceOrder = order - SummaryEngineId.Template
    private val resolver = EngineResolver(engines)

    override suspend fun engineFor(feature: AiFeature<*>, inputLength: Int): AiEngineInfo? =
        withContext(Dispatchers.IO) {
            resolve(feature, inputLength)?.let { engine ->
                AiEngineInfo(engine.label(), engine.onDevice, engine.destination())
            }
        }

    override fun <I> run(feature: AiFeature<I>, input: I): Flow<String> = flow {
        val featureName = feature.telemetryName
        val started = TimeSource.Monotonic.markNow()
        fun log(engine: String, outcome: String) =
            analytics.log(AiTaskRun(featureName, engine, outcome, Buckets.durationMs(started.elapsedNow().inWholeMilliseconds)))

        val prepared = feature.prepare(input)
        val engine = resolve(feature, prepared.length)
            ?: run { log("none", AiTaskRun.UNAVAILABLE); throw noEngine() }
        if (!feature.automatic) resolver.userStarted()
        val engineName = engine.id.name.lowercase()
        val tools = nanoTools
        val task = feature.nanoTask
        try {
            generationLock.withLock {
                if (engine.id == SummaryEngineId.Nano && tools != null && task != null && tools.isReady(task, prepared.length)) {
                    emitAll(tools.run(task, prepared))
                } else {
                    // Asked of the engine that answers, under the lock, so it names the model about to run
                    val style = engine.traits().promptStyle
                    emitAll(engine.generate(feature.systemFor(style, input), feature.userPromptFor(style, input, prepared)))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log(engineName, AiTaskRun.ERROR)
            throw e
        }
        log(engineName, AiTaskRun.SUCCESS)
    }.dispatchIo()

    /** Like the default, but starts over whenever an AI setting changes, so open screens follow the switches. */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun availability(feature: AiFeature<*>, inputLength: Int, retry: Duration): Flow<AiEngineInfo?> =
        combine(settings.enabled, settings.disabled, settings.pickedModel) { _, _, _ -> }
            .flatMapLatest { pollAvailability(feature, inputLength, retry) { needsAnotherModel(feature, inputLength) } }

    /**
     * True when the picked model answers but gets facts wrong, so only a new pick can turn [feature] on. When
     * it only stands in for a picked Nano, Nano can still get ready by itself.
     */
    private suspend fun needsAnotherModel(feature: AiFeature<*>, inputLength: Int): Boolean {
        if (!feature.needsFacts) return false
        val picked = settings.pickedModel.first() ?: return false
        val engine = readyEngine(feature, inputLength) ?: return false
        return engine.runs(picked) && !engine.traits().factsChecked
    }

    /**
     * Null when the AI settings turn [feature] off, nothing on-device is ready, or the engine must not run it
     * now. Template means the resolver found nothing. Settings are read on every call, so a switch flip
     * applies right away.
     */
    private suspend fun resolve(feature: AiFeature<*>, inputLength: Int): SummaryEngine? =
        readyEngine(feature, inputLength)?.takeUnless {
            (feature.needsFacts && !it.traits().factsChecked) || (feature.automatic && resolver.waitsForTap())
        }

    /** [resolve] without asking whether the engine may run [feature] now. */
    private suspend fun readyEngine(feature: AiFeature<*>, inputLength: Int): SummaryEngine? {
        if (!settings.enabled.first()) return null
        val toggle = feature.toggle
        if (toggle != null && toggle in settings.disabled.first()) return null
        val tooLongForNano = feature.nanoMaxChars?.let { inputLength > it } == true
        val order = if (tooLongForNano) onDeviceOrder - SummaryEngineId.Nano else onDeviceOrder
        return resolver.resolve(order) { settings.pickedModel.first() }.takeIf { it.id != SummaryEngineId.Template }
    }

    private fun noEngine() = IllegalStateException("No on-device AI engine is ready")
}
