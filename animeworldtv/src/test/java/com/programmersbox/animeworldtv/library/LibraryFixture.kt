package com.programmersbox.animeworldtv.library

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.animeworldtv.ai.OnScreenAiText
import com.programmersbox.animeworldtv.data.BackupPlace
import com.programmersbox.animeworldtv.data.BackupPlaces
import com.programmersbox.animeworldtv.details.DetailsContent
import com.programmersbox.animeworldtv.details.DetailsUi
import com.programmersbox.animeworldtv.details.IdleDetailsActions
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.details.TitleEdits
import com.programmersbox.animeworldtv.downloads.DownloadsScreen
import com.programmersbox.animeworldtv.downloads.DownloadsViewModel
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.FilesContext
import com.programmersbox.animeworldtv.downloads.TvDownloads
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.titles.ListFit
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.updates.OverviewOptionsKey
import com.programmersbox.animeworldtv.updates.OverviewOptionsPage
import com.programmersbox.animeworldtv.updates.OverviewScreen
import com.programmersbox.animeworldtv.updates.UpdateErrorsScreen
import com.programmersbox.animeworldtv.updates.UpdatesScreen
import com.programmersbox.animeworldtv.updates.UpdatesViewModel
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.BookmarkDao
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.FavoriteFtsHit
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HeatMapItem
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListMoodRow
import com.programmersbox.favoritesdatabase.MoodTagRow
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AutomaticAi
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFactsBuilder
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailySummary
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineResolver
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.TemplateEngine
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggester
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.dailyoverview.DailyOverviewViewModel
import com.programmersbox.kmpuiviews.presentation.dailyoverview.settings.DailyOverviewSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.favorite.FavoriteViewModel
import com.programmersbox.kmpuiviews.presentation.history.HistoryViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationScreenViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.UpdateSummaryCache
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuCustomListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.OtakuListViewModel
import com.programmersbox.kmpuiviews.presentation.updatecheck.UpdateCheckErrorsViewModel
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.FavoritesSearchRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toKotlinLocalDate
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Library in the real shell over databases in memory, with Details as the page a title opens. */
class LibraryFixture(private val compose: AndroidComposeTestRule<*, out ComponentActivity>) {

    /** Every show has three parts, whose links never arrive. */
    inner class Source(override val serviceName: String, override val displayName: String) : KmpApiService {
        override val baseUrl = "https://$serviceName.example"

        override suspend fun itemInfo(model: KmpItemModel) = KmpInfoModel(
            title = model.title, description = "", url = model.url, imageUrl = "",
            chapters = (1..3).map { KmpChapterModel("Part $it", "${model.url}/$it", "", "", this) },
            genres = emptyList(), alternativeNames = emptyList(), source = this,
        )

        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            played += chapterModel.url
            awaitCancellation()
        }
    }

    val hoshi = Source("hoshi", "Hoshi Stream")
    val kitsune = Source("kitsune", "Kitsune TV")

    /** Null until the database has answered. */
    val favorites = MutableStateFlow<List<DbModel>?>(emptyList())
    val moods = MutableStateFlow(emptyList<MoodTagRow>())
    val listMoods = MutableStateFlow(emptyList<ListMoodRow>())
    val sources = SourceRepository()
    val navigation = Navigation3Actions(TvHome)
    val lists by lazy { TestLists(compose.activity) }

    val history = MutableStateFlow(emptyList<RecentModel>())
    val continuing = MutableStateFlow(emptyList<ContinueWatching>())

    /** The page doesn't hear about changes of [history] while this is true. */
    @Volatile
    var historyIsLate = false

    val bookmarks = MutableStateFlow(emptyList<BookmarkedChapter>())
    val notes = MutableStateFlow(emptyList<NoteItem>())

    /** While set, a note is written only once this is complete. */
    var noteGate: CompletableDeferred<Unit>? = null

    /** Null until the database has answered. */
    val incognito = MutableStateFlow<List<IncognitoSource>?>(emptyList())

    val updates = MutableStateFlow(emptyList<NotificationItem>())

    var cardSize by mutableStateOf(TvCardSize.Normal)

    /** The pages don't hear about changes of [updates] while this is true. */
    @Volatile
    var updatesAreLate = false

    val lastReport = MutableStateFlow<UpdateCheckReport?>(null)
    private val reportStore = object : UpdateCheckReportStore {
        override val report = lastReport
        override suspend fun current() = lastReport.value
        override suspend fun save(report: UpdateCheckReport) = error("unused")
    }
    val work = TestWork()

    /** How many episodes were started on the day before. */
    var startedYesterday = 0
    val episodesWatched = mutableListOf<ChapterWatched>()

    /** Answers for everything but the day before. */
    var aiText: AiText = NoAiText

    /** Writes the summary of the day before. Without one that is up to the template. */
    var summaryEngine: SummaryEngine? = null

    /** What a model wrote about the day before, earlier. */
    var savedSummary: String? = null

    /** Where the downloads are. The activity has no drives of its own to test with. */
    var storage: Context = FilesContext(compose.activity)

    /** The rows of the queue, unless there is a [downloadQueue]. */
    val downloads = MutableStateFlow(emptyList<QueuedDownload>())
    val notifier = DefaultInAppNotifier(MainScope())
    var downloadQueue: DownloadQueueSource? = null

    /** The connected phones, and what they got. */
    val phones = MutableStateFlow(emptyList<BackupPlace.Phone>())
    val sent = CopyOnWriteArrayList<Pair<String, String>>()
    val chaptersWatched = MutableStateFlow(emptyList<ChapterWatched>())

    private val startEpisode = StartEpisode()

    /** How many view models of the History tab ended with their page. */
    var historyModelsCleared = 0

    /** The URLs of the episodes that began to load. */
    val played = CopyOnWriteArrayList<String>()

    /** The titles whose details were opened, as "title from source". */
    val opened = mutableListOf<String>()

    fun install(vararg installed: Source) =
        sources.setSources(installed.map { KmpSourceInformation(it, it.displayName, null, it.serviceName) })

    fun favorite(title: String, source: Source = hoshi, episodes: Int = 0, added: Long = 0) = DbModel(
        title = title, description = "About $title", url = "${source.baseUrl}/$title", imageUrl = "", source = source.serviceName,
        numChapters = episodes, createdAt = added,
    )

    /** Puts [title] in the history. */
    fun watched(title: String, at: Long, source: Source = hoshi) = history.update {
        it + RecentModel(title, "About $title", "${source.baseUrl}/$title", "", source.serviceName, timestamp = at)
    }

    /** Makes [title] incognito, or a whole source if there is none. */
    fun hide(title: String?, source: Source = hoshi) = incognito.update {
        val name = if (title == null) source.serviceName else "${source.baseUrl}/$title"
        it.orEmpty() + IncognitoSource(name, title ?: source.serviceName, isIncognito = true)
    }

    /** Bookmarks an episode of [title], which has three. */
    fun bookmarked(title: String, episode: Int, at: Long = 0, source: Source = hoshi) = bookmarks.update {
        val url = "${source.baseUrl}/$title"
        it + BookmarkedChapter("$url/$episode", "Part $episode", url, title, "", source.serviceName, timestamp = at)
    }

    fun noted(title: String, text: String, at: Long = 0, source: Source = hoshi) = notes.update {
        it + NoteItem("${source.baseUrl}/$title", title, text, timestamp = at)
    }

    /** Puts an update of [title] in Updates, or replaces the one it has, as a check does. */
    fun updated(title: String, at: Long, episode: String = "Part 4", source: Source = hoshi) = updates.update { rows ->
        val url = "${source.baseUrl}/$title"
        rows.filterNot { it.url == url } + NotificationItem(
            id = url.hashCode(), url = url, summaryText = "$title · 1 new episode: $episode", notiTitle = title,
            imageUrl = "", source = source.serviceName, contentTitle = title, createdAt = at,
        )
    }

    /** Marks an episode of [title] as watched. */
    fun finished(title: String, episode: Int, at: Long, source: Source = hoshi) {
        val url = "${source.baseUrl}/$title"
        episodesWatched += ChapterWatched("$url/$episode", "Part $episode", url, createdAt = at)
    }

    /** Puts part 3 of [title] in Continue watching, with 14 minutes left. */
    fun started(title: String, source: Source = hoshi) = continuing.update {
        val url = "${source.baseUrl}/$title"
        it + ContinueWatching(url, source.serviceName, title, "", "$url/3", "Part 3", 600_000, 1_440_000, 0)
    }

    /** Titles that sort in this order. */
    fun shows(count: Int) = List(count) { favorite("Show ${"%02d".format(it)}") }

    fun mood(favorite: DbModel, vararg names: String) = moods.update { rows ->
        rows + MoodTagRow(url = favorite.url, moods = names.joinToString(",", "[", "]") { "\"$it\"" }, updatedAt = 0)
    }

    private val itemDao = proxy<ItemDao> { method, args ->
        when (method) {
            "getAllFavorites" -> favorites.filterNotNull()
            "favoriteMoodRows" -> moods
            "allMoodRows" -> moods
            "listMoodsFlow" -> listMoods
            "listMoodsOnce" -> listMoods.value.find { it.listUuid == args[0] }
            "upsertListMoods" -> (args[0] as ListMoodRow).let { row ->
                listMoods.update { rows -> rows.filterNot { it.listUuid == row.listUuid } + row }
            }
            "deleteListMoods" -> listMoods.update { rows -> rows.filterNot { it.listUuid == args[0] } }
            "searchFavorites" -> favorites.filterNotNull().map { rows -> rows.mapNotNull { it.hit(args[0] as String) } }
            "getIncognitoSourceSync" -> incognito.value?.find { it.source == args[0] }
            "getAllIncognitoSourcesSync" -> incognito.value.orEmpty()
            "getAllIncognitoSources" -> incognito.filterNotNull()
            "getChaptersWatchedBetween" -> episodesWatched.filter { it.createdAt in args[0] as Long..<args[1] as Long }
            "getAllChapters" -> chaptersWatched.map { rows -> rows.filter { it.favoriteUrl == args[0] } }
            "getAllChaptersSync" -> episodesWatched.filter { it.favoriteUrl == args[0] }
            "getFavoritesByUrls" -> favorites.value.orEmpty().filter { it.url in args[0] as List<*> }
            "getNotificationsCreatedBetween" -> updates.value.filter { it.createdAt in args[0] as Long..<args[1] as Long }
            "insertFavorite" -> favorites.update { it.orEmpty() + args[0] as DbModel }
            "getAllNotificationsFlow" -> updates.filter { !updatesAreLate }
            "getAllNotificationCount" -> updates.map { it.size }
            "getAllNotifications" -> updates.value
            "deleteNotification" -> updates.update { rows -> rows.filterNot { it.url == (args[0] as NotificationItem).url } }
            "deleteAllNotifications" -> updates.value.size.also { updates.value = emptyList() }
            "deleteFavorite" -> favorites.update { rows -> rows?.filterNot { it.url == (args[0] as DbModel).url } }
            else -> error(method)
        }
    }

    private val historyDao = proxy<HistoryDao> { method, args ->
        when (method) {
            "getRecentlyViewed" -> history.filter { !historyIsLate }
            "getAllRecentlyViewedSync" -> history.value
            "getContinueWatching" -> continuing
            "getRecentByUrl" -> history.value.find { it.url == args[0] }
            "deleteRecent" -> history.update { rows -> rows.filterNot { it.url == (args[0] as RecentModel).url } }
            "deleteContinueWatching" -> continuing.update { rows -> rows.filterNot { it.itemUrl == args[0] } }
            "deleteAllRecentHistory" -> history.value.size.also { history.value = emptyList() }
            "deleteAllContinueWatching" -> continuing.value = emptyList()
            else -> error(method)
        }
    }

    private val heatMapDao = proxy<HeatMapDao> { method, args ->
        if (method == "getHeatMapByDate") HeatMapItem(args[0] as LocalDate, startedYesterday) else error(method)
    }

    private val bookmarkDao = proxy<BookmarkDao> { method, args ->
        when (method) {
            "getAllBookmarks" -> bookmarks.map { rows -> rows.sortedByDescending { it.timestamp } }
            "deleteBookmarkByUrl" -> bookmarks.update { rows -> rows.filterNot { it.chapterUrl == args[0] } }
            else -> error(method)
        }
    }

    private val notesDao = proxy<NotesDao> { method, args ->
        when (method) {
            "searchNoteHits" -> flowOf(emptyList<Any>())
            "getAllNotes" -> notes.map { rows -> rows.sortedByDescending { it.timestamp } }
            "getNote" -> notes.map { rows -> rows.find { it.itemUrl == args[0] } }.onStart { noteGate?.await() }
            "upsertNote" -> (args[0] as NoteItem).let { note ->
                notes.update { rows -> rows.filterNot { it.itemUrl == note.itemUrl } + note }
            }
            "removeNote" -> notes.update { rows -> rows.filterNot { it.itemUrl == args[0] } }
            else -> error(method)
        }
    }

    /** As the real index: every word, or one with OR, has to begin a word of the title or of the description. */
    private fun DbModel.hit(match: String): FavoriteFtsHit? {
        val words = Regex("\"([^\"]*)\"").findAll(match).map { it.groupValues[1].lowercase() }.toList()
        fun String.has(word: String) = lowercase().split(" ").any { it.startsWith(word) }
        fun isIn(word: String) = title.has(word) || description.has(word)
        if (if (" OR " in match) words.none(::isIn) else !words.all(::isIn)) return null
        val inTitle = words.any { title.has(it) }
        return FavoriteFtsHit(
            url = url,
            score = 0.0,
            titleHighlight = if (inTitle) "\u0002$title\u0003" else title,
            descriptionSnippet = if (inTitle) description else "\u0002$description\u0003",
        )
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            // Compose compares what it remembers
            if (method.name == "equals") self === args[0] else answer(method.name, arrayOf(*args.orEmpty()))
        } as T

    private inline fun <reified T> unused() = proxy<T> { method, _ -> error(method) }

    private val pages = entryProvider<NavKey> {
        entry<TvHome> { TvButton("Home page", onClick = {}) }
        entry<Screen.RecentScreen> { TvButton("Browse page", onClick = {}) }
        entry<Screen.ExtensionListScreen> { TvButton("Extensions page", onClick = {}) }
        entry<Screen.FavoriteScreen> { LibraryScreen() }
        entry<Screen.NotificationScreen> { UpdatesScreen() }
        entry<TvDownloads> { DownloadsScreen() }
        entry<VideoScreen>(metadata = FullScreenMetadata) { key -> TvButton("Player of ${key.showName}", onClick = {}) }
        entry<Screen.UpdateCheckErrors> { UpdateErrorsScreen() }
        entry<Screen.DailyOverview>(metadata = FullScreenMetadata) { OverviewScreen() }
        entry<OverviewOptionsKey> { OverviewOptionsPage() }
        entry<Screen.CustomListScreen.CustomListItem> { key -> ListScreen(key.uuid, koinViewModel { parametersOf(key) }) }
        entry<Screen.DetailsScreen.Details>(metadata = FullScreenMetadata) { key ->
            val source = listOf(hoshi, kitsune).first { it.serviceName == key.source }
            remember { opened += "${key.title} from ${source.displayName}" }
            val item = KmpItemModel(key.title, "", "${source.baseUrl}/${key.title}", "", source)
            val start = remember { startEpisode.take(item.url) }
            // Loads only for an episode. The other tests need nothing of it.
            val info by produceState<KmpInfoModel?>(null) { if (start != null) value = source.itemInfo(item) }
            DetailsContent(DetailsUi(item, info, startEpisode = start), IdleDetailsActions)
        }
    }

    private val moodRepository by lazy { MoodRepository(itemDao, aiText) }
    val moodsOfLists by lazy { ListMoodRepository(itemDao, lists.dao, aiText, moodRepository) }

    fun show(page: TvDestination = TvDestination.Library) {
        // A TV keeps the focused item further from the edge than other devices do
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        otakuDataStore = TestPreferences()
        val signedOut = proxy<AuthManager> { method, _ -> if (method == "isLoggedIn") false else error(method) }
        val alerter = SystemAlerter(itemDao, compose.activity, "tv")
        val repository = FavoritesRepository(
            dao = itemDao,
            systemAlerter = alerter,
            authManager = signedOut,
            sourceRepository = sources,
        )
        val bookmarkRepository = BookmarkRepository(bookmarkDao, signedOut)
        val koin = koinApplication { modules(module {
            single<InAppNotifier> { notifier }
            single { SharedCoverBitmaps() }
            single { lists.repository }
            single { sources }
            single { repository }
            single { EpisodeFiles(storage) { downloadQueue?.observe() ?: downloads } }
            single { downloadQueue ?: DownloadQueueSource(storage) }
            single {
                val settingsMigration = DataStoreHandling().let {
                    AiSettingsMigration(it, { error("no key store") }, DataStoreAiSettings(it), AiNotices(it))
                }
                val places = BackupPlaces(
                    files = get(),
                    backup = Backup(unused(), Zipper(compose.activity, emptyList(), unused()), settingsMigration, null),
                    work = File(compose.activity.cacheDir, "places"),
                    scope = MainScope(),
                    rowsOnly = { _, _ -> error("unused") },
                    phones = phones,
                    sendToPhone = { file, name, _ -> sent += name to file.readText() },
                )
                ListFiles(places, lists.repository, notifier)
            }
            single {
                GenericAnimeTv(
                    context = compose.activity,
                    storageHolder = StorageHolder(),
                    watchLog = WatchLog(unused<HistoryDao>(), unused<HeatMapDao>(), repository, DataStoreHandling()),
                    episodeFiles = get(),
                    downloadQueue = get(),
                    dataStoreHandling = DataStoreHandling(),
                    notifier = get(),
                    appConfig = AppConfig("AnimeWorld", BuildType.NoFirebase, isDebug = true),
                )
            }
            single { moodsOfLists }
            single {
                val suggester = ListSuggester(moodRepository, moodsOfLists, aiText)
                ListFit(aiText, { repository.incognitoNames().first().hides(it.url, it.sourceName) }, { suggester.suggestions(listOf(it), emptySet()) })
            }
            single { startEpisode }
            single { DailyOverviewSettings(DataStoreHandling()) }
            viewModel { DailyOverviewSettingsViewModel(get()) }
            single { TitleEdits(bookmarkRepository, moodRepository, repository, IncognitoRepository(itemDao, alerter)) }
            viewModel { SavedViewModel(bookmarkRepository, notesDao, repository, historyDao, lists.repository) }
            viewModel { DetailsNotesViewModel(it.get(0), it.get(1), notesDao, aiText, signedOut) }
            viewModel { TitlesViewModel(sources, repository) }
            viewModel { ContinuingViewModel(historyDao, repository) }
            viewModel { DownloadsViewModel(get(), get(), DataStoreHandling(), repository, historyDao, sources, get()) }
            viewModel { UpdatesViewModel(itemDao, repository, reportStore, work) }
            viewModel {
                NotificationScreenViewModel(
                    db = ShownUpdates(itemDao, repository),
                    notificationRepository = NotificationRepository(compose.activity, itemDao),
                    aiText = OnScreenAiText(aiText),
                    reportStore = reportStore,
                    summaryCache = UpdateSummaryCache(),
                    genericInfo = get<GenericAnimeTv>(),
                )
            }
            viewModel {
                val template = TemplateEngine()
                val overviewSettings = get<DailyOverviewSettings>()
                savedSummary?.let {
                    val yesterday = java.time.LocalDate.now().minusDays(1).toKotlinLocalDate()
                    runBlocking { overviewSettings.cache(DailySummary(yesterday, SummaryEngineId.Local, it)) }
                }
                DailyOverviewViewModel(
                    factsBuilder = DailyFactsBuilder(
                        itemDao, heatMapDao, historyDao, reportStore, get<GenericAnimeTv>(),
                        incognito = { repository.incognitoNames().first() },
                    ),
                    resolver = EngineResolver(listOfNotNull(template, summaryEngine)),
                    settings = overviewSettings,
                    template = template,
                )
            }
            viewModel { UpdateCheckErrorsViewModel(reportStore, work, unused(), sources, aiText) }
            viewModel { HistoryViewModel(ShownHistory(historyDao, repository)).apply { addCloseable { historyModelsCleared++ } } }
            viewModel { OtakuListViewModel(lists.dao, get()) }
            viewModel { OtakuCustomListViewModel(it.get(), lists.dao, lists.repository, aiText, get(), moodRepository) }
            viewModel {
                FavoriteViewModel(
                    sourceRepository = sources,
                    favoritesRepository = repository,
                    searchRepository = FavoritesSearchRepository(itemDao, notesDao),
                    aiText = aiText,
                    moodRepository = moodRepository,
                )
            }
        }) }
        navigation.homeScreenNavigate(page.key)
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNavActions provides navigation, LocalNav3Actions provides navigation) {
                    TvTheme(cardSize = cardSize) { TvShell(navigation, EpisodeLoader(), pages) }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Opens the Lists tab, right after [show]. */
    fun openLists() = openTab(1)

    /** Opens the History tab, right after [show]. */
    fun openHistory() = openTab(2)

    /** Opens Bookmarks and notes, right after [show]. */
    fun openSaved() = openTab(3)

    private fun openTab(index: Int) {
        // Without favorites their message has focus first
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = index)
        compose.press(Key.DirectionCenter)
    }

    /**
     * OK on Cancel of the page that waits for a source. It ignores OK for its first 500 ms. A failing cover can take the
     * clock past them, but only if it fails in time.
     */
    fun pressCancel() {
        assertFocused("Cancel")
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionCenter)
    }

    fun control(text: String) = compose.onNode(hasText(text) and hasClickAction() and !hasSetTextAction())
    fun assertFocused(text: String) = control(text).assertIsFocused()

    fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** An episode began to load. Its source answers on another thread, and the main thread has to run to go on from there. */
    fun waitForPlayed() = compose.waitUntil(5_000) {
        compose.waitForIdle()
        played.isNotEmpty()
    }

    /** The search waits a moment for more text, and the database answers on another thread. */
    fun waitForFocus(text: String) = waitFor(isFocused() and hasText(text))
}

/** Checks that run only when a test says so. */
open class TestWork : WorkRepository {
    override val manualCheck = MutableStateFlow(emptyList<WorkInfoKmp>())
    override val allWorkCheck = MutableStateFlow(emptyList<WorkInfoKmp>())

    /** The threads that started a check. */
    val checks = CopyOnWriteArrayList<Thread>()
    val retries = AtomicInteger()

    override fun pruneWork(): Unit = error("unused")

    override fun checkManually() {
        checks += Thread.currentThread()
    }

    /** As the real one, it does nothing while a check runs. */
    override fun retryFailedUpdates(): Boolean {
        if (manualCheck.value.any { it.state == "RUNNING" }) return false
        retries.incrementAndGet()
        return true
    }

    companion object {
        fun info(state: String, progress: Int? = null, max: Int? = null) =
            listOf(WorkInfoKmp(state, "", progress, max, LocalDateTime(2026, 1, 1, 0, 0)))
    }
}
