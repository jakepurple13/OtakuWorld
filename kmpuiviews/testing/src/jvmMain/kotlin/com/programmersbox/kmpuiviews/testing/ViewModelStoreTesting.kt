package com.programmersbox.kmpuiviews.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Clears the store and waits until every ViewModel's viewModelScope has finished cancelling.
 * Returns the cleared ViewModels.
 *
 * clear() only cancels the scopes; their coroutines finish on other threads and may still
 * dispatch to Dispatchers.Main. Calling resetMain while that happens fails with
 * "Dispatchers.Main is used concurrently with setting it", so call this before resetMain.
 * If the scopes don't finish within 5 s, fails with the stacks of the coroutine, Room and test threads.
 */
fun ViewModelStore.clearAndJoin(): List<ViewModel> {
    val viewModels = keys().mapNotNull { get(it) }
    val jobs = viewModels.map { it.viewModelScope.coroutineContext.job }
    clear()
    try {
        runBlocking { withTimeout(5_000) { jobs.joinAll() } }
    } catch (e: TimeoutCancellationException) {
        throw AssertionError("ViewModel scopes did not finish within 5 s after clear()\n${relevantThreadDumps()}", e)
    }
    return viewModels
}

private val relevantThreadNames = listOf("DefaultDispatcher", "coroutine", "room", "test")

private fun relevantThreadDumps(): String = Thread.getAllStackTraces()
    .filterKeys { thread -> relevantThreadNames.any { thread.name.contains(it, ignoreCase = true) } }
    .entries
    .joinToString("\n\n") { (thread, stack) ->
        "\"${thread.name}\" ${thread.state}\n" + stack.joinToString("\n") { "    at $it" }
    }
