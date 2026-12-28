package com.programmersbox.animeworldtv.setup

import android.util.Log
import com.programmersbox.anime.shared.link.ContinueRow
import com.programmersbox.anime.shared.link.INCOGNITO_KEY
import com.programmersbox.anime.shared.link.MAX_CONTINUE_ROWS
import com.programmersbox.anime.shared.link.forBackup
import com.programmersbox.animeworldtv.data.BackupParts
import com.programmersbox.animeworldtv.data.TV_SETTINGS_KEY
import com.programmersbox.animeworldtv.data.TvSettings
import com.programmersbox.animeworldtv.extensions.addRepoLink
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.BookmarkDao
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SetupRestore"

private const val LISTS_KEY = "lists.json"

/** The parts of a backup that a phone may restore here, with their names for the user. */
internal val SetupParts = mapOf(
    "favorites.json" to "Favorites",
    LISTS_KEY to "Lists",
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

/** Their names in the sync. */
private const val LISTS_TABLE = "custom_list_items"
private const val TITLES_TABLE = "custom_list_info"

/** Unpacked. The backup takes a few times that in memory for one part. */
private const val MAX_PART_BYTES = 16 * 1024 * 1024
private const val MAX_BYTES = 100 * 1024 * 1024

/** Longer than any real link or name. */
private const val MAX_TEXT = 8_192
private const val MAX_REPOS = 50
private val REPO_TIME = 20.seconds

/**
 * What a backup has for this TV.
 *
 * @param counts how many rows each of its [BackupParts] has. Null for one that can't be read.
 * @param hasOthers whether there is more in it, which a TV doesn't restore
 * @param isCutShort whether the file is damaged or too big, so that nobody knows what else was in it
 */
data class BackupContents(val counts: Map<String, Int?>, val hasOthers: Boolean, val isCutShort: Boolean = false)

/**
 * Puts what a phone sent, or a backup, into this TV. It is checked first, for two reasons: the phone's backup is made for a
 * device that is empty, and nobody knows what is in the file.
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

    /**
     * Restores the parts of [file] with these [keys], and returns the names of those that it couldn't.
     *
     * @param work the folder for what was checked
     * @param onPurpose whether the user restores a backup of their own. Then what was deleted here since comes back. In a
     * setup it stays deleted.
     * @param tablesRead the tables of the sync account that were read just now, so that all their rows are here
     */
    suspend fun backup(
        file: File,
        keys: Set<String>,
        work: File? = file.parentFile,
        onPurpose: Boolean = false,
        tablesRead: Set<String> = emptySet(),
    ): List<String> {
        val parts = if (onPurpose) BackupParts else SetupParts
        val allowed = keys intersect parts.keys
        val checkedFile = File(work, "checked.zip")
        val checked = mutableSetOf<String>()
        val revival = if (onPurpose) Revival(System.currentTimeMillis(), tablesRead) else null
        ZipOutputStream(checkedFile.outputStream().buffered()).use { out ->
            // More than once, because the order in the file is up to the phone. The lists come first: what is incognito has
            // the names of titles, and which of them may be shown depends on the locks. The lists themselves show the same
            // titles with it as without. Everything else comes after it, so that nothing incognito gets into it.
            for (part in listOf(setOf(LISTS_KEY), setOf(INCOGNITO_KEY), allowed - LISTS_KEY - INCOGNITO_KEY)) {
                (part intersect allowed).let { if (it.isNotEmpty()) check(file, it, out, checked, revival) }
            }
        }
        val restored = mutableSetOf<String>()
        backup.restoreBackup(checkedFile.forBackup(), checked) {
            if (it.success && it.error == null) restored += it.key
        }
        return parts.filterKeys { it in allowed && it !in restored }.values.toList()
    }

    /**
     * Copies the backup [from] without the rows that are deleted. It has the limits of a restore.
     *
     * @return the parts that are in [to] now
     */
    suspend fun rowsOnly(from: File, to: File): Set<String> = withContext(Dispatchers.IO) {
        val copied = mutableSetOf<String>()
        ZipOutputStream(to.outputStream().buffered()).use { out ->
            eachPart(from, BackupParts.keys) { name, part ->
                out.putNextEntry(ZipEntry(name))
                if (canRead(name) { copyRows(name, part, out) }) copied += name
            }
        }
        copied
    }

    /** The links of the repos in this backup. Adding them takes long, and it is up to [repos]. */
    suspend fun repoLinks(file: File): List<String> = withContext(Dispatchers.IO) {
        var links = emptyList<String>()
        eachPart(file, setOf(TV_SETTINGS_KEY)) { name, part -> canRead(name) { links = readSettings(part).repos } }
        links.distinct().filter {
            // A phone's keyboard likes to begin with a capital letter
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        }
    }

    /** What is in [file]. Nothing if it isn't a backup, or isn't there. */
    suspend fun contents(file: File): BackupContents = withContext(Dispatchers.IO) {
        val counts = mutableMapOf<String, Int?>()
        var hasOthers = false
        val isRead = eachPart(file, BackupParts.keys, onOther = { hasOthers = true }) { name, part ->
            var count: Int? = null
            canRead(name) { count = copyRows(name, part, to = null) }
            counts[name] = count
        }
        // Something else, and not a backup that is damaged
        val isBackup = counts.isNotEmpty() || hasOthers
        BackupContents(counts, hasOthers, isCutShort = isBackup && !(isRead && hasEnd(file)))
    }

    /** Between two parts the stream can't tell the end from a file that breaks off. */
    private fun hasEnd(file: File): Boolean = try {
        ZipFile(file).use { true }
    } catch (_: IOException) {
        false
    }

    /**
     * Copies what of these [keys] can be read and is new here to [out], and adds the keys to [checked]. A part is read and
     * written row by row, so it is never in memory as a whole. What was written of a part that can't be read stays in [out],
     * but nobody reads it without its key. The rows of this TV change only once all of the part was read.
     */
    private suspend fun check(file: File, keys: Set<String>, out: ZipOutputStream, checked: MutableSet<String>, revival: Revival?) =
        eachPart(file, keys) { name, part ->
            out.putNextEntry(ZipEntry(name))
            val isRead = canRead(name) {
                val changes = Changes()
                copyNewRows(name, part, out, revival, changes)
                changes.make(if (name == LISTS_KEY) listDao::runInTransaction else itemDao::runInTransaction)
            }
            if (isRead) checked += name
        }

    /** Reads the parts of [file] with these [keys], as far as it can be read. False if something stopped it. */
    private inline fun eachPart(
        file: File,
        keys: Set<String>,
        onOther: () -> Unit = {},
        read: (name: String, part: InputStream) -> Unit,
    ): Boolean {
        val seen = mutableSetOf<String>()
        try {
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                val part = PartStream(zip)
                while (true) {
                    val name = zip.nextEntry?.name ?: break
                    if (name !in keys) {
                        onOther()
                    } else if (seen.add(name)) {
                        part.start()
                        read(name, part)
                    }
                    if (!part.skipRest()) return false
                }
            }
            return true
        } catch (_: IOException) {
            // The rest of the file can't be read
        } catch (_: IllegalArgumentException) {
            // A name in it isn't text
        }
        return false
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

    /** What has to change in the rows of this TV, because restoring only adds some. */
    private class Changes {
        private val all = mutableListOf<suspend () -> Unit>()

        fun add(change: suspend () -> Unit) {
            all += change
        }

        suspend fun make(inTransaction: suspend (suspend () -> Unit) -> Unit) {
            if (all.isNotEmpty()) inTransaction { all.forEach { it() } }
        }
    }

    /** Copies the rows without those that are deleted, and returns how many. Of the settings, how many there are. */
    private fun copyRows(key: String, from: InputStream, to: OutputStream?): Int = when (key) {
        INCOGNITO_KEY -> copyRows<IncognitoSource>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "lists.json" -> copyRows<CustomList>(from, to) { row -> row.takeUnless { it.item.isDeleted }?.withoutDeleted() }
        "favorites.json" -> copyRows<DbModel>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "chapters_watched.json" -> copyRows<ChapterWatched>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "notes.json" -> copyRows<NoteItem>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "bookmarks.json" -> copyRows<BookmarkedChapter>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "notifications.json" -> copyRows<NotificationItem>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "recently_viewed.json" -> copyRows<RecentModel>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "history.json" -> copyRows<HistoryItem>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "heat_map.json" -> copyRows<HeatMapItem>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "source_order.json" -> copyRows<SourceOrder>(from, to) { row -> row.takeUnless { it.isDeleted } }
        "skipped_update_sources.json" -> copyRows<SkippedUpdateSource>(from, to) { it }
        TV_SETTINGS_KEY -> readSettings(from).also { to?.write(json.encodeToString(it).toByteArray()) }.size
        else -> error(key)
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun readSettings(from: InputStream): TvSettings = json.decodeFromStream(from)

    /**
     * How rows come back that aren't here any more. The account may know that they were deleted, and the sync reads before
     * it sends, so only what is newer than that survives it. That is safe once its table was read: a row that the account has
     * isn't missing here then. Otherwise a row keeps its time, or it would win over a newer one.
     */
    private class Revival(private val now: Long, private val tablesRead: Set<String>) {
        /**
         * The least that a row gets as its time. 0 leaves it its own.
         *
         * @param table its name in the sync. Null if the account doesn't have it.
         * @param deletedAt when the row was deleted here, which is the least that it has to win over
         */
        fun time(table: String?, deletedAt: Long? = null): Long = if (table in tablesRead) now else deletedAt?.plus(1) ?: 0
    }

    /** Copies the rows without those that are deleted, or that are here already and not older. */
    private suspend fun copyNewRows(key: String, from: InputStream, to: OutputStream, revival: Revival?, changes: Changes): Unit = when (key) {
        INCOGNITO_KEY -> copyIncognitoSources(from, to, revival, changes)
        "lists.json" -> copyLists(from, to, revival, changes)
        TV_SETTINGS_KEY -> to.write(json.encodeToString(readSettings(from)).toByteArray())
        "favorites.json" -> copyNewRows(
            from, to, revival, changes, "favorite_items", itemDao.getAllFavoritesSync(), DbModel::url, DbModel::updatedAt, { maxOf(it.createdAt, it.updatedAt) }, DbModel::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        "chapters_watched.json" -> copyNewRows(
            from, to, revival, changes, "chapters_watched", itemDao.getAllChaptersSync(), ChapterWatched::url, ChapterWatched::updatedAt,
            { maxOf(it.createdAt, it.updatedAt) }, ChapterWatched::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        "notes.json" -> copyNewRows(
            from, to, revival, changes, "notes", notesDao.getAllNotesSync(), NoteItem::itemUrl, { maxOf(it.timestamp, it.updatedAt) }, NoteItem::updatedAt, NoteItem::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        "bookmarks.json" -> copyNewRows(
            from, to, revival, changes, "bookmarked_chapters", bookmarkDao.getAllBookmarksSync(), BookmarkedChapter::chapterUrl, BookmarkedChapter::timestamp,
            BookmarkedChapter::updatedAt, BookmarkedChapter::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        "notifications.json" -> copyNewRows(
            from, to, revival, changes, table = null, itemDao.getAllNotifications(), NotificationItem::url, NotificationItem::createdAt,
            NotificationItem::updatedAt, NotificationItem::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
            replace = { itemDao.upsertNotification(it) },
        )

        "recently_viewed.json" -> copyNewRows(
            from, to, revival, changes, table = null, historyDao.getAllRecentlyViewedSync(), RecentModel::url, RecentModel::timestamp, RecentModel::updatedAt, RecentModel::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        "history.json" -> copyNewRows(
            from, to, revival, changes, "history", historyDao.getAllHistorySync(), HistoryItem::searchText, HistoryItem::time, HistoryItem::updatedAt, HistoryItem::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        // The higher count of a day
        "heat_map.json" -> copyNewRows(
            from, to, revival, changes, "heatmap_items", heatMapDao.getAllHeatMapsSync(), HeatMapItem::time, { it.count.toLong() },
            { maxOf(it.createdAt, it.updatedAt) }, HeatMapItem::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
        )

        "source_order.json" -> copyNewRows(
            from, to, revival, changes, table = null, itemDao.getSourceOrderSync(), SourceOrder::source, SourceOrder::updatedAt,
            { maxOf(it.createdAt, it.updatedAt) }, SourceOrder::isDeleted,
            { copy(updatedAt = maxOf(it, updatedAt), isDirty = true) },
            replace = { itemDao.updateSourceOrder(it) },
        )

        "skipped_update_sources.json" ->
            copyNewRows(from, to, revival, changes, table = null, itemDao.getAllSkippedUpdateSourcesSync(), SkippedUpdateSource::source, { 0 }, { 0 }, { false }, { this })

        else -> error(key)
    }

    /**
     * @param table see [Revival.time]
     * @param here the rows of the TV, also the deleted ones
     * @param version the higher one wins
     * @param savedAt when a row was saved or deleted. Together with [version], because not every table keeps it.
     * @param changedAt the row as if it was changed at that time, unless its own is later. It is marked for the sync, because a
     * sign in that is under way has marked only what was here before.
     * @param replace for the tables where restoring adds rows, but changes none
     */
    private inline fun <reified T, K> copyNewRows(
        from: InputStream,
        to: OutputStream,
        revival: Revival?,
        changes: Changes,
        table: String?,
        here: List<T>,
        key: (T) -> K,
        version: (T) -> Long,
        savedAt: (T) -> Long,
        isDeleted: (T) -> Boolean,
        changedAt: T.(Long) -> T,
        noinline replace: (suspend (T) -> Unit)? = null,
    ) {
        val versions = HashMap<K, Long>()
        val deletions = HashMap<K, Long>()
        here.forEach { if (isDeleted(it)) deletions[key(it)] = savedAt(it) else versions[key(it)] = version(it) }
        copyRows<T>(from, to) { row ->
            val versionHere = versions[key(row)]
            val deletedAt = deletions[key(row)]
            when {
                isDeleted(row) || (versionHere != null && versionHere >= version(row)) -> null
                revival == null -> row.takeIf { deletedAt == null || deletedAt < maxOf(version(it), savedAt(it)) }?.changedAt(0)
                else -> {
                    val back = row.changedAt(revival.time(table, deletedAt))
                    if (replace != null && (versionHere != null || deletedAt != null)) changes.add { replace(back) }
                    back
                }
            }
        }
    }

    /** One row after the other. Leaves out those that [change] makes null, and returns how many are left. */
    @OptIn(ExperimentalSerializationApi::class)
    private inline fun <reified T> copyRows(from: InputStream, to: OutputStream?, change: (T) -> T?): Int {
        var count = 0
        for (row in json.decodeToSequence<T>(from, DecodeSequenceMode.ARRAY_WRAPPED)) {
            val changed = change(row) ?: continue
            to?.write(((if (count == 0) "[" else ",") + json.encodeToString(changed)).toByteArray())
            count++
        }
        to?.write((if (count == 0) "[]" else "]").toByteArray())
        return count
    }

    /**
     * Restoring adds rows, but changes none. So what is incognito on the phone is made so here first, also if the source was
     * deleted here: hiding too much does less harm. A backup of the user's own does that only if it is newer than what is here.
     */
    private suspend fun copyIncognitoSources(from: InputStream, to: OutputStream, revival: Revival?, changes: Changes) {
        val here = itemDao.getAllIncognitoSourcesSync().associateBy { it.source }
        copyRows<IncognitoSource>(from, to) { row ->
            if (row.isDeleted) return@copyRows null
            val rowHere = here[row.source]
            val hides = row.isIncognito && rowHere?.isIncognito == false
            when {
                rowHere != null && revival != null -> {
                    if (rowHere.isDeleted) {
                        changes.add { itemDao.updateIncognitoSource(row.copy(updatedAt = maxOf(rowHere.updatedAt + 1, row.updatedAt), isDirty = true)) }
                    } else if (hides && row.updatedAt > rowHere.updatedAt) {
                        changes.add { itemDao.updateIncognitoSource(rowHere.copy(isIncognito = true, updatedAt = row.updatedAt, isDirty = true)) }
                    }
                    null
                }

                hides -> null.also { changes.add { itemDao.updateIncognitoSource(row.source, true) } }
                rowHere != null -> null
                else -> row.copy(isDirty = true)
            }
        }
    }

    /**
     * Restoring adds lists and titles, but changes none. So a list that is locked on the phone is locked here first, before
     * it gets more titles. With a [revival], only if it is newer than the one here, or a list that was unlocked since would
     * vanish. A list that was deleted here stays so, unless there is a revival.
     */
    private suspend fun copyLists(from: InputStream, to: OutputStream, revival: Revival?, changes: Changes) {
        copyRows<CustomList>(from, to) { sent -> newRows(sent, revival, changes) }
    }

    /** What to add for the list [sent]. */
    private suspend fun newRows(sent: CustomList, revival: Revival?, changes: Changes): CustomList? {
        val list = sent.withoutDeleted()
        if (list.item.isDeleted) return null
        val here = listDao.getCustomListItemWithDeleted(list.item.uuid) ?: return list.changedAt(revival)
        val locks = list.item.useBiometric && (revival == null || list.item.updatedAt > here.item.updatedAt)
        if (here.item.isDeleted) {
            if (revival == null) return null
            // What is left of it would keep the new rows out
            changes.add { listDao.removeList(here) }
            return list.copy(item = list.item.copy(useBiometric = locks || here.item.useBiometric))
                .changedAt(revival, here)
        }
        if (locks && !here.item.useBiometric) {
            val time = maxOf(revival?.time(LISTS_TABLE) ?: 0, list.item.updatedAt, here.item.updatedAt)
            changes.add { listDao.updateBiometric(list.item.uuid, true, time) }
        }
        // The same title has another ID if it was added here too
        val titles = here.list.groupBy { it.url }
        if (revival == null) return list.copy(
            list = list.list.filter { title ->
                titles[title.url].orEmpty().all { it.isDeleted && it.updatedAt < maxOf(title.createdAt, title.updatedAt) }
            }
        ).changedAt(null)
        val missing = list.list.filter { title -> titles[title.url].orEmpty().all { it.isDeleted } }
        val ids = missing.mapTo(mutableSetOf()) { it.uniqueId }
        val deleted = here.list.filter { it.isDeleted && it.uniqueId in ids }
        deleted.forEach { changes.add { listDao.removeItem(it) } }
        return list.copy(list = missing).changedAt(revival, here)
    }

    /** As for the other rows. Of the list only a new one counts: one that is [here] keeps its row. */
    private fun CustomList.changedAt(revival: Revival?, here: CustomList? = null): CustomList {
        val titles = here?.list.orEmpty().groupBy { it.url }
        val time = revival?.time(LISTS_TABLE, here?.item?.updatedAt) ?: 0
        return CustomList(
            item = item.copy(updatedAt = maxOf(time, item.updatedAt), isDirty = true),
            list = list.map { title ->
                val timeOfTitle = revival?.time(TITLES_TABLE, titles[title.url]?.maxOf { it.updatedAt }) ?: 0
                title.copy(updatedAt = maxOf(timeOfTitle, title.updatedAt), isDirty = true)
            },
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
