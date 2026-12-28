package com.programmersbox.animeworldtv.ai

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.domain.aimodel.recommend
import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AutomaticAi
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlinx.coroutines.withContext

/** A TV sold with 4 GB reports less, because a part of it is taken before Android starts. */
private const val MIN_MEMORY_BYTES = 3_500_000_000L

/**
 * Whether this TV runs AI. Where it doesn't, nothing of AI may be made, not even to ask what there is.
 *
 * @param loadLibrary throws when the native library of the models doesn't load
 */
class TvAi(private val device: DeviceSpecs, loadLibrary: () -> Unit) {
    /** Whether the TV is large enough. That can be asked anywhere. */
    val fits: Boolean = device.runsLocalModels && device.totalMemoryBytes >= MIN_MEMORY_BYTES

    private val isLoaded by lazy { runCatching(loadLibrary).isSuccess }

    /** The first call loads the library. */
    suspend fun runs(): Boolean = fits && withContext(Dispatchers.IO) { isLoaded }

    /** The larger model only where it is the recommended one. There is no file picker for a model of the user's own. */
    fun offers(id: AiModelId): Boolean = when (id) {
        AiModelId.Own -> false
        AiModelId.Qwen3 -> recommend(device, hasNano = false).id == id
        AiModelId.Nano, AiModelId.Qwen3Light -> true
    }
}

/** For a TV without AI. */
object NoAiText : AiText {
    override suspend fun engineFor(feature: AiFeature<*>, inputLength: Int): AiEngineInfo? = null
    override fun <I> run(feature: AiFeature<I>, input: I): Flow<String> = flow { error("This TV has no AI") }
    override fun availability(feature: AiFeature<*>, inputLength: Int, retry: Duration): Flow<AiEngineInfo?> = flowOf(null)
    override fun automatic(feature: AiFeature<*>, visible: Flow<Boolean>, retry: Duration): Flow<AutomaticAi> = flowOf(AutomaticAi.Off)
    override suspend fun userStarted() = Unit
}

/** What starts by itself on a page also ends when the page isn't on screen anymore. The shared code would finish it. */
class OnScreenAiText(private val aiText: AiText) : AiText by aiText {
    override fun automatic(feature: AiFeature<*>, visible: Flow<Boolean>, retry: Duration): Flow<AutomaticAi> =
        combine(aiText.automatic(feature, visible, retry), visible) { ai, isVisible -> if (isVisible) ai else AutomaticAi.Off }
            .distinctUntilChanged()
}

/**
 * Runs [check], which loads a model, while no episode plays. An episode stops it, and it begins again afterwards. What it throws
 * meanwhile says nothing about the model.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun checkBetweenEpisodes(watching: Flow<Boolean>, check: suspend () -> Unit) = watching.distinctUntilChanged()
    .transformLatest { isWatching ->
        if (isWatching) return@transformLatest
        try {
            check()
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            throw e
        }
        emit(Unit)
    }
    .first()

/** An [engine] that isn't there while an episode plays. An answer that has begun then fails, so its feature does without. */
class QuietEngine(
    private val engine: SummaryEngine,
    private val ai: TvAi,
    private val watching: Flow<Boolean>,
) : SummaryEngine by engine {
    override suspend fun status(): EngineStatus =
        if (watching.first() || !ai.runs()) EngineStatus.Unavailable else engine.status()

    override fun summarize(facts: DailyFacts): Flow<String> = engine.summarize(facts).untilWatching()
    override fun generate(system: String, user: String): Flow<String> = engine.generate(system, user).untilWatching()

    /** Fails only after the answer has stopped, and its model is unloaded. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Flow<String>.untilWatching(): Flow<String> = watching.distinctUntilChanged()
        .transformLatest { isWatching ->
            check(!isWatching) { "An episode plays" }
            emitAll(this@untilWatching)
            // The end, because the changes have none
            emit(null)
        }
        .takeWhile { it != null }
        .filterNotNull()
}
