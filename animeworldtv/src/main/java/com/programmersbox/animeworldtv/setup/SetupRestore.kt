package com.programmersbox.animeworldtv.setup

import com.programmersbox.anime.shared.link.ContinueRow
import com.programmersbox.anime.shared.link.INCOGNITO_KEY
import com.programmersbox.anime.shared.link.MAX_CONTINUE_ROWS
import com.programmersbox.anime.shared.link.forBackup
import com.programmersbox.animeworldtv.extensions.addRepoLink
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.BookmarkDao
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HeatMapItem
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.favoritesdatabase.SkippedUpdateSource
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.favoritesdatabase.withoutDeleted
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpuiviews.presentation.settings.extensions.savedRepoMatching
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.Backup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds

/** The parts of a backup that a phone may restore here, with their names for the user. */
private val PARTS = mapOf(
    "favorites.json" to "Favorites",
    "lists.json" to "Lists",
    "notes.json" to "Notes",
    "bookmarks.json" to "Bookmarks",
    "notifications.json" to "Saved notifications",
    "chapters_watched.json" to "Watched episodes",
    "recently_viewed.json" to "History",
    "history.json" to "Searches",
    "heat_map.json" to "Activity",
    "source_order.json" to "Source order",
    "skipped_update_sources.json" to "Skipped sources",
    INCOGNITO_KEY to "Incognito sources",
)

/** Unpacked. A part takes several times that in memory. */
private const val MAX_PART_BYTES = 16 * 1024 * 1024
private const val MAX_BYTES = 100 * 1024 * 1024

/** Longer than any real link or name. */
private const val MAX_TEXT = 8_192
private const val MAX_REPOS = 50
private val REPO_TIME = 20.seconds

/**
 * Puts what a phone sent into this TV. It is checked first, for two reasons: the phone's backup is made for a device that
 * is empty, and nobody knows what is in the file.
 */
class SetupRestore(
    private val itemDao: ItemDao,
    private val listDao: ListDao,
    private val notesDao: NotesDao,
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao,
    private val heatMapDao: HeatMapDao,
    private val favorites: FavoritesRepository,
    private val backup: Backup,
    private val settings: NewSettingsHandling,
    private val catalogs: () -> List<KmpExternalCustomApiServicesCatalog>,
) {
    // As lenient as the backup itself: the phone's app can be newer
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    // region Backup

    /** Restores the parts of [file] with these [keys], and returns the names of those that it couldn't. */
    suspend fun backup(file: File, keys: Set<String>): List<String> {
        val allowed = keys intersect PARTS.keys
        val checkedFile = File(file.parentFile, "checked.zip")
        val checked = mutableSetOf<String>()
        ZipOutputStream(checkedFile.outputStream().buffered()).use { out ->
            // Two times, because the order in the file is up to the phone
            for (part in listOf(allowed intersect setOf(INCOGNITO_KEY), allowed - INCOGNITO_KEY)) {
                if (part.isNotEmpty()) check(file, part, out, checked)
            }
        }
        val restored = mutableSetOf<String>()
        backup.restoreBackup(checkedFile.forBackup(), checked) {
            if (it.success && it.error == null) restored += it.key
        }
        return PARTS.filterKeys { it in allowed && it !in restored }.values.toList()
    }

    /** Copies what of these [keys] can be read and is new here to [out], and adds the keys to [checked]. */
    private suspend fun check(file: File, keys: Set<String>, out: ZipOutputStream, checked: MutableSet<String>) {
        try {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                var left = MAX_BYTES
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val name = zip.nextEntry?.name ?: break
                    val isWanted = name in keys && name !in checked
                    var size = 0
                    val part = ByteArrayOutputStream()
                    // To its end also if nobody wants it: the zip would do the same, but without a limit
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        size += count
                        left -= count
                        if (left < 0) return
                        if (isWanted && size <= MAX_PART_BYTES) part.write(buffer, 0, count)
                    }
                    if (!isWanted || size > MAX_PART_BYTES) continue
                    val rows = readOrNull { newRows(name, part.toString("UTF-8")) } ?: continue
                    out.putNextEntry(ZipEntry(name))
                    out.write(rows.toByteArray())
                    checked += name
                }
            }
        } catch (_: IOException) {
            // The rest of the file can't be read
        } catch (_: IllegalArgumentException) {
            // A name in it isn't text
        }
    }

    private inline fun readOrNull(read: () -> String): String? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // The message would show what is in it
        null
    }

    /** The rows of [text] without those that are deleted, or that are here already and not older. */
    private suspend fun newRows(key: String, text: String): String = when (key) {
        INCOGNITO_KEY -> incognitoSources(text)
        "lists.json" -> lists(text)
        "favorites.json" -> newRows(text, itemDao.getAllFavoritesSync(), DbModel::url, DbModel::updatedAt, DbModel::isDeleted)
        "chapters_watched.json" ->
            newRows(text, itemDao.getAllChaptersSync(), ChapterWatched::url, ChapterWatched::updatedAt, ChapterWatched::isDeleted)

        "notes.json" -> newRows(text, notesDao.getAllNotesSync(), NoteItem::itemUrl, { maxOf(it.timestamp, it.updatedAt) }, NoteItem::isDeleted)
        "bookmarks.json" -> newRows(
            text, bookmarkDao.getAllBookmarksSync(), BookmarkedChapter::chapterUrl, BookmarkedChapter::timestamp, BookmarkedChapter::isDeleted,
        )

        "notifications.json" ->
            newRows(text, itemDao.getAllNotifications(), NotificationItem::url, NotificationItem::createdAt, NotificationItem::isDeleted)

        "recently_viewed.json" ->
            newRows(text, historyDao.getAllRecentlyViewedSync(), RecentModel::url, RecentModel::timestamp, RecentModel::isDeleted)

        "history.json" -> newRows(text, historyDao.getAllHistorySync(), HistoryItem::searchText, HistoryItem::time, HistoryItem::isDeleted)
        // The higher count of a day
        "heat_map.json" -> newRows(text, heatMapDao.getAllHeatMapsSync(), HeatMapItem::time, { it.count.toLong() }, HeatMapItem::isDeleted)
        "source_order.json" -> newRows(text, itemDao.getSourceOrderSync(), SourceOrder::source, SourceOrder::updatedAt, SourceOrder::isDeleted)
        "skipped_update_sources.json" ->
            newRows(text, itemDao.getAllSkippedUpdateSourcesSync(), SkippedUpdateSource::source, { 0 }, { false })

        else -> error(key)
    }

    private inline fun <reified T, K> newRows(
        text: String,
        here: List<T>,
        key: (T) -> K,
        time: (T) -> Long,
        isDeleted: (T) -> Boolean,
    ): String {
        val times = here.filterNot(isDeleted).associate { key(it) to time(it) }
        val rows = json.decodeFromString<List<T>>(text).filter { row ->
            val timeHere = times[key(row)]
            !isDeleted(row) && (timeHere == null || timeHere < time(row))
        }
        return json.encodeToString(rows)
    }

    /** Restoring adds rows, but changes none. So what is incognito on the phone is made so here first. */
    private suspend fun incognitoSources(text: String): String {
        val rows = json.decodeFromString<List<IncognitoSource>>(text).filterNot { it.isDeleted }
        val here = itemDao.getAllIncognitoSourcesSync().associate { it.source to it.isIncognito }
        rows.forEach { if (it.isIncognito && here[it.source] == false) itemDao.updateIncognitoSource(it.source, true) }
        return json.encodeToString(rows.filterNot { it.source in here })
    }

    /**
     * Restoring adds lists and titles, but changes none. So a list that is locked on the phone is locked here first, before
     * it gets more titles.
     */
    private suspend fun lists(text: String): String {
        val lists = json.decodeFromString<List<CustomList>>(text).filterNot { it.item.isDeleted }.map { sent ->
            val list = sent.withoutDeleted()
            val here = listDao.getCustomListItem(list.item.uuid) ?: return@map list
            if (list.item.useBiometric && !here.item.useBiometric) listDao.updateBiometric(list.item.uuid, true)
            // The same title has another ID if it was added here too
            val titles = here.list.mapTo(HashSet()) { it.url }
            list.copy(list = list.list.filterNot { it.url in titles })
        }
        return json.encodeToString(lists)
    }

    // endregion

    /** The newest of these [rows], except those that are here with a later time. */
    suspend fun continueWatching(rows: List<ContinueRow>) {
        val now = System.currentTimeMillis()
        rows.filter { it.isUsable() }.sortedByDescending { it.time }.take(MAX_CONTINUE_ROWS).forEach { row ->
            if (favorites.isIncognito(row.source) || favorites.isIncognito(row.itemUrl)) return@forEach
            val time = row.time.coerceAtMost(now)
            historyDao.runInTransaction {
                val timeHere = historyDao.getContinueWatchingTime(row.itemUrl)
                if (timeHere == null || timeHere < time) historyDao.saveContinueWatching(
                    ContinueWatching(
                        itemUrl = row.itemUrl,
                        source = row.source,
                        title = row.title,
                        imageUrl = row.imageUrl,
                        episodeUrl = row.episodeUrl,
                        episodeName = row.episodeName,
                        positionMs = row.positionMs.coerceAtLeast(0),
                        durationMs = row.durationMs.coerceAtLeast(0),
                        time = time,
                    )
                )
            }
        }
    }

    private fun ContinueRow.isUsable() = itemUrl.isNotBlank() && source.isNotBlank() && episodeUrl.isNotBlank() &&
        listOf(itemUrl, source, title, imageUrl, episodeUrl, episodeName).all { it.length <= MAX_TEXT }

    /** Adds the repos that work, and returns the others. */
    suspend fun repos(links: List<String>): List<String> = links.take(MAX_REPOS).filterNot { link ->
        savedRepoMatching(link, settings.customUrls.first()) != null || link.length <= MAX_TEXT && isAdded(link)
    }

    private suspend fun isAdded(link: String): Boolean {
        var checked: String? = null
        withTimeoutOrNull(REPO_TIME) { addRepoLink(link, emptyList(), catalogs()) { checked = it } }
        settings.addCustomUrl(checked ?: return false)
        return true
    }
}
