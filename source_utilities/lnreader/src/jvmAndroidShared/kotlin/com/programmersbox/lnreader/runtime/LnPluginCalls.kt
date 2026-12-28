package com.programmersbox.lnreader.runtime

/** What a source needs from a plugin. */
interface LnPluginCalls {
    suspend fun popularNovels(page: Int, latest: Boolean): List<LnNovelItem>
    suspend fun searchNovels(term: String, page: Int): List<LnNovelItem>
    suspend fun parseNovel(path: String): LnNovel
    suspend fun parsePage(path: String, page: String): List<LnChapter>
    suspend fun parseChapter(path: String): String
}
