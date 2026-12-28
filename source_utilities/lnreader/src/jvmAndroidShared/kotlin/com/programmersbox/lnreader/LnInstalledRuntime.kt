package com.programmersbox.lnreader

import com.programmersbox.lnreader.runtime.LnChapter
import com.programmersbox.lnreader.runtime.LnNovel
import com.programmersbox.lnreader.runtime.LnNovelItem
import com.programmersbox.lnreader.runtime.LnPluginException
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.lnreader.runtime.LnRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The runtime of one installed version of the plugin [name]. [open] makes it on the first call, and again after a
 * [restart]. After [close] it stays closed, whoever still holds it.
 */
internal class LnInstalledRuntime(private val name: String, private val open: () -> LnRuntime) : LnRuntime {
    private val lock = Mutex()

    // These change only under the lock.
    private var runtime: LnRuntime? = null
    private var closed = false

    override suspend fun info(): LnPluginInfo = runtime().info()

    override suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem> = runtime().popularNovels(page, latest)

    override suspend fun searchNovels(term: String, page: Int): List<LnNovelItem> = runtime().searchNovels(term, page)

    override suspend fun parseNovel(path: String): LnNovel = runtime().parseNovel(path)

    override suspend fun parsePage(path: String, page: String): List<LnChapter> = runtime().parsePage(path, page)

    override suspend fun parseChapter(path: String): String = runtime().parseChapter(path)

    /** Loads the plugin's code again on its next call. Running calls fail. */
    suspend fun restart() {
        lock.withLock { runtime.also { runtime = null } }?.close()
    }

    override suspend fun close() {
        lock.withLock {
            closed = true
            runtime.also { runtime = null }
        }?.close()
    }

    private suspend fun runtime(): LnRuntime = lock.withLock {
        if (closed) throw LnPluginException("$name was updated or uninstalled")
        runtime ?: withContext(Dispatchers.IO) { open().also { runtime = it } }
    }
}
