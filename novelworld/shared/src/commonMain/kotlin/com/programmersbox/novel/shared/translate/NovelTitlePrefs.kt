package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.translation.TitleMapFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** [remember] says whether [source] and [target] are saved for the title (the reader's Remember switch). */
@Serializable
data class NovelTitleLanguages(
    val enabled: Boolean,
    val source: String?,
    val target: String?,
    val remember: Boolean = true,
)

interface NovelTitlePrefs {
    suspend fun get(itemUrl: String): NovelTitleLanguages?
    suspend fun set(itemUrl: String, value: NovelTitleLanguages)
    fun observe(itemUrl: String): Flow<NovelTitleLanguages?>

    /** Target languages picked in the reader, most recent first. */
    suspend fun recentTargets(): List<String>
    suspend fun addRecentTarget(code: String)
}

class DiskNovelTitlePrefs(file: String) : NovelTitlePrefs {
    private val titles = TitleMapFile(file, NovelTitleLanguages.serializer())
    private val changes = MutableStateFlow(0)

    override suspend fun get(itemUrl: String): NovelTitleLanguages? = withContext(Dispatchers.IO) { titles.get(itemUrl) }

    override suspend fun set(itemUrl: String, value: NovelTitleLanguages) = withContext(Dispatchers.IO) {
        titles.set(itemUrl, value)
        changes.update { it + 1 }
    }

    override fun observe(itemUrl: String): Flow<NovelTitleLanguages?> = changes.map { get(itemUrl) }.distinctUntilChanged()

    override suspend fun recentTargets(): List<String> = withContext(Dispatchers.IO) { titles.recentTargets() }

    override suspend fun addRecentTarget(code: String) = withContext(Dispatchers.IO) { titles.addRecentTarget(code) }
}

/** For incognito sources: reads the recent targets from [disk] and writes nothing. */
class MemoryNovelTitlePrefs(private val disk: NovelTitlePrefs) : NovelTitlePrefs {
    private val titles = MutableStateFlow(emptyMap<String, NovelTitleLanguages>())

    override suspend fun get(itemUrl: String): NovelTitleLanguages? = titles.value[itemUrl]

    override suspend fun set(itemUrl: String, value: NovelTitleLanguages) = titles.update { it + (itemUrl to value) }

    override fun observe(itemUrl: String): Flow<NovelTitleLanguages?> = titles.map { it[itemUrl] }.distinctUntilChanged()

    override suspend fun recentTargets(): List<String> = disk.recentTargets()

    override suspend fun addRecentTarget(code: String) = Unit
}
