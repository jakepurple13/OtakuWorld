package com.programmersbox.novel.shared.translate

import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Null when [block] fails, whatever the reason. Only our own cancellation goes on. */
internal suspend fun <T> orNull(what: String, block: suspend () -> T): T? = try {
    block()
} catch (e: Throwable) {
    currentCoroutineContext().ensureActive()
    println("novel translations: not $what: $e")
    null
}

/**
 * A state that changes when [flow] does, without a coroutine while nobody collects it. Collectors get [current] too:
 * what [flow] has queued may be from the chapter before.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
internal class DerivedStateFlow<T>(private val flow: Flow<*>, private val current: () -> T) : StateFlow<T> {
    override val value: T get() = current()
    override val replayCache: List<T> get() = listOf(value)
    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        flow.map { current() }.distinctUntilChanged().collect(collector)
        awaitCancellation()
    }
}
