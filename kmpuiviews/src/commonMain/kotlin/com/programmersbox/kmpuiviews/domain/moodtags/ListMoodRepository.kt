package com.programmersbox.kmpuiviews.domain.moodtags

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.isLocked
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.ListMoodRow
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.ListMoodInput
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.events.MoodTagAdded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.fold
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/**
 * Moods on custom lists, stored on this device only. A list shows the moods the user pinned plus
 * the most common ones among its titles. Names compare case-insensitively.
 */
class ListMoodRepository(
    private val dao: ItemDao,
    private val listDao: ListDao,
    private val aiText: AiText,
    private val moods: MoodRepository,
    private val analytics: Analytics = NoOpAnalytics,
    private val features: PlatformFeatures = platformFeatures,
) {
    private val serializer = ListSerializer(String.serializer())

    // Every edit is read-modify-write; without this, fast taps overwrite each other
    private val writeLock = Mutex()

    /** list uuid → moods, for every list. Rows for lists that no longer exist are ignored. */
    val lists: Flow<Map<String, ListMoods>> =
        combine(listDao.getAllLists(), dao.allMoodRows(), dao.listMoodsFlow()) { lists, titleRows, listRows ->
            val titleMoods = titleRows.associate { it.url to decode(it.moods) }
            val pinnedByList = listRows.associate { it.listUuid to decode(it.moods) }
            lists.associate { list ->
                val uuid = list.item.uuid
                val pinned = pinnedByList[uuid].orEmpty()
                uuid to ListMoods(
                    uuid = uuid,
                    pinned = pinned,
                    fromTitles = moodsFromTitles(list.list.map { titleMoods[it.url].orEmpty() }, pinned),
                    locked = list.item.isLocked(features),
                    updatedAt = list.item.time,
                )
            }
        }

    fun moods(uuid: String): Flow<ListMoods?> = lists.map { it[uuid] }

    suspend fun toggle(uuid: String, mood: String) {
        var added = false
        update(uuid) { current ->
            if (current.any { it.equals(mood, ignoreCase = true) }) current.without(mood)
            else (current + mood).also { added = true }
        }
        if (added) analytics.log(MoodTagAdded(if (Moods.isBuiltIn(mood)) MoodTagAdded.PRESET else MoodTagAdded.CUSTOM))
    }

    /** Pins [mood] to the list; a mood already pinned stays as it is. */
    suspend fun pin(uuid: String, mood: String) {
        var added = false
        update(uuid) { current ->
            if (current.any { it.equals(mood, ignoreCase = true) }) current else (current + mood).also { added = true }
        }
        if (added) analytics.log(MoodTagAdded(if (Moods.isBuiltIn(mood)) MoodTagAdded.PRESET else MoodTagAdded.CUSTOM))
    }

    suspend fun remove(uuid: String, mood: String) = update(uuid) { it.without(mood) }

    /**
     * Pins the user's own mood to the list. A name matching a built-in or an existing custom mood
     * reuses that one. Returns false when the name is blank.
     */
    suspend fun create(uuid: String, raw: String): Boolean {
        val name = Moods.cleanCustom(raw) ?: return false
        val canonical = (Moods.builtIn + moods.customMoods.first()).firstOrNull { it.equals(name, ignoreCase = true) } ?: name
        update(uuid) { current -> if (current.none { it.equals(canonical, ignoreCase = true) }) current + canonical else current }
        analytics.log(MoodTagAdded(if (Moods.isBuiltIn(canonical)) MoodTagAdded.PRESET else MoodTagAdded.CUSTOM))
        return true
    }

    suspend fun delete(uuid: String) = writeLock.withLock { dao.deleteListMoods(uuid) }

    /**
     * Asks the AI for up to 3 moods from the built-in ones plus the user's own, and pins them to the
     * list. Returns false when there's no engine, the AI fails, or it picks nothing from the list.
     */
    suspend fun suggest(uuid: String): Boolean {
        val list = listDao.getCustomListItem(uuid) ?: return false
        val choices = Moods.builtIn + moods.customMoods.first()
        val input = ListMoodInput(list.item.name, list.item.description, list.list.map { it.title }, choices)
        val raw = try {
            aiText.run(AiFeature.ListMoods, input).fold("") { acc, delta -> acc + delta }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        val picked = AiFeature.ListMoods.finish(raw, input).lines().filter { it.isNotEmpty() }
        if (picked.isEmpty()) return false
        // Read the moods again under the lock: the user may have edited them while the AI worked
        update(uuid) { current -> current + picked.filter { pick -> current.none { it.equals(pick, ignoreCase = true) } } }
        analytics.log(MoodTagAdded(MoodTagAdded.AI))
        return true
    }

    private suspend fun update(uuid: String, change: (List<String>) -> List<String>) = writeLock.withLock {
        val unique = change(decode(dao.listMoodsOnce(uuid)?.moods)).distinctBy { it.lowercase() }
        if (unique.isEmpty()) {
            dao.deleteListMoods(uuid)
        } else {
            dao.upsertListMoods(ListMoodRow(uuid, Json.encodeToString(serializer, unique), Clock.System.now().toEpochMilliseconds()))
        }
    }

    private fun decode(json: String?): List<String> =
        json?.let { runCatching { Json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    private fun List<String>.without(mood: String) = filterNot { it.equals(mood, ignoreCase = true) }
}
