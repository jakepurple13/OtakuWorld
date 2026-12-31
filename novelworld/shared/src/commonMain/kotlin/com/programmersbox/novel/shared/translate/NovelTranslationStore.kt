package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.translation.normalizeLang
import com.programmersbox.kmpuiviews.translation.primaryLang
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class SavedBlock(val text: String, val edited: Boolean = false)

/** A chapter's translation into [target]. [blocks] are keyed by [TranslatableBlock.key]. */
@Serializable
data class SavedChapter(
    val version: Int = 1,
    val itemUrl: String,
    val chapterUrl: String,
    val source: String,
    val target: String,
    val blocks: Map<String, SavedBlock>,
    val complete: Boolean,
    /** Auto-detect found [source] or confirmed it. Otherwise it was stated, so auto-detect checks it first. */
    val detected: Boolean = false,
)

/** [chapters] counts a chapter once, however many languages it is saved in; [bytes] is all of them. */
data class StoreUsage(val chapters: Int, val bytes: Long)

interface NovelTranslationStore {
    suspend fun load(itemUrl: String, chapterUrl: String, target: String): SavedChapter?
    suspend fun save(chapter: SavedChapter)
    suspend fun delete(itemUrl: String, chapterUrl: String, target: String)

    /** Chapter URL to the targets it is completely translated into. */
    fun completeTargets(itemUrl: String): Flow<Map<String, Set<String>>>
    val usage: Flow<StoreUsage>

    /** Removes the chapter text. Title languages stay. */
    suspend fun clear()
}

/** The saved text usable for [source]: other languages' unedited blocks are dropped and the chapter is then incomplete. */
fun SavedChapter.validFor(source: String): SavedChapter =
    if (this.source.normalizeLang().primaryLang() == source.normalizeLang().primaryLang()) this
    else copy(source = source, blocks = blocks.filterValues { it.edited }, complete = false, detected = false)
