package com.programmersbox.lnreader

import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnNovelItem
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

/** A loaded plugin takes a little over 2 MB of native memory, and loads again in well under a second. */
private val IDLE_TIME = 5.minutes

/**
 * The runtime of one installed version of the plugin [name]. [open] makes it on the first call, and again after a
 * [restart] or after no call ran for [IDLE_TIME], which is measured in [scope]. After [close] it stays closed, whoever
 * still holds it.
 */
internal class LnInstalledRuntime(
    private val name: String,
    private val scope: CoroutineScope,
    private val open: () -> LnRuntime,
) : LnRuntime {
    private val lock = Mutex()

    // These change only under the lock.
    private var runtime: LnRuntime? = null
    private var closed = false
    private var runningCalls = 0
    private var idleJob: Job? = null

    override suspend fun info(): LnPluginInfo = call { info() }

    override suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> = call { popularNovels(page, latest) }

    override suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> = call { searchNovels(term, page) }

    override suspend fun parseNovel(path: String): LnNovel = call { parseNovel(path) }

    override suspend fun parsePage(path: String, page: String): List<LnChapter> = call { parsePage(path, page) }

    override suspend fun parseChapter(path: String): String = call { parseChapter(path) }

    /** Loads the plugin's code again on its next call. Running calls fail. */
    suspend fun restart() {
        lock.withLock { runtime.also { runtime = null } }?.close()
    }

    override suspend fun close() {
        lock.withLock {
            closed = true
            idleJob?.cancel()
            runtime.also { runtime = null }
        }?.close()
    }

    private suspend fun <T> call(block: suspend LnRuntime.() -> T): T {
        lock.withLock {
            runningCalls++
            idleJob?.cancel()
        }
        try {
            return runtime().block()
        } finally {
            withContext(NonCancellable) {
                lock.withLock { if (--runningCalls == 0 && !closed) idleJob = scope.launch { closeWhenIdle() } }
            }
        }
    }

    private suspend fun runtime(): LnRuntime = lock.withLock {
        if (closed) throw LnPluginException("$name was updated or uninstalled")
        runtime ?: withContext(Dispatchers.IO) { open().also { runtime = it } }
    }

    /** A call cancels this, but maybe too late to stop it at the lock. So it also checks that no call is running. */
    private suspend fun closeWhenIdle() {
        delay(IDLE_TIME)
        val idle = lock.withLock { if (runningCalls > 0) null else runtime.also { runtime = null } }
        // A call that starts now opens a new runtime, and must not keep this one from being closed.
        withContext(NonCancellable) { idle?.close() }
    }
}
