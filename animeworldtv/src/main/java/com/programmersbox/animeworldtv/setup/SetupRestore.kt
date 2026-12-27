package com.programmersbox.animeworldtv.setup

import android.util.Log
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
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeToSequence
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SetupRestore"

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

/** Unpacked. The backup takes a few times that in memory for one part. */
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

    /**
     * Copies what of these [keys] can be read and is new here to [out], and adds the keys to [checked]. A part is read and
     * written row by row, so it is never in memory as a whole. What was written of a part that can't be read stays in [out],
     * but nobody reads it without its key.
     */
    private suspend fun check(file: File, keys: Set<String>, out: ZipOutputStream, checked: MutableSet<String>) {
        val seen = mutableSetOf<String>()
        try {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                val part = PartStream(zip)
                while (true) {
                    val name = zip.nextEntry?.name ?: break
                    if (name in keys && seen.add(name)) {
                        part.start()
                        out.putNextEntry(ZipEntry(name))
                        if (canRead(name) { copyNewRows(name, part, out) }) checked += name
                    }
                    if (!part.skipRest()) return
                }
            }
        } catch (_: IOException) {
            // The rest of the file can't be read
        } catch (_: IllegalArgumentException) {
            // A name in it isn't text
        }
    }

    /** The part of the [zip] that is read now. Throws when a part, or all of them together, have too many bytes. */
    private class PartStream(private val zip: ZipInputStream) : InputStream() {
        private var left = MAX_BYTES
        private var leftOfPart = 0

        fun start() {
            leftOfPart = MAX_PART_BYTES
        }

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xFF }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = zip.read(buffer, offset, length)
            if (count > 0) {
                left -= count
                leftOfPart -= count
                if (left < 0 || leftOfPart < 0) throw IOException("Too big")
            }
            return count
        }

        /** The zip would do the same for the next part, but without a limit. False if there is too much. */
        fun skipRest(): Boolean {
            val buffer = ByteArray(64 * 1024)
            while (left >= 0) {
                val count = zip.read(buffer)
                if (count < 0) return true
                left -= count
            }
            return false
        }
    }

    /** Whatever goes wrong, also with too little memory, is only about this part. */
    private inline fun canRead(key: String, read: () -> Unit): Boolean = try {
        read()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // The message would show what is in it
        Log.w(TAG, "$key can't be read: ${e::class.simpleName}")
        false
    }

    /** Copies the rows without those that are deleted, or that are here already and not older. */
    private suspend fun copyNewRows(key: String, from: InputStream, to: OutputStream): Unit = when (key) {
        INCOGNITO_KEY -> copyIncognitoSources(from, to)
        "lists.json" -> copyLists(from, to)
        "favorites.json" -> copyNewRows(
            from, to, itemDao.getAllFavoritesSync(), DbModel::url, DbModel::updatedAt, { maxOf(it.createdAt, it.updatedAt) }, DbModel::isDeleted,
        )

        "chapters_watched.json" -> copyNewRows(
            from, to, itemDao.getAllChaptersSync(), ChapterWatched::url, ChapterWatched::updatedAt,
            { maxOf(it.createdAt, it.updatedAt) }, ChapterWatched::isDeleted,
        )

        "notes.json" -> copyNewRows(
            from, to, notesDao.getAllNotesSync(), NoteItem::itemUrl, { maxOf(it.timestamp, it.updatedAt) }, NoteItem::updatedAt, NoteItem::isDeleted,
        )

        "bookmarks.json" -> copyNewRows(
            from, to, bookmarkDao.getAllBookmarksSync(), BookmarkedChapter::chapterUrl, BookmarkedChapter::timestamp,
            BookmarkedChapter::updatedAt, BookmarkedChapter::isDeleted,
        )

        "notifications.json" -> copyNewRows(
            from, to, itemDao.getAllNotifications(), NotificationItem::url, NotificationItem::createdAt,
            NotificationItem::updatedAt, NotificationItem::isDeleted,
        )

        "recently_viewed.json" -> copyNewRows(
            from, to, historyDao.getAllRecentlyViewedSync(), RecentModel::url, RecentModel::timestamp, RecentModel::updatedAt, RecentModel::isDeleted,
        )

        "history.json" -> copyNewRows(
            from, to, historyDao.getAllHistorySync(), HistoryItem::searchText, HistoryItem::time, HistoryItem::updatedAt, HistoryItem::isDeleted,
        )

        // The higher count of a day
        "heat_map.json" -> copyNewRows(
            from, to, heatMapDao.getAllHeatMapsSync(), HeatMapItem::time, { it.count.toLong() },
            { maxOf(it.createdAt, it.updatedAt) }, HeatMapItem::isDeleted,
        )

        "source_order.json" -> copyNewRows(
            from, to, itemDao.getSourceOrderSync(), SourceOrder::source, SourceOrder::updatedAt,
            { maxOf(it.createdAt, it.updatedAt) }, SourceOrder::isDeleted,
        )

        "skipped_update_sources.json" ->
            copyNewRows(from, to, itemDao.getAllSkippedUpdateSourcesSync(), SkippedUpdateSource::source, { 0 }, { 0 }, { false })

        else -> error(key)
    }

    /**
     * @param here the rows of the TV, also the deleted ones
     * @param version the higher one wins
     * @param savedAt when a row was saved or deleted. Together with [version], because not every table keeps it.
     */
    private inline fun <reified T, K> copyNewRows(
        from: InputStream,
        to: OutputStream,
        here: List<T>,
        key: (T) -> K,
        version: (T) -> Long,
        savedAt: (T) -> Long,
        isDeleted: (T) -> Boolean,
    ) {
        val versions = HashMap<K, Long>()
        val deletions = HashMap<K, Long>()
        here.forEach { if (isDeleted(it)) deletions[key(it)] = savedAt(it) else versions[key(it)] = version(it) }
        copyRows<T>(from, to) { row ->
            val versionHere = versions[key(row)]
            val deletedAt = deletions[key(row)]
            row.takeIf {
                !isDeleted(it) && (versionHere == null || versionHere < version(it)) &&
                    (deletedAt == null || deletedAt < maxOf(version(it), savedAt(it)))
            }
        }
    }

    /** One row after the other. Leaves out those that [change] makes null. */
    @OptIn(ExperimentalSerializationApi::class)
    private inline fun <reified T> copyRows(from: InputStream, to: OutputStream, change: (T) -> T?) {
        var separator = "["
        for (row in json.decodeToSequence<T>(from, DecodeSequenceMode.ARRAY_WRAPPED)) {
            val changed = change(row) ?: continue
            to.write((separator + json.encodeToString(changed)).toByteArray())
            separator = ","
        }
        to.write(if (separator == "[") "[]".toByteArray() else "]".toByteArray())
    }

    /**
     * Restoring adds rows, but changes none. So what is incognito on the phone is made so here first, also if the source was
     * deleted here: hiding too much does less harm.
     */
    private suspend fun copyIncognitoSources(from: InputStream, to: OutputStream) {
        val here = itemDao.getAllIncognitoSourcesSync().associate { it.source to it.isIncognito }
        copyRows<IncognitoSource>(from, to) { row ->
            if (row.isDeleted) return@copyRows null
            if (row.isIncognito && here[row.source] == false) itemDao.updateIncognitoSource(row.source, true)
            row.takeIf { it.source !in here }
        }
    }

    /**
     * Restoring adds lists and titles, but changes none. So a list that is locked on the phone is locked here first, before
     * it gets more titles. A list that was deleted here stays so.
     */
    private suspend fun copyLists(from: InputStream, to: OutputStream) = copyRows<CustomList>(from, to) { sent ->
        val list = sent.withoutDeleted()
        val here = listDao.getCustomListItemWithDeleted(list.item.uuid)
        if (list.item.isDeleted || here?.item?.isDeleted == true) return@copyRows null
        if (here == null) return@copyRows list
        if (list.item.useBiometric && !here.item.useBiometric) listDao.updateBiometric(list.item.uuid, true)
        // The same title has another ID if it was added here too
        val titles = here.list.groupBy { it.url }
        list.copy(
            list = list.list.filter { title ->
                titles[title.url].orEmpty().all { it.isDeleted && it.updatedAt < maxOf(title.createdAt, title.updatedAt) }
            }
        )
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
                if (timeHere == null || timeHere < time) historyDao.saveNewestContinueWatching(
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
                    ),
                    MAX_CONTINUE_ROWS,
                )
            }
        }
    }

    private fun ContinueRow.isUsable() = itemUrl.isNotBlank() && source.isNotBlank() && episodeUrl.isNotBlank() &&
        listOf(itemUrl, source, title, imageUrl, episodeUrl, episodeName).all { it.length <= MAX_TEXT }

    /** Adds the repos that work, and returns the others. */
    suspend fun repos(links: List<String>): List<String> = links.filterIndexed { index, link ->
        val isThere = savedRepoMatching(link, settings.customUrls.first()) != null
        !isThere && (index >= MAX_REPOS || link.length > MAX_TEXT || !isAdded(link))
    }

    private suspend fun isAdded(link: String): Boolean {
        var checked: String? = null
        withTimeoutOrNull(REPO_TIME) { addRepoLink(link, emptyList(), catalogs()) { checked = it } }
        settings.addCustomUrl(checked ?: return false)
        return true
    }
}
