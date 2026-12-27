package com.programmersbox.kmpuiviews.domain.aimodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Runs one answer at a time and keeps the loaded model for [idle] after the last one. Loading takes
 * seconds and holds one to two GB, so the model also goes when the app does or when an answer didn't finish.
 * Counts as in the background until [setBackground] says otherwise.
 */
class LocalModelRunner(
    private val runtime: LlmRuntime,
    private val scope: CoroutineScope,
    private val idle: Duration = 60.seconds,
    /** Runs each [check]. It can wait before it, and stop it and begin again. */
    private val aroundCheck: suspend (check: suspend () -> Unit) -> Unit = { it() },
) {
    private class Loaded(val file: File, val fast: Boolean, val session: LlmSession)

    // Held for a whole answer, so nothing can close the model while a reply is streaming.
    private val mutex = Mutex()
    private var loaded: Loaded? = null
    private var idleTimer: Job? = null

    // True until told otherwise: a process started for background work gets no lifecycle call.
    @Volatile
    private var inBackground = true

    /**
     * Answers with [file], loading it first if needed. When [fast] mode fails before its first text, slower
     * mode answers instead. [onLoad] runs just before each load and gets its mode. [onSettled] runs last, after
     * an unfinished answer has unloaded the model, and gets whether there was a full answer with text in
     * it. No other answer runs during either.
     */
    fun generate(
        file: File,
        fast: Boolean,
        system: String,
        user: String,
        onLoad: suspend (fast: Boolean) -> Unit = {},
        onSettled: suspend (answered: Boolean) -> Unit = {},
    ): Flow<String> = flow {
        mutex.withLock {
            idleTimer?.cancel()
            var finished = false
            var answered = false
            try {
                answered = answer(file, fast, system, user, onLoad)
                finished = true
            } finally {
                try {
                    if (finished && !inBackground) {
                        idleTimer = scope.launch {
                            delay(idle)
                            unload()
                        }
                    } else {
                        close()
                    }
                } finally {
                    onSettled(answered)
                }
            }
        }
    }

    /**
     * Loads [file] and runs one short prompt. Throws when the model can't be used in this mode.
     * [onLoad] runs just before the load, [onSettled] after the model is unloaded again.
     */
    suspend fun check(
        file: File,
        fast: Boolean,
        onLoad: suspend () -> Unit = {},
        onSettled: suspend () -> Unit = {},
    ): Unit = aroundCheck {
        mutex.withLock {
            // A replaced file keeps its path, so a session that is already open proves nothing.
            close()
            try {
                open(file, fast) { onLoad() }.generate("Reply with one word.", "Say OK.").collect()
            } finally {
                try {
                    close()
                } finally {
                    onSettled()
                }
            }
        }
    }

    /** Unloads the model after the running answer, then runs [block] before any other answer can load one. */
    suspend fun whileUnloaded(block: suspend () -> Unit) = mutex.withLock {
        close()
        block()
    }

    /** Unloads the model now, or right after the running answer. */
    suspend fun unload() = mutex.withLock { close() }

    fun setBackground(inBackground: Boolean) {
        this.inBackground = inBackground
        if (inBackground) scope.launch {
            mutex.withLock { if (this@LocalModelRunner.inBackground) close() }
        }
    }

    /** Returns whether the reply had any text. */
    private suspend fun FlowCollector<String>.answer(
        file: File,
        fast: Boolean,
        system: String,
        user: String,
        onLoad: suspend (fast: Boolean) -> Unit,
    ): Boolean {
        // Only a session that has answered stays loaded.
        val worked = loaded?.takeIf { it.file == file && it.fast == fast }?.session
        var shown = false
        var hasText = false
        suspend fun reply(session: LlmSession) = session.generate(system, user).collect {
            if (it.isNotEmpty()) {
                shown = true
                hasText = hasText || it.isNotBlank()
                emit(it)
            }
        }
        try {
            reply(worked ?: open(file, fast, onLoad))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // GPU errors can arrive with the first answer instead of at load.
            if (!fast || worked != null || shown) throw e
            reply(open(file, fast = false, onLoad))
        }
        return hasText
    }

    private suspend fun open(file: File, fast: Boolean, onLoad: suspend (fast: Boolean) -> Unit): LlmSession {
        close()
        onLoad(fast)
        return runtime.open(file, fast).also { loaded = Loaded(file, fast, it) }
    }

    private suspend fun close() {
        val session = loaded?.session ?: return
        loaded = null
        withContext(NonCancellable) { session.close() }
    }
}
