package com.programmersbox.animeworldtv.setup

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.favoritesdatabase.BookmarkDatabase
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.HeatMapDatabase
import com.programmersbox.favoritesdatabase.HistoryDatabase
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.NotesDatabase
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.kmpuiviews.utils.backupproccesor.BookmarksBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.ChaptersWatchedBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.FavoriteBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.HeatMapBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.HistoryBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.IncognitoBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.ListBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.NotesBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.NotificationsBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.RecentlyViewedBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.SkippedUpdateSourcesBackupProcessor
import com.programmersbox.kmpuiviews.utils.backupproccesor.SourceOrderBackupProcessor
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.sharedtools.ProcessorResult
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import okio.BufferedSink
import okio.BufferedSource
import java.io.File
import java.lang.reflect.Proxy

/** Not one of the parts that a setup may touch. */
class Forbidden : BackupProcessor() {
    var restored = 0
    override val fileName = "settings"
    override suspend fun backup(sink: BufferedSink) = ProcessorResult(0)
    override suspend fun restore(json: String, bufferedSource: BufferedSource): ProcessorResult {
        restored++
        return ProcessorResult(1)
    }
}

private inline fun <reified T> proxy(crossinline answer: (String) -> Any?) =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> answer(method.name) } as T

/**
 * What a device has saved, with the real databases and backup.
 *
 * @param extra parts for its backups, which come before those with the same names
 */
class TestDevice(root: File, extra: (TestDevice) -> List<BackupProcessor> = { emptyList() }, isSignedIn: () -> Boolean = { false }) {
    private val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
        override fun getApplicationContext() = this
        override fun getDatabasePath(name: String) = File(name).takeIf { it.isAbsolute } ?: File(root, name)
    }
    private val databases = DatabaseBuilder(context)
    private val itemDatabase = ItemDatabase.getInstance(databases)
    private val listDatabase = ListDatabase.getInstance(databases)
    private val notesDatabase = NotesDatabase.getInstance(databases)
    private val bookmarkDatabase = BookmarkDatabase.getInstance(databases)
    private val historyDatabase = HistoryDatabase.getInstance(databases)
    private val heatMapDatabase = HeatMapDatabase.getInstance(databases)
    val items = itemDatabase.itemDao()
    val lists = listDatabase.listDao()
    val notes = notesDatabase.notesDao()
    val bookmarks = bookmarkDatabase.bookmarkDao()
    val history = historyDatabase.historyDao()
    val heatMap = heatMapDatabase.heatMapDao()
    val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = MutableStateFlow(Settings())
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(data.value).also { data.value = it }
        }
    )
    val sources = SourceRepository()
    private val alerter = SystemAlerter(items, context, root.name)
    private val account = proxy<AuthManager> { if (it == "isLoggedIn") isSignedIn() else error(it) }
    val favorites = FavoritesRepository(items, alerter, account, sources)

    val forbidden = Forbidden()
    private val exceptions = proxy<ExceptionDao> { }
    private val settingsMigration = DataStoreHandling().let {
        AiSettingsMigration(it, { error("no key store") }, DataStoreAiSettings(it), AiNotices(it))
    }
    val backup = Backup(
        exceptions,
        Zipper(
            context,
            (extra(this) + listOf(
                // Before what depends on it, as in the app
                ChaptersWatchedBackupProcessor(items),
                FavoriteBackupProcessor(favorites),
                IncognitoBackupProcessor(items),
                BookmarksBackupProcessor(bookmarks),
                HeatMapBackupProcessor(heatMap),
                HistoryBackupProcessor(history),
                ListBackupProcessor(ListRepository(lists, alerter, account), lists),
                NotificationsBackupProcessor(items),
                SourceOrderBackupProcessor(items),
                NotesBackupProcessor(notes),
                RecentlyViewedBackupProcessor(history),
                SkippedUpdateSourcesBackupProcessor(items),
                forbidden,
            )).distinctBy { it.fileName },
            exceptions,
        ),
        settingsMigration,
        null,
    )

    fun close() = listOf(itemDatabase, listDatabase, notesDatabase, bookmarkDatabase, historyDatabase, heatMapDatabase)
        .forEach { it.close() }

    /** Everything that a setup can change. */
    suspend fun rows(): Map<String, List<Any>> = mapOf(
        "favorites" to items.getAllFavoritesSync(),
        "episodes" to items.getAllChaptersSync(),
        "notifications" to items.getAllNotifications(),
        "order" to items.getSourceOrderSync(),
        "incognito" to items.getAllIncognitoSourcesSync(),
        "skipped" to items.getAllSkippedUpdateSourcesSync(),
        "lists" to lists.getAllCustomListItemsSync(),
        "titles in lists" to lists.getAllCustomListInfoSync(),
        "notes" to notes.getAllNotesSync(),
        "bookmarks" to bookmarks.getAllBookmarksSync(),
        "searches" to history.getAllHistorySync(),
        "recent" to history.getAllRecentlyViewedSync(),
        "continue" to history.getNewestContinueWatching(100),
        "heat map" to heatMap.getAllHeatMapsSync(),
        "repos" to settings.customUrls.first(),
    )
}
