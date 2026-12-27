package com.programmersbox.anime.shared.link

import androidx.core.net.toUri
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.Backup
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.first
import java.io.File

/** The TV shows no more. */
const val MAX_CONTINUE_ROWS = 50

/** For a [Backup]. It would ask a `FileProvider` for a [PlatformFile] made of a path, and there is none for the cache. */
fun File.forBackup() = PlatformFile(AndroidFile.UriWrapper(toUri()))

/** What this phone could send, except the backup itself. */
data class SetupContents(
    val extensions: List<LinkExtension>,
    val repos: List<String>,
    /** The newest first. */
    val continueWatching: List<ContinueRow>,
    val favorites: Int,
    val lists: Int,
    val notes: Int,
    val episodes: Int,
    /** Without its password. Null if the phone isn't signed in. */
    val account: LinkSync?,
)

interface PhoneContents {
    suspend fun read(): SetupContents

    /** Writes a backup with these [keys] into [file]. */
    suspend fun backup(file: File, keys: Set<String>)
}

/** @param account the sync account without its password, or null */
class PhoneData(
    private val sources: SourceRepository,
    private val settings: NewSettingsHandling,
    private val favorites: FavoritesRepository,
    private val itemDao: ItemDao,
    private val listDao: ListDao,
    private val notesDao: NotesDao,
    private val historyDao: HistoryDao,
    private val backup: Backup,
    private val account: suspend () -> LinkSync?,
) : PhoneContents {

    override suspend fun read() = SetupContents(
        extensions = sources.list.filterNot { it.apiService is ExampleService }
            // One extension can have a source for each language
            .distinctBy { it.packageName }
            .map { LinkExtension(it.packageName, it.name) },
        repos = settings.customUrls.first(),
        // Its source can have become incognito since the row was written
        continueWatching = historyDao.getNewestContinueWatching(MAX_CONTINUE_ROWS)
            .filterNot { favorites.isIncognito(it.source) || favorites.isIncognito(it.itemUrl) }
            .map {
                ContinueRow(it.itemUrl, it.source, it.title, it.imageUrl, it.episodeUrl, it.episodeName, it.positionMs, it.durationMs, it.time)
            },
        favorites = itemDao.getAllFavoritesCount().first(),
        lists = listDao.getAllListsCount().first(),
        notes = notesDao.getAllNotesCount().first(),
        episodes = itemDao.getAllChaptersCount().first(),
        account = account(),
    )

    override suspend fun backup(file: File, keys: Set<String>) {
        backup.createBackup(file.forBackup(), keys) { }
    }
}
