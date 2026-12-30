package com.programmersbox.novel.shared.translate

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Translations kept only while the app runs, for incognito sources. */
class MemoryNovelTranslationStore : NovelTranslationStore {
    private data class Key(val itemUrl: String, val chapterUrl: String, val target: String)

    private val chapters = MutableStateFlow(emptyMap<Key, SavedChapter>())

    override suspend fun load(itemUrl: String, chapterUrl: String, target: String): SavedChapter? =
        chapters.value[Key(itemUrl, chapterUrl, target)]

    override suspend fun save(chapter: SavedChapter) =
        chapters.update { it + (Key(chapter.itemUrl, chapter.chapterUrl, chapter.target) to chapter) }

    override suspend fun delete(itemUrl: String, chapterUrl: String, target: String) =
        chapters.update { it - Key(itemUrl, chapterUrl, target) }

    override fun completeTargets(itemUrl: String): Flow<Map<String, Set<String>>> = chapters
        .map { saved ->
            saved.values
                .filter { it.itemUrl == itemUrl && it.complete }
                .groupBy({ it.chapterUrl }, { it.target })
                .mapValues { it.value.toSet() }
        }
        .distinctUntilChanged()

    /** Nothing is on disk, so no bytes. */
    override val usage: Flow<StoreUsage> = chapters
        .map { saved -> StoreUsage(saved.keys.distinctBy { it.itemUrl to it.chapterUrl }.size, 0) }
        .distinctUntilChanged()

    override suspend fun clear() {
        chapters.value = emptyMap()
    }
}
