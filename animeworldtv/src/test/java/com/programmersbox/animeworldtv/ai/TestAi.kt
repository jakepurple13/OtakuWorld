package com.programmersbox.animeworldtv.ai

import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AutomaticAi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration

/** A model that answers with [answers]. It fails for any other feature. */
class TestAi(private vararg val answers: Pair<AiFeature<*>, String>) : AiText {
    /** While set, an answer comes only once this is complete. */
    var gate: CompletableDeferred<Unit>? = null

    /** What it was asked. */
    val prompts = CopyOnWriteArrayList<String>()
    val stopped = AtomicInteger()
    val answered = AtomicInteger()

    override suspend fun engineFor(feature: AiFeature<*>, inputLength: Int) = AiEngineInfo("Model", onDevice = true, destination = null)

    override fun <I> run(feature: AiFeature<I>, input: I): Flow<String> = flow {
        prompts += feature.prepare(input)
        try {
            gate?.await()
        } catch (e: CancellationException) {
            stopped.incrementAndGet()
            throw e
        }
        emit(answers.first { it.first == feature }.second)
        answered.incrementAndGet()
    }

    override fun automatic(feature: AiFeature<*>, visible: Flow<Boolean>, retry: Duration) = flowOf(AutomaticAi.Ready)
    override suspend fun userStarted() = Unit
}
