package com.programmersbox.kmpuiviews.domain.aitext

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class RewriteStyle { Rephrase, Shorten, Elaborate, Friendly, Professional, Emojify }

data class AiEngineInfo(val label: String, val onDevice: Boolean, val destination: String?)

sealed interface AiTextState {
    data object Idle : AiTextState
    data object Loading : AiTextState
    data class Streaming(val text: String, val engine: AiEngineInfo) : AiTextState
    data class Done(val text: String, val engine: AiEngineInfo) : AiTextState
    /** [message] is for logs only; the UI shows the localized `ai_error` string. */
    data class Error(val message: String) : AiTextState
}

/** Whether a feature that starts by itself may do so now. */
sealed interface AutomaticAi {
    data object Off : AutomaticAi

    /** Only a tap is missing, because a model closed the app. [AiText.userStarted] ends it. */
    data object WaitsForTap : AutomaticAi
    data object Ready : AutomaticAi
}

interface AiText {
    /**
     * Null when no on-device engine is ready for [feature] with input of [inputLength] characters
     * (the length after [AiFeature.prepare]). Re-checks status on every call.
     */
    suspend fun engineFor(feature: AiFeature<*>, inputLength: Int = 0): AiEngineInfo?

    /** Streams the reply as deltas. Throws [IllegalStateException] on collect when no engine is ready. */
    fun <I> run(feature: AiFeature<I>, input: I): Flow<String>

    /**
     * Emits null and re-checks every [retry] until an engine is ready, then emits it and completes.
     * Nano can still be downloading, or AICore not bound yet, when a screen opens.
     */
    fun availability(
        feature: AiFeature<*>,
        inputLength: Int = 0,
        retry: Duration = 2.seconds,
    ): Flow<AiEngineInfo?> = pollAvailability(feature, inputLength, retry)

    /**
     * [availability] for a feature that starts by itself. It also tells when only a tap is missing, and
     * re-checks only while [visible].
     */
    fun automatic(feature: AiFeature<*>, visible: Flow<Boolean>, retry: Duration = 2.seconds): Flow<AutomaticAi>

    /** Call when the user starts AI without running a feature. Features that start by themselves may run again. */
    suspend fun userStarted()
}

/** Emits null and re-checks every [retry] until [AiText.engineFor] finds an engine, then emits it and completes. */
fun AiText.pollAvailability(feature: AiFeature<*>, inputLength: Int, retry: Duration): Flow<AiEngineInfo?> = flow {
    while (true) {
        val engine = engineFor(feature, inputLength)
        emit(engine)
        if (engine != null) return@flow
        delay(retry)
    }
}
