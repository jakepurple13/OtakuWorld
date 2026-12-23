package com.programmersbox.kmpuiviews.dailyoverview

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.ThinkingConfig
import com.programmersbox.kmpuiviews.domain.aimodel.LlmRuntime
import com.programmersbox.kmpuiviews.domain.aimodel.LlmSession
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.utils.OtakuLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Runs `.litertlm` files through LiteRT-LM. One thread makes every engine call. */
class LiteRtRuntime(private val context: Context) : LlmRuntime {
    private val owner = Executors.newSingleThreadExecutor { Thread(it, "litert-lm") }.asCoroutineDispatcher()

    override suspend fun open(file: File, fast: Boolean): LlmSession {
        var opened: Engine? = null
        try {
            return withContext(owner) {
                // LiteRT can't create this folder itself. Without it the weight cache can't be written, so
                // every load keeps the repacked weights in RAM and low-memory phones kill the app.
                val cacheDir = LocalModels.cacheDirOf(file, File(context.cacheDir, "models")).apply { mkdirs() }
                val engine = Engine(
                    EngineConfig(
                        modelPath = file.path,
                        backend = if (fast) Backend.GPU() else Backend.CPU(),
                        maxNumTokens = MAX_TOKENS,
                        cacheDir = cacheDir.path,
                    )
                )
                // When this throws there is nothing to free, and close() would throw too.
                engine.initialize()
                opened = engine
                LiteRtSession(engine, owner)
            }
        } catch (e: CancellationException) {
            // Loading can't be interrupted: withContext drops the loaded engine of a cancelled caller.
            withContext(NonCancellable + owner) { opened?.close() }
            throw e
        }
    }

    private class LiteRtSession(private val engine: Engine, private val owner: CoroutineDispatcher) : LlmSession {
        override fun generate(system: String, user: String): Flow<String> = channelFlow {
            val conversation = engine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(system),
                    thinkingConfig = ThinkingConfig(false),
                    maxOutputToken = MAX_OUTPUT_TOKENS,
                )
            )
            try {
                val ended = CompletableDeferred<Unit>()
                // The library's own Flow stops listening when cancelled while the model keeps running.
                conversation.sendMessageStream(user, object : MessageCallback {
                    override fun onMessage(message: Message) {
                        trySend(message.toString())
                    }

                    override fun onDone() {
                        ended.complete(Unit)
                    }

                    override fun onError(throwable: Throwable) {
                        ended.completeExceptionally(throwable)
                    }
                })
                try {
                    ended.await()
                } catch (e: CancellationException) {
                    withContext(NonCancellable) {
                        // A cancel sent before the model has started is lost, so repeat it.
                        val cancelled = TimeSource.Monotonic.markNow()
                        var warned = false
                        while (!ended.isCompleted) {
                            conversation.cancelProcess()
                            withTimeoutOrNull(100.milliseconds) { ended.join() }
                            if (!warned && !ended.isCompleted && cancelled.elapsedNow() > 5.seconds) {
                                warned = true
                                OtakuLogger.w("LiteRtRuntime", "The model is still replying 5 seconds after it was cancelled")
                            }
                        }
                    }
                    throw e
                }
            } finally {
                conversation.close()
            }
        }
            // trySend must never drop text, however slow the reader.
            .buffer(Channel.UNLIMITED)
            .flowOn(owner)

        override suspend fun close() = withContext(owner) { engine.close() }
    }

    private companion object {
        const val MAX_TOKENS = 4096
        const val MAX_OUTPUT_TOKENS = 512
    }
}
