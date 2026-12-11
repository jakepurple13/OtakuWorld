package com.programmersbox.manga.shared.translate

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The Android translation FIFO, persisted as JSON so it survives process death. Every change
 * goes through [edit], which also guards [runnerActive]: the runner decides to stop and a newly
 * ready chapter decides to start a runner under the same lock, so neither is lost.
 */
class ChapterTranslateStore(private val file: File) {
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow<List<QueuedChapter>>(emptyList())
    private var loaded = false

    /** True while a runner in this process is draining the FIFO. Set under the lock; read outside it as a hint. */
    @Volatile
    var runnerActive = false
        private set

    /** The chapter the runner is translating now, so a cancel can stop it. */
    private var current: Pair<String, Job>? = null

    val entries: StateFlow<List<QueuedChapter>> get() = state.asStateFlow()

    suspend fun load() {
        edit { }
    }

    /** Runs [block] on the FIFO under the lock and saves what it returns as the new FIFO. */
    suspend fun <T> edit(block: Scope.() -> T): T = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!loaded) {
                state.value = runCatching { json.decodeFromString<List<QueuedChapter>>(file.readText()) }.getOrDefault(emptyList())
                loaded = true
            }
            val scope = Scope(state.value)
            val result = scope.block()
            // Bounded: the file is rewritten on every page.
            val next = scope.entries.prunedFinished()
            if (next != state.value) {
                state.value = next
                file.parentFile?.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(json.encodeToString(next))
                tmp.renameTo(file)
            }
            result
        }
    }

    inner class Scope(var entries: List<QueuedChapter>) {
        var runnerActive: Boolean
            get() = this@ChapterTranslateStore.runnerActive
            set(value) {
                this@ChapterTranslateStore.runnerActive = value
            }

        fun update(runId: String, transform: QueuedChapter.() -> QueuedChapter) {
            entries = entries.map { if (it.runId == runId) it.transform() else it }
        }

        fun setCurrent(chapterUrl: String?, job: Job?) {
            current = if (chapterUrl != null && job != null) chapterUrl to job else null
        }

        /** Stops the running chapter when it is [chapterUrl]; returns its job to join outside the lock. */
        fun stopCurrent(chapterUrl: String): Job? =
            current?.takeIf { it.first == chapterUrl }?.second?.also { it.cancel() }
    }
}
