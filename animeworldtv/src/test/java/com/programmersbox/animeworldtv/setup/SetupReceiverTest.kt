package com.programmersbox.animeworldtv.setup

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.anime.shared.link.ContinueRow
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PhoneData
import com.programmersbox.anime.shared.link.SendPhase
import com.programmersbox.anime.shared.link.SetupData
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupOffer
import com.programmersbox.anime.shared.link.SetupPart
import com.programmersbox.anime.shared.link.SetupPassword
import com.programmersbox.anime.shared.link.SetupProgress
import com.programmersbox.anime.shared.link.SetupRefused
import com.programmersbox.anime.shared.link.SetupSender
import com.programmersbox.anime.shared.link.SetupStart
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.link.setupKeys
import com.programmersbox.animeworldtv.extensions.remoteItem
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.BookmarkDatabase
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.HeatMapDatabase
import com.programmersbox.favoritesdatabase.HeatMapItem
import com.programmersbox.favoritesdatabase.HistoryDatabase
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.favoritesdatabase.NotesDatabase
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.favoritesdatabase.SkippedUpdateSource
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import okio.BufferedSink
import okio.BufferedSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val LEFT = "The phone left. Try again from the phone."
private const val INCOMPLETE = "Something got lost on the way. Try again from the phone."
private const val NO_SPACE = "There isn't enough space on the TV."

/** The real server, databases and backup on both sides. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class SetupReceiverTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val server = LinkServer(phones, "Living room")
    private val devices = mutableListOf<Device>()
    private val phone by lazy { Device("phone") }
    private val tv by lazy { Device("tv") }
    private val folder by lazy { File(temporary.root, "setup") }
    private var freeBytes = 10_000_000_000L

    /** What the TV finds behind a link of a repo. */
    private var repo: suspend (String) -> RepoCheck = { RepoCheck.Found("Repo", emptyList()) }

    private val catalog = object : KmpExternalCustomApiServicesCatalog {
        override val name = "Test"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun checkRepo(url: String) = repo(url)
    }

    private inline fun <reified T> proxy(crossinline answer: (String) -> Any?) =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> answer(method.name) } as T

    /** Not one of the parts that a setup may touch. */
    private class Forbidden : BackupProcessor() {
        var restored = 0
        override val fileName = "settings"
        override suspend fun backup(sink: BufferedSink) = ProcessorResult(0)
        override suspend fun restore(json: String, bufferedSource: BufferedSource): ProcessorResult {
            restored++
            return ProcessorResult(1)
        }
    }

    /** What a device has saved. */
    private inner class Device(name: String) {
        private val root = temporary.newFolder(name)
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
        private val alerter = SystemAlerter(items, context, name)
        private val signedOut = proxy<AuthManager> { if (it == "isLoggedIn") false else error(it) }
        val favorites = FavoritesRepository(items, alerter, signedOut, sources)

        val forbidden = Forbidden()
        private val exceptions = proxy<ExceptionDao> { }
        private val settingsMigration = DataStoreHandling().let {
            AiSettingsMigration(it, { error("no key store") }, DataStoreAiSettings(it), AiNotices(it))
        }
        val backup = Backup(
            exceptions,
            Zipper(
                context,
                listOf(
                    // Before what depends on it, as in the app
                    ChaptersWatchedBackupProcessor(items),
                    FavoriteBackupProcessor(favorites),
                    IncognitoBackupProcessor(items),
                    BookmarksBackupProcessor(bookmarks),
                    HeatMapBackupProcessor(heatMap),
                    HistoryBackupProcessor(history),
                    ListBackupProcessor(ListRepository(lists, alerter, signedOut), lists),
                    NotificationsBackupProcessor(items),
                    SourceOrderBackupProcessor(items),
                    NotesBackupProcessor(notes),
                    RecentlyViewedBackupProcessor(history),
                    SkippedUpdateSourcesBackupProcessor(items),
                    forbidden,
                ),
                exceptions,
            ),
            settingsMigration,
            null,
        )

        init {
            devices += this
        }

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

    /** The other end of the server. */
    private inner class Phone {
        val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
        val finder = MutableStateFlow(emptyList<OpenTv>())
        val link = TvLink(
            tvs, object : TvFinder { override val open = finder }, scope, "Pixel 9",
            retryAfter = listOf(1.milliseconds), localAddress = { it },
        )
        val answers = Channel<LinkMessage>(Channel.UNLIMITED)
        val heard = CopyOnWriteArrayList<LinkMessage>()

        suspend fun connect(): Phone {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                link.messages.collect {
                    heard += it
                    answers.send(it)
                }
            }
            link.setForeground(true)
            link.pair(server.invite()!!).getOrThrow()
            link.status.first { it is LinkStatus.Connected }
            server.connected.first { tvs.phoneId() in it }
            return this
        }

        suspend fun answer(): LinkMessage = answers.receive()

        /** The steps at the end of the last [offer]. */
        suspend fun over(): List<SetupStep> {
            while (true) (answer() as? SetupProgress)?.let { if (it.isOver && it.id == offers) return it.steps }
        }

        suspend fun send(offer: SetupOffer, bytes: ByteArray) {
            link.send(SetupStart(offer))
            for (from in bytes.indices step SetupData.MAX_BYTES) {
                link.send(SetupData(bytes.copyOfRange(from, minOf(from + SetupData.MAX_BYTES, bytes.size))))
            }
        }

        suspend fun leave() {
            link.setForeground(false)
            server.connected.first { tvs.phoneId() !in it }
        }
    }

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
        server.start("127.0.0.1")
    }

    @After
    fun tearDown() {
        // Its last work is to delete files, which the rule does too
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.stop()
        devices.forEach { it.close() }
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60.seconds, block) }

    /** What the TV's repos have, and how the user answers each prompt. Null stands for no answer. */
    private var offered = emptyList<String>()
    private var answer: suspend (String) -> DownloadAndInstallStatus? = { DownloadAndInstallStatus.Installed }

    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs get() = flowOf(mapOf("Test" to CatalogUi.Loaded(offered.map { remoteItem(it) })))
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = flow {
            emit(DownloadAndInstallStatus.PendingUserAction)
            emit(answer(remote.name) ?: awaitCancellation())
        }
    }

    /** The favorites that came while nothing was sent. */
    private var restoredUnsent = 0
    private var caughtUp = 0
    private var whileCatchingUp: suspend () -> Unit = {}

    /** What signing in answers. */
    private var signIn: suspend (LinkSync) -> String? = { null }

    private fun extension(name: String) = LinkExtension("package.$name", name)
    private fun sync(password: String = "hidden-password") =
        LinkSync("https://project.example", "key", 1, 2, 3, 4, "me@example.com", password)

    private fun receiver(
        patience: Duration = 30.seconds,
        sayAgain: Duration = 10.seconds,
        notes: NotesDao = tv.notes,
        waiting: Duration = 30.seconds,
    ) = SetupReceiver(
        server = server,
        restore = SetupRestore(
            tv.items, tv.lists, notes, tv.bookmarks, tv.history, tv.heatMap, tv.favorites, tv.backup, tv.settings,
        ) { listOf(catalog) },
        extensions = ExtensionSetup(installer, waiting = waiting),
        signIn = { signIn(it) },
        withoutSending = {
            val before = tv.items.getAllFavoritesSync().size
            it()
            restoredUnsent = tv.items.getAllFavoritesSync().size - before
        },
        catchUp = {
            whileCatchingUp()
            caughtUp++
        },
        folder = folder,
        freeBytes = { freeBytes },
        patience = patience,
        settle = 50.milliseconds,
        sayAgain = sayAgain,
        waiting = waiting,
    )

    /** The ID of the last one. */
    private var offers = 0L

    private fun offer(
        bytes: ByteArray = ByteArray(0),
        keys: Set<String> = setupKeys(setOf(SetupPart.Library)),
        rows: List<ContinueRow> = emptyList(),
        repos: List<String> = emptyList(),
        extensions: List<LinkExtension> = emptyList(),
        sync: LinkSync? = null,
    ) = SetupOffer(keys, bytes.size.toLong(), rows, repos, extensions, sync, ++offers)

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
    }.toByteArray()

    private fun favorite(n: Int, source: String = "source") = DbModel("Title $n", "", "show$n", "", source)
    private fun favoriteJson(n: Int) = """[{"title":"Title $n","description":"","url":"show$n","imageUrl":"","source":"source"}]"""
    private fun row(n: Int, episode: Int = 1, time: Long = 1) =
        ContinueRow("show$n", "source", "Title $n", "", "show$n/$episode", "Episode $episode", 60_000, 1_400_000, time)

    private suspend fun fill(device: Device) = with(device) {
        repeat(3) { items.insertFavorite(favorite(it)) }
        items.insertChapter(ChapterWatched("show1/1", "Episode 1", "show1"))
        items.insertChapter(ChapterWatched("show1/2", "Episode 2", "show1"))
        items.insertNotification(NotificationItem(1, "show2", "", "Title 2", null, "source", "Title 2", createdAt = 5))
        items.insertSourceOrder(SourceOrder("com.example.hoshi", "Hoshi", 1))
        items.insertIncognitoSource(IncognitoSource("com.example.secret", "Secret", true))
        items.insertSkippedUpdateSources(listOf(SkippedUpdateSource("com.example.hoshi")))
        lists.createList(CustomListItem("list1", "Later", time = 1))
        lists.addItem(CustomListInfo("a", "list1", "Title 1", "", "show1", "", "source"))
        lists.addItem(CustomListInfo("b", "list1", "Title 2", "", "show2", "", "source"))
        lists.createList(CustomListItem("list2", "Private", time = 2, useBiometric = true))
        lists.addItem(CustomListInfo("c", "list2", "Title 0", "", "show0", "", "source"))
        notes.upsertNote(NoteItem("show1", "Title 1", "Good", timestamp = 1))
        bookmarks.insertBookmark(BookmarkedChapter("show1/1", "Episode 1", "show1", "Title 1", "", "source", timestamp = 1))
        history.insertHistory(HistoryItem(1, "title"))
        history.insertRecentlyViewed(RecentModel("Title 1", "", "show1", "", "source", timestamp = 1))
        history.saveContinueWatching(ContinueWatching("show1", "source", "Title 1", "", "show1/2", "Episode 2", 60_000, 1_400_000, 10))
        history.saveContinueWatching(ContinueWatching("show2", "source", "Title 2", "", "show2/1", "Episode 1", 60_000, 1_400_000, 20))
        heatMap.insertHeatMap(HeatMapItem(LocalDate(2026, 12, 1), 4))
        settings.addCustomUrl("https://repo.example/index.min.json")
    }

    private fun sender(link: TvLink) = SetupSender(
        link,
        PhoneData(phone.sources, phone.settings, phone.favorites, phone.items, phone.lists, phone.notes, phone.history, phone.backup) { null },
        File(temporary.root, "sent"),
        scope,
    )

    private suspend fun SetupSender.sendAll(phone: Phone): List<SetupStep> {
        send(phone.tvs.tvs.first().single(), setOf(SetupPart.Extensions, SetupPart.Library, SetupPart.History))
        val end = state.first { it?.isUnderWay == false }!!.phase
        forget()
        return (end as? SendPhase.Over)?.steps ?: error((end as SendPhase.Failed).message)
    }

    // region Everything arrives

    @Test
    fun everything_is_there_after() = test {
        fill(phone)
        val receiver = receiver()
        val connected = Phone().connect()
        val steps = sender(connected.link).sendAll(connected)

        assertEquals(List(3) { SetupStatus.Done }, steps.map { it.status })
        assertEquals(listOf(SetupKind.Backup, SetupKind.Continue, SetupKind.Extensions), steps.map { it.kind })
        val sent = phone.rows()
        tv.rows().forEach { (table, rows) ->
            assertEquals(table, sent.getValue(table).map(::plain).toSet(), rows.map(::plain).toSet())
            assertTrue(table, rows.isNotEmpty())
        }
        assertEquals(3 to 1, restoredUnsent to caughtUp)
        assertFalse(receiver.fromPhone.value)
        assertTrue(receiver.state.value!!.isOver)
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        assertEquals(emptyList<String>(), File(temporary.root, "sent").list().orEmpty().toList())
    }

    /** The restore fills in when a favorite was added. */
    private fun plain(row: Any): Any = if (row is DbModel) row.copy(createdAt = 0) else row

    @Test
    fun twice_makes_no_duplicates() = test {
        fill(phone)
        receiver()
        val connected = Phone().connect()
        val sender = sender(connected.link)
        sender.sendAll(connected)
        val once = tv.rows()
        val steps = sender.sendAll(connected)
        assertEquals(List(3) { SetupStatus.Done }, steps.map { it.status })
        assertEquals(once, tv.rows())
        assertEquals(1, tv.settings.customUrls.first().size)
    }

    @Test
    fun a_title_the_tv_added_to_the_list_itself_is_not_there_twice() = test {
        fill(phone)
        receiver()
        tv.lists.createList(CustomListItem("list1", "Later", time = 1))
        tv.lists.addItem(CustomListInfo("on the TV", "list1", "Title 1", "", "show1", "", "source"))
        val connected = Phone().connect()
        sender(connected.link).sendAll(connected)
        assertEquals(listOf("show1", "show2"), tv.lists.getCustomListItem("list1")!!.list.map { it.url }.sorted())
    }

    @Test
    fun newer_positions_win() = test {
        fill(phone)
        receiver()
        val newer = ContinueWatching("show1", "source", "Title 1", "", "show1/9", "Episode 9", 1, 2, 11)
        val older = ContinueWatching("show2", "source", "Title 2", "", "show2/9", "Episode 9", 1, 2, 19)
        tv.history.saveContinueWatching(newer)
        tv.history.saveContinueWatching(older)
        val connected = Phone().connect()
        sender(connected.link).sendAll(connected)
        assertEquals(listOf("show2/1", "show1/9"), tv.history.getNewestContinueWatching(10).map { it.episodeUrl })
    }

    @Test
    fun what_is_newer_on_the_tv_stays() = test {
        fill(phone)
        receiver()
        tv.notes.upsertNote(NoteItem("show1", "Title 1", "Better than I thought", timestamp = 2))
        tv.heatMap.insertHeatMap(HeatMapItem(LocalDate(2026, 12, 1), 7))
        tv.items.insertFavorite(favorite(1).copy(numChapters = 12, updatedAt = 3))
        // Deleted on the phone, which still has to tell its sync account
        phone.items.insertFavorite(favorite(7).copy(isDeleted = true, updatedAt = 99))
        tv.items.insertFavorite(favorite(7))
        val connected = Phone().connect()
        sender(connected.link).sendAll(connected)
        assertEquals("Better than I thought", tv.notes.getNoteByUrl("show1")!!.content)
        assertEquals(7, tv.heatMap.getAllHeatMapsSync().single().count)
        assertEquals(12, tv.items.getDbModelSync("show1")!!.numChapters)
        assertFalse(tv.items.getDbModelSync("show7")!!.isDeleted)
    }

    @Test
    fun what_the_tv_deleted_later_stays_deleted() = test {
        receiver()
        // The phone adds favorites with only the time when they were added
        phone.items.insertFavorite(favorite(1).copy(createdAt = 10))
        phone.items.insertFavorite(favorite(2).copy(createdAt = 10))
        tv.items.insertFavorite(favorite(1).copy(isDeleted = true, updatedAt = 11))
        tv.items.insertFavorite(favorite(2).copy(isDeleted = true, updatedAt = 9))
        phone.heatMap.insertHeatMap(HeatMapItem(LocalDate(2026, 12, 1), 4, updatedAt = 10))
        tv.heatMap.insertHeatMap(HeatMapItem(LocalDate(2026, 12, 1), 1, updatedAt = 11, isDeleted = true))
        phone.notes.upsertNote(NoteItem("show1", "Title 1", "Good", timestamp = 10))
        tv.notes.upsertNote(NoteItem("show1", "Title 1", "", timestamp = 1, updatedAt = 11, isDeleted = true))
        phone.history.insertHistory(HistoryItem(10, "title"))
        tv.history.insertHistory(HistoryItem(1, "title", updatedAt = 9, isDeleted = true))
        // A list that is deleted isn't filled, and a list without a title doesn't get it back
        listOf("gone", "here").forEach { list ->
            phone.lists.createList(CustomListItem(list, "List", time = 10))
            phone.lists.addItem(CustomListInfo("$list on the phone", list, "Title 1", "", "show1", "", "source", createdAt = 10))
            phone.lists.addItem(CustomListInfo("$list new", list, "Title 2", "", "show2", "", "source", createdAt = 10))
        }
        tv.lists.createList(CustomListItem("gone", "List", time = 1, isDeleted = true, updatedAt = 5))
        tv.lists.createList(CustomListItem("here", "List", time = 1))
        tv.lists.addItem(CustomListInfo("on the TV", "here", "Title 1", "", "show1", "", "source", updatedAt = 11, isDeleted = true))

        val connected = Phone().connect()
        sender(connected.link).sendAll(connected)
        assertEquals(listOf("show2"), tv.items.getAllFavoritesSync().filterNot { it.isDeleted }.map { it.url })
        assertTrue(tv.heatMap.getAllHeatMapsSync().single().isDeleted)
        assertTrue(tv.notes.getAllNotesSync().single().isDeleted)
        assertFalse(tv.history.getAllHistorySync().single().isDeleted)
        assertTrue(tv.lists.getAllCustomListItemsSync().single { it.uuid == "gone" }.isDeleted)
        assertEquals(emptyList<CustomListInfo>(), tv.lists.getAllCustomListInfoSync().filter { it.uuid == "gone" })
        assertEquals(listOf("show2"), tv.lists.getCustomListItem("here")!!.list.map { it.url })
    }

    @Test
    fun a_big_backup_in_many_pieces() = test {
        receiver()
        // Random, or the zip would make one piece of it
        val letters = ('a'..'z') + ('0'..'9')
        val texts = List(60) { n -> Random(n).let { random -> String(CharArray(100_000) { letters.random(random) }) } }
        texts.forEachIndexed { n, text -> phone.notes.upsertNote(NoteItem("show$n", "Title $n", text, timestamp = 1)) }
        val connected = Phone().connect()
        val sender = sender(connected.link)
        val fractions = mutableSetOf<Float>()
        val following = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            sender.state.collect { state -> (state?.phase as? SendPhase.Sending)?.let { fractions += it.fraction } }
        }
        assertEquals(SetupStatus.Done, sender.sendAll(connected).first().status)
        following.cancel()
        assertTrue("${fractions.size}", fractions.size > 5)
        assertEquals(texts.toSet(), tv.notes.getAllNotesSync().map { it.content }.toSet())
    }

    @Test
    fun a_locked_list_stays_locked() = test {
        fill(phone)
        receiver()
        // It was sent before the phone locked it
        tv.lists.createList(CustomListItem("list2", "Private", time = 2))
        repeat(200) { phone.lists.addItem(CustomListInfo("private$it", "list2", "Private $it", "", "private$it", "", "source")) }
        val shown = CopyOnWriteArrayList<CustomList>()
        val watching = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            tv.lists.getAllLists().collect { lists -> shown += lists.filter { it.item.uuid == "list2" } }
        }
        while (shown.isEmpty()) yield()
        // Locked on the TV's side only, for example by sync
        tv.lists.createList(CustomListItem("list1", "Later", time = 1, useBiometric = true))
        val connected = Phone().connect()
        sender(connected.link).sendAll(connected)
        assertEquals(mapOf("list1" to true, "list2" to true), tv.lists.getAllListsSync().associate { it.item.uuid to it.item.useBiometric })
        while (shown.last().list.size < 201) yield()
        watching.cancel()
        assertEquals(emptyList<CustomList>(), shown.filter { !it.item.useBiometric && it.list.isNotEmpty() })
    }

    @Test
    fun incognito_comes_first() = test {
        receiver()
        // One is off on the TV, the other is new there, and both are last in the file
        tv.items.insertIncognitoSource(IncognitoSource("secret", "Secret", false))
        val bytes = zip(
            "favorites.json" to """[{"title":"T","description":"","url":"u","imageUrl":"","source":"secret"},
                {"title":"T","description":"","url":"v","imageUrl":"","source":"new"}]""",
            "incognito_sources.json" to """[{"source":"secret","name":"Secret","isIncognito":true},
                {"source":"new","name":"New","isIncognito":true}]""",
        )
        val connected = Phone().connect()
        connected.send(offer(bytes, keys = setOf("favorites.json", "incognito_sources.json"), rows = listOf(row(1).copy(source = "secret"))), bytes)
        connected.link.send(SetupEnd)
        connected.over()
        assertTrue(tv.items.getIncognitoSourceSync("secret")!!.isIncognito)
        assertTrue(tv.items.getIncognitoSourceSync("new")!!.isIncognito)
        assertEquals(emptyList<DbModel>(), tv.items.getAllFavoritesSync())
        assertEquals(emptyList<ContinueWatching>(), tv.history.getNewestContinueWatching(10))
    }

    @Test
    fun without_a_backup() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        connected.send(offer(keys = emptySet(), sync = sync()), ByteArray(0))
        connected.link.send(SetupEnd)
        assertEquals(listOf(SetupStep(SetupKind.Sync, SetupStatus.Done)), connected.over())
        assertFalse(receiver.fromPhone.value)
        assertFalse(ShadowLog.getLogs().any { "hidden-password" in it.msg.orEmpty() })
    }

    @Test
    fun repos_that_do_not_work() = test {
        repo = { if ("bad" in it) RepoCheck.Failed("HTTP 404") else RepoCheck.Found("Repo", emptyList()) }
        offered = listOf("a")
        val receiver = receiver()
        val connected = Phone().connect()
        val links = listOf("https://one.example", "https://bad.example", "https://two.example", "https://one.example/index.min.json")
        connected.send(offer(keys = emptySet(), repos = links, extensions = listOf(extension("a"))), ByteArray(0))
        connected.link.send(SetupEnd)
        assertEquals(listOf(SetupStep(SetupKind.Extensions, SetupStatus.Failed, "Couldn't add 1 of 4 repos")), connected.over())
        assertEquals(listOf("https://one.example", "https://two.example"), tv.settings.customUrls.first())
        assertEquals(listOf("https://bad.example"), receiver.state.value!!.failedRepos)
        assertEquals(listOf(extension("a")), receiver.state.value!!.extensions)
    }

    @Test
    fun more_repos_than_it_adds() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        val links = List(53) { "https://repo$it.example" }
        connected.send(offer(keys = emptySet(), repos = links), ByteArray(0))
        connected.link.send(SetupEnd)
        assertEquals(listOf(SetupStep(SetupKind.Extensions, SetupStatus.Failed, "Couldn't add 3 of 53 repos")), connected.over())
        assertEquals(links.take(50), tv.settings.customUrls.first())
        assertEquals(links.drop(50), receiver.state.value!!.failedRepos)
    }

    // endregion

    // region Extensions and sync

    /** Waits for what the phone hears about this step. */
    private suspend fun Phone.hears(kind: SetupKind, status: SetupStatus): SetupStep {
        while (true) (answer() as? SetupProgress)?.takeIf { it.id == offers }?.steps
            ?.find { it.kind == kind && it.status == status }?.let { return it }
    }

    /** Until the end. The TV can say twice that it asks, so nobody here knows which try it waits for. */
    private suspend fun Phone.keepSending(password: String): List<SetupStep> {
        val sending = scope.launch {
            while (true) {
                link.send(SetupPassword(password, offers))
                delay(5.milliseconds)
            }
        }
        return over().also { sending.cancelAndJoin() }
    }

    private suspend fun Phone.sendAll(offer: SetupOffer, bytes: ByteArray = ByteArray(0)) {
        send(offer, bytes)
        link.send(SetupEnd)
    }

    @Test
    fun signs_in_after_the_restore() = test {
        val favorites = CompletableDeferred<Int>()
        signIn = {
            favorites.complete(tv.items.getAllFavoritesSync().size)
            assertEquals(sync(), it)
            null
        }
        receiver()
        val connected = Phone().connect()
        val bytes = zip("favorites.json" to favoriteJson(1))
        connected.sendAll(offer(bytes, keys = setOf("favorites.json"), sync = sync()), bytes)
        assertEquals(listOf(SetupStatus.Done, SetupStatus.Done), connected.over().map { it.status })
        assertEquals(1, favorites.await())
    }

    @Test
    fun a_wrong_password_asks_again() = test {
        val passwords = CopyOnWriteArrayList<String>()
        signIn = {
            passwords += it.password
            if (it.password == "right") null else "Wrong email or password"
        }
        val receiver = receiver()
        val connected = Phone().connect()
        val other = Phone().connect()
        val bytes = zip("favorites.json" to favoriteJson(1))
        connected.sendAll(offer(bytes, keys = setOf("favorites.json"), sync = sync()), bytes)
        assertEquals("Wrong email or password", connected.hears(SetupKind.Sync, SetupStatus.NeedsYou).detail)
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())

        // From another phone, and for another setup
        other.link.send(SetupPassword("right", offers))
        other.link.send(SetupStart(offer()))
        while (other.answer() != SetupRefused(LinkRefusal.Busy)) yield()
        offers--
        connected.link.send(SetupPassword("right", offers - 1))
        connected.link.send(SetupPassword("wrong", offers))
        while (passwords.size < 2) yield()
        assertEquals(listOf(SetupStatus.Done, SetupStatus.Done), connected.keepSending("right").map { it.status })
        assertEquals(listOf("hidden-password", "wrong", "right"), passwords.toList())

        // Nothing waits for it anymore
        connected.link.send(SetupPassword("right", offers))
        assertTrue(receiver.state.value!!.isOver)
    }

    @Test
    fun five_tries() = test {
        val tries = AtomicInteger()
        signIn = { tries.incrementAndGet(); "Wrong email or password" }
        receiver()
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), sync = sync()))
        assertEquals(SetupStep(SetupKind.Sync, SetupStatus.Failed, "Wrong email or password"), connected.keepSending("wrong").single())
        assertEquals(5, tries.get())
    }

    @Test
    fun another_problem_is_not_asked_about() = test {
        signIn = { "No connection" }
        receiver()
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), sync = sync()))
        assertEquals(SetupStep(SetupKind.Sync, SetupStatus.Failed, "No connection"), connected.over().single())
    }

    // An install page that nobody answers covers the app, and ends the connection
    @Test
    fun the_steps_do_not_wait_for_each_other() = test {
        offered = listOf("a")
        val prompted = CompletableDeferred<Unit>()
        val signingIn = CompletableDeferred<Unit>()
        val go = CompletableDeferred<Unit>()
        val answered = CompletableDeferred<DownloadAndInstallStatus>()
        answer = { prompted.complete(Unit); answered.await() }
        signIn = {
            if (it.password == "right") null else {
                signingIn.complete(Unit)
                go.await()
                "Wrong email or password"
            }
        }
        receiver()
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), extensions = listOf(extension("a")), sync = sync()))
        signingIn.await()
        // The first answer of the account comes before the first prompt
        assertNull(withTimeoutOrNull(300.milliseconds) { prompted.await() })
        go.complete(Unit)
        prompted.await()
        connected.hears(SetupKind.Extensions, SetupStatus.NeedsYou)
        connected.link.send(SetupPassword("right", offers))
        connected.hears(SetupKind.Sync, SetupStatus.Done)
        answered.complete(DownloadAndInstallStatus.Installed)
        assertEquals(listOf(SetupStatus.Done, SetupStatus.Done), connected.over().map { it.status })
    }

    @Test
    fun nobody_is_there() = test {
        offered = listOf("a", "b")
        answer = { null }
        signIn = { "Wrong email or password" }
        val receiver = receiver(waiting = 300.milliseconds)
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), extensions = listOf(extension("a"), extension("b")), sync = sync()))
        assertEquals(
            listOf(
                SetupStep(SetupKind.Extensions, SetupStatus.Waiting, "Skipped 2 of 2 extensions"),
                SetupStep(SetupKind.Sync, SetupStatus.Waiting, "Skipped"),
            ),
            connected.over(),
        )
        assertTrue(receiver.state.value!!.isOver)
        // It isn't busy anymore
        val other = Phone().connect()
        other.sendAll(offer(keys = emptySet(), rows = listOf(row(1))))
        assertEquals(SetupStatus.Done, other.over().single().status)
    }

    // It can take minutes, and Android's prompts wait for it
    @Test
    fun says_that_it_reads_the_account() = test {
        offered = listOf("a")
        val answered = CompletableDeferred<Unit>()
        whileCatchingUp = { answered.await() }
        val receiver = receiver()
        assertFalse(receiver.isReadingAccount.value)
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), extensions = listOf(extension("a"))))
        receiver.isReadingAccount.first { it }
        assertFalse(receiver.state.value!!.isOver)
        answered.complete(Unit)
        assertEquals(listOf(SetupStatus.Done), connected.over().map { it.status })
        assertFalse(receiver.isReadingAccount.value)
    }

    @Test
    fun the_user_skips_a_step() = test {
        offered = listOf("a")
        answer = { null }
        signIn = { "Wrong email or password" }
        val receiver = receiver()
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), extensions = listOf(extension("a")), sync = sync()))
        connected.hears(SetupKind.Sync, SetupStatus.NeedsYou)
        receiver.skip(SetupKind.Sync)
        connected.hears(SetupKind.Sync, SetupStatus.Waiting)
        receiver.state.first { state -> state!!.steps.any { it.kind == SetupKind.Extensions && it.status == SetupStatus.NeedsYou } }
        receiver.skip(SetupKind.Extensions)
        assertEquals(listOf(SetupStatus.Waiting, SetupStatus.Waiting), connected.over().map { it.status })
    }

    @Test
    fun repos_are_skipped_too() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(keys = emptySet(), repos = listOf("https://repo.example/index.min.json"))))
        receiver.state.first { it != null }
        receiver.skip(SetupKind.Extensions)
        connected.link.send(SetupEnd)
        assertEquals(listOf(SetupStep(SetupKind.Extensions, SetupStatus.Waiting, "Skipped")), connected.over())
        assertEquals(emptyList<String>(), tv.settings.customUrls.first())
    }

    @Test
    fun skipped_before_it_is_their_turn() = test {
        offered = listOf("a")
        answer = { null }
        var signIns = 0
        signIn = {
            signIns++
            null
        }
        val receiver = receiver()
        val connected = Phone().connect()
        val offer = offer(keys = emptySet(), rows = listOf(row(1)), extensions = listOf(extension("a")), sync = sync())
        connected.link.send(SetupStart(offer))
        receiver.state.first { it != null }
        receiver.skip(SetupKind.Sync)
        receiver.skip(SetupKind.Extensions)
        connected.link.send(SetupEnd)
        assertEquals(
            listOf(
                SetupStep(SetupKind.Continue, SetupStatus.Done),
                SetupStep(SetupKind.Extensions, SetupStatus.Waiting, "Skipped 1 of 1 extensions"),
                SetupStep(SetupKind.Sync, SetupStatus.Waiting, "Skipped"),
            ),
            connected.over(),
        )
        assertEquals(0 to 1, signIns to caughtUp)
        // The next setup isn't skipped
        answer = { DownloadAndInstallStatus.Installed }
        connected.sendAll(offer(keys = emptySet(), extensions = listOf(extension("a")), sync = sync()))
        assertEquals(listOf(SetupStatus.Done, SetupStatus.Done), connected.over().map { it.status })
    }

    @Test
    fun skipped_while_it_signs_in() = test {
        val isSigningIn = CompletableDeferred<Unit>()
        val answers = CompletableDeferred<String?>()
        signIn = {
            isSigningIn.complete(Unit)
            answers.await()
        }
        val receiver = receiver()
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), sync = sync()))
        isSigningIn.await()
        receiver.skip(SetupKind.Sync)
        answers.complete("Wrong email or password")
        // Without waiting for another one
        val steps = withTimeout(10.seconds) { connected.over() }
        assertEquals(listOf(SetupStep(SetupKind.Sync, SetupStatus.Waiting, "Skipped")), steps)
    }

    @Test
    fun some_extensions_do_not_work() = test {
        offered = listOf("a", "b", "c")
        answer = {
            when (it) {
                "a" -> DownloadAndInstallStatus.Installed
                "b" -> DownloadAndInstallStatus.Cancelled
                else -> DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "broken")
            }
        }
        receiver()
        val connected = Phone().connect()
        connected.sendAll(offer(keys = emptySet(), extensions = listOf("a", "b", "c", "nowhere").map(::extension)))
        assertEquals(
            SetupStep(SetupKind.Extensions, SetupStatus.Failed, "Couldn't install 2 of 4 extensions. Skipped 1 of 4 extensions"),
            connected.over().single(),
        )
    }

    @Test
    fun a_list_of_extensions_without_end() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        val names = List(300) { extension("$it") } + extension("1") + LinkExtension("", "none") + LinkExtension("p".repeat(300), "long")
        connected.sendAll(offer(keys = emptySet(), extensions = listOf(LinkExtension("package.first", "n".repeat(5_000))) + names))
        connected.over()
        val extensions = receiver.state.value!!.extensions
        assertEquals(200, extensions.size)
        assertEquals(LinkExtension("package.first", "n".repeat(100)), extensions.first())
        assertEquals(200, extensions.distinctBy { it.packageName }.size)
    }

    // endregion

    // region It doesn't arrive

    @Test
    fun cut_off_halfway() = test {
        val receiver = receiver()
        val bytes = zip("favorites.json" to favoriteJson(1)) + ByteArray(SetupData.MAX_BYTES)
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(bytes, rows = listOf(row(1)))))
        assertFalse((connected.answer() as SetupProgress).isOver)
        connected.link.send(SetupData(bytes.copyOf(SetupData.MAX_BYTES)))
        assertTrue(receiver.fromPhone.first { it })
        while (folder.listFiles().orEmpty().none { it.length() > 0 }) yield()
        connected.leave()

        val state = receiver.state.first { it?.isOver == true }!!
        assertEquals(SetupStep(SetupKind.Backup, SetupStatus.Failed, LEFT), state.steps.first())
        assertEquals(LEFT, state.problem)
        assertFalse(receiver.fromPhone.value)
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        assertEquals(emptyList<DbModel>(), tv.items.getAllFavoritesSync())
        assertEquals(emptyList<ContinueWatching>(), tv.history.getNewestContinueWatching(10))
    }

    // Its connection is still there, but nothing comes
    @Test
    fun a_phone_that_falls_silent() = test {
        val receiver = receiver(patience = 200.milliseconds)
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(ByteArray(10))))
        assertEquals(LEFT, connected.over().first().detail)
        assertFalse(receiver.fromPhone.value)
    }

    @Test
    fun empty_pieces_are_no_progress() = test {
        receiver(patience = 1.seconds)
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(ByteArray(10))))
        val sending = scope.launch {
            while (true) {
                connected.link.send(SetupData(ByteArray(0)))
                delay(20.milliseconds)
            }
        }
        assertEquals(LEFT, connected.over().first().detail)
        sending.cancel()
    }

    @Test
    fun a_missing_piece() = test {
        receiver()
        val bytes = zip("favorites.json" to favoriteJson(1))
        val connected = Phone().connect()
        connected.send(offer(bytes + 0), bytes)
        connected.link.send(SetupEnd)
        assertEquals(SetupStep(SetupKind.Backup, SetupStatus.Failed, INCOMPLETE), connected.over().first())
        assertEquals(emptyList<DbModel>(), tv.items.getAllFavoritesSync())
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
    }

    @Test
    fun one_damaged_part() = test {
        receiver()
        val bytes = zip(
            "favorites.json" to favoriteJson(1),
            "notes.json" to """[{"itemUrl": 1, Hidden title""",
            "bookmarks.json" to "[]",
            "lists.json" to """[{"item":{"uuid":"list1","name":"Later"},"list":[]}]""",
            "notifications.json" to "[]",
            "incognito_sources.json" to "[]",
        )
        val connected = Phone().connect()
        connected.send(offer(bytes, rows = listOf(row(1))), bytes)
        connected.link.send(SetupEnd)
        assertEquals(
            listOf(
                SetupStep(SetupKind.Backup, SetupStatus.Failed, "Couldn't restore: Notes"),
                SetupStep(SetupKind.Continue, SetupStatus.Done),
            ),
            connected.over(),
        )
        assertEquals("show1", tv.items.getAllFavoritesSync().single().url)
        assertEquals("Later", tv.lists.getAllListsSync().single().item.name)
        assertEquals(1, tv.history.getNewestContinueWatching(10).size)
        assertFalse(ShadowLog.getLogs().any { "Hidden title" in it.msg.orEmpty() || "Hidden title" in it.throwable?.message.orEmpty() })
        assertTrue(ShadowLog.getLogs().any { it.tag == "SetupRestore" && "notes.json" in it.msg && "Exception" in it.msg })
    }

    @Test
    fun a_part_that_needs_too_much_memory() = test {
        receiver(notes = object : NotesDao by tv.notes {
            override suspend fun getAllNotesSync() = throw OutOfMemoryError()
        })
        val bytes = zip("notes.json" to "[]", "favorites.json" to favoriteJson(1))
        val connected = Phone().connect()
        connected.send(offer(bytes, keys = setOf("favorites.json", "notes.json")), bytes)
        connected.link.send(SetupEnd)
        assertEquals("Couldn't restore: Notes", connected.over().single().detail)
        assertEquals(1, tv.items.getAllFavoritesSync().size)
    }

    // The phone would show it as ended, and then as going on
    @Test
    fun nothing_comes_after_the_end() = test {
        receiver(sayAgain = 1.milliseconds)
        val connected = Phone().connect()
        repeat(300) { n ->
            connected.link.send(SetupStart(offer(keys = emptySet(), rows = listOf(row(1, time = n + 1L)))))
            connected.link.send(SetupEnd)
            connected.over()
        }
        // All of the others are in front of its answer
        connected.link.send(SetupStart(offer(keys = emptySet())))
        connected.link.send(SetupEnd)
        val ended = mutableSetOf<Long>()
        connected.heard.takeWhile { (it as? SetupProgress)?.id != offers }.filterIsInstance<SetupProgress>().forEach {
            assertTrue("${it.id}", it.isOver || it.id !in ended)
            if (it.isOver) ended += it.id
        }
        assertEquals(300, ended.size)
    }

    @Test
    fun a_second_phone_waits() = test {
        val checking = CompletableDeferred<Unit>()
        val go = CompletableDeferred<Unit>()
        repo = {
            checking.complete(Unit)
            go.await()
            RepoCheck.Found("Repo", emptyList())
        }
        val receiver = receiver()
        val first = Phone().connect()
        val second = Phone().connect()
        val bytes = zip("favorites.json" to favoriteJson(1))
        val offer = offer(bytes, keys = setOf("favorites.json"), repos = listOf("https://repo.example"))
        first.send(offer, bytes)
        assertTrue(first.answer() is SetupProgress)

        // While it receives
        second.link.send(SetupStart(offer))
        assertEquals(SetupRefused(LinkRefusal.Busy), second.answer())
        // Neither changes what the first one sends
        second.link.send(SetupData(byteArrayOf(1)))
        second.link.send(SetupEnd)
        first.link.send(SetupEnd)

        // While it works. That also holds for the first phone.
        checking.await()
        assertFalse(receiver.fromPhone.value)
        for (phone in listOf(second, first)) {
            phone.link.send(SetupStart(offer))
            while (phone.answer() != SetupRefused(LinkRefusal.Busy)) yield()
        }
        go.complete(Unit)
        assertEquals(listOf(SetupStatus.Done, SetupStatus.Done), first.over().map { it.status })

        second.send(offer, bytes)
        second.link.send(SetupEnd)
        assertEquals(listOf(SetupStatus.Done, SetupStatus.Done), second.over().map { it.status })
    }

    @Test
    fun the_same_phone_can_start_over() = test {
        receiver()
        val bytes = zip("favorites.json" to favoriteJson(1))
        val offer = offer(bytes, keys = setOf("favorites.json"))
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer))
        connected.link.send(SetupData(byteArrayOf(1, 2, 3)))
        connected.send(offer, bytes)
        connected.link.send(SetupEnd)
        assertEquals(SetupStatus.Done, connected.over().single().status)
        assertEquals(1, tv.items.getAllFavoritesSync().size)
    }

    // Otherwise the phone would think that the TV is gone
    @Test
    fun a_long_restore_is_not_silent() = test {
        val go = CompletableDeferred<Unit>()
        repo = {
            go.await()
            RepoCheck.Found("Repo", emptyList())
        }
        receiver(sayAgain = 20.milliseconds)
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(keys = emptySet(), repos = listOf("https://repo.example"))))
        connected.link.send(SetupEnd)
        val running = SetupProgress(listOf(SetupStep(SetupKind.Extensions, SetupStatus.Running)), id = offers)
        repeat(3) { while (connected.answer() != running) yield() }

        // It also hears about it when it comes back
        connected.leave()
        connected.finder.value = listOf(OpenTv(server.tvId!!, "Living room", "127.0.0.1", server.port!!))
        connected.link.setForeground(true)
        while (connected.answers.tryReceive().isSuccess) yield()
        while (connected.answer() != running) yield()
        go.complete(Unit)
        assertEquals(SetupStatus.Done, connected.over().single().status)
    }

    @Test
    fun a_phone_that_comes_back_hears_how_it_ended() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(keys = emptySet(), rows = listOf(row(1)))))
        connected.link.send(SetupEnd)
        connected.over()
        connected.leave()
        while (connected.answers.tryReceive().isSuccess) yield()
        connected.finder.value = listOf(OpenTv(server.tvId!!, "Living room", "127.0.0.1", server.port!!))
        connected.link.setForeground(true)
        assertEquals(receiver.state.value!!.steps, connected.over())
    }

    // endregion

    // region A phone that means harm, or a damaged file

    @Test
    fun only_what_was_offered_and_is_allowed_is_restored() = test {
        receiver()
        val bytes = zip(
            "settings" to "{}",
            "../../databases/list.db" to "evil",
            "/data/data/com.programmersbox.animeworldtv/files/evil" to "evil",
            "favorites.json" to favoriteJson(1),
            // Not offered
            "notes.json" to """[{"itemUrl":"show1","itemTitle":"","content":"note"}]""",
        )
        val before = temporary.root.walk().filterNot { it.startsWith(folder) }.map { it.path }.filterNot { ".db" in it }.toList()
        val connected = Phone().connect()
        connected.send(offer(bytes, keys = setOf("favorites.json", "settings", "activity.json", "../evil")), bytes)
        connected.link.send(SetupEnd)
        assertEquals(SetupStatus.Done, connected.over().single().status)
        assertEquals(1, tv.items.getAllFavoritesSync().size)
        assertEquals(0, tv.notes.getAllNotesSync().size)
        assertEquals(0, tv.forbidden.restored)
        assertEquals(before, temporary.root.walk().filterNot { it.startsWith(folder) }.map { it.path }.filterNot { ".db" in it }.toList())
    }

    @Test
    fun a_file_that_is_no_backup() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        val whole = zip("favorites.json" to favoriteJson(1), "notes.json" to Random(2).nextBytes(5_000).joinToString())
        val files = listOf(ByteArray(0), Random(1).nextBytes(100_000), whole.copyOf(whole.size - 3_000), "PK\u0003\u0004".toByteArray())
        for (bytes in files) {
            connected.send(offer(bytes, keys = setOf("notes.json"), rows = listOf(row(1))), bytes)
            connected.link.send(SetupEnd)
            val steps = connected.over()
            assertEquals(SetupStep(SetupKind.Backup, SetupStatus.Failed, "Couldn't restore: Notes"), steps.first())
            assertEquals(SetupStatus.Done, steps.last().status)
            receiver.state.first { it!!.isOver }
        }
    }

    // A few kilobytes that would fill the memory, or the storage
    @Test
    fun a_file_that_grows_without_end() = test {
        receiver()
        fun bomb(name: String, megabytes: Int) = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(name))
                // Nothing is wrong with it but its size
                zip.write("[]".toByteArray())
                val spaces = ByteArray(1024 * 1024) { ' '.code.toByte() }
                repeat(megabytes) { zip.write(spaces) }
                zip.putNextEntry(ZipEntry("favorites.json"))
                zip.write(favoriteJson(1).toByteArray())
            }
        }.toByteArray()

        val connected = Phone().connect()
        val keys = setOf("favorites.json", "notes.json")
        val big = bomb("notes.json", 20)
        connected.send(offer(big, keys), big)
        connected.link.send(SetupEnd)
        assertEquals("Couldn't restore: Notes", connected.over().single().detail)
        assertEquals(1, tv.items.getAllFavoritesSync().size)

        val huge = bomb("something", 150)
        connected.send(offer(huge, keys), huge)
        connected.link.send(SetupEnd)
        assertEquals("Couldn't restore: Favorites, Notes", connected.over().single().detail)
    }

    @Test
    fun an_offer_that_is_too_big() = test {
        val receiver = receiver()
        val connected = Phone().connect()
        suspend fun failsWith(reason: String, bytes: Long) {
            connected.link.send(SetupStart(offer().copy(backupBytes = bytes)))
            assertEquals(SetupStep(SetupKind.Backup, SetupStatus.Failed, reason), connected.over().first())
            assertFalse(receiver.fromPhone.value)
            assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        }
        failsWith("This is too much for the TV.", 200_000_001)
        failsWith("This is too much for the TV.", Long.MAX_VALUE)
        failsWith("This is too much for the TV.", -1)
        freeBytes = 60_000_000
        failsWith(NO_SPACE, 20_000_000)
    }

    @Test
    fun more_than_was_offered() = test {
        receiver()
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(ByteArray(10))))
        connected.link.send(SetupData(ByteArray(11)))
        assertEquals(INCOMPLETE, connected.over().first().detail)
        // Nothing listens anymore
        connected.link.send(SetupData(ByteArray(10)))
        connected.link.send(SetupEnd)
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
    }

    @Test
    fun rows_that_make_no_sense() = test {
        receiver()
        val connected = Phone().connect()
        val rows = listOf(
            row(1).copy(positionMs = -5, durationMs = -1, time = Long.MAX_VALUE),
            row(2).copy(itemUrl = ""),
            row(3).copy(episodeUrl = "x".repeat(9_000)),
        )
        connected.link.send(SetupStart(offer(keys = emptySet(), rows = rows)))
        connected.link.send(SetupEnd)
        connected.over()
        val saved = tv.history.getNewestContinueWatching(10).single()
        assertEquals("show1", saved.itemUrl)
        assertEquals(listOf(0L, 0L), listOf(saved.positionMs, saved.durationMs))
        assertTrue(saved.time <= System.currentTimeMillis())
    }

    @Test
    fun only_the_newest_rows() = test {
        receiver()
        val connected = Phone().connect()
        connected.link.send(SetupStart(offer(keys = emptySet(), rows = (1..70).map { row(it, time = it.toLong()) })))
        connected.link.send(SetupEnd)
        connected.over()
        assertEquals((21L..70L).toList(), tv.history.getNewestContinueWatching(100).map { it.time }.sorted())
    }

    @Test
    fun the_newest_of_both_devices_stay() = test {
        receiver()
        (1..40).forEach { tv.history.saveContinueWatching(ContinueWatching("tv$it", "source", "", "", "e", "", 1, 2, it * 2L)) }
        val connected = Phone().connect()
        // Older ones come after newer ones
        connected.link.send(SetupStart(offer(keys = emptySet(), rows = (1..40).map { row(it, time = it * 2L + 1) })))
        connected.link.send(SetupEnd)
        connected.over()
        assertEquals((32L..81L).toList(), tv.history.getNewestContinueWatching(100).map { it.time }.sorted())
    }

    // endregion

    @Test
    fun what_a_crash_left_is_deleted() = test {
        folder.mkdirs()
        File(folder, "old.zip").writeText("private")
        val receiver = receiver()
        while (folder.exists()) yield()
        assertNull(receiver.state.value)
    }
}
