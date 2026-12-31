package com.programmersbox.novel.shared.translate

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Decides whether a reader's writes still reach the disk, so that work begun before incognito can't save after it. */
internal class DiskGate {
    private val holds = MutableStateFlow(0)
    private val writing = Mutex()
    private var closed = false

    /** Writes wait until as many calls of [release]. */
    fun hold() = holds.update { it + 1 }

    fun release() = holds.update { it - 1 }

    /** For good: writes that wait, and later ones, do nothing. Returns once one that had begun is done. */
    suspend fun close() = writing.withLock { closed = true }

    suspend fun write(block: suspend () -> Unit) {
        holds.first { it == 0 }
        writing.withLock { if (!closed) block() }
    }
}

/** [disk] behind [gate]. Deleting isn't held back: it leaves nothing behind. */
internal class GatedNovelTranslationStore(
    private val disk: NovelTranslationStore,
    private val gate: DiskGate,
) : NovelTranslationStore by disk {
    override suspend fun save(chapter: SavedChapter) = gate.write { disk.save(chapter) }
}

internal class GatedNovelTitlePrefs(private val disk: NovelTitlePrefs, private val gate: DiskGate) : NovelTitlePrefs by disk {
    override suspend fun set(itemUrl: String, value: NovelTitleLanguages) = gate.write { disk.set(itemUrl, value) }
    override suspend fun addRecentTarget(code: String) = gate.write { disk.addRecentTarget(code) }
}
