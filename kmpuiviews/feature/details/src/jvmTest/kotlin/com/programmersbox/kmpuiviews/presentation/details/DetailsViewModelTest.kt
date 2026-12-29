package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.kmpuiviews.testing.clearAndJoin
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.lifecycle.ViewModelStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.BlurHashDatabase
import com.programmersbox.favoritesdatabase.BookmarkDatabase
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.ExceptionDatabase
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.telemetry.events.SourceError
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AiTextPrompts
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeCrashReporter
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.telemetry.AnalyticsEvent
import com.programmersbox.telemetry.events.FavoriteAdded
import com.programmersbox.telemetry.events.ItemViewed
import com.programmersbox.telemetry.events.OpenedFrom
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.testing.register
import com.programmersbox.datastore.NewSettingsHandling
import java.util.concurrent.atomic.AtomicInteger
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.FakeTranslationHandler
import com.programmersbox.kmpuiviews.utils.Cached
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DetailsViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val analytics = FakeAnalytics()

    private lateinit var itemDbFile: File
    private lateinit var itemDatabase: ItemDatabase

    private lateinit var bookmarkDbFile: File
    private lateinit var bookmarkDatabase: BookmarkDatabase

    private lateinit var blurHashDbFile: File
    private lateinit var blurHashDatabase: BlurHashDatabase

    private lateinit var exceptionDbFile: File
    private lateinit var exceptionDatabase: ExceptionDatabase

    private val sourceRepository = SourceRepository()

    // The ViewModel observes several Room-generated Flows, which emit on Room's own
    // (real, non-test-controlled) dispatcher. A test-dispatcher virtual-clock advance
    // doesn't drive those emissions, so wait for them with real time instead.
    // One thread plays the UI thread, as in the app: the ViewModel writes snapshot state on Main and the
    // test reads it on Main. Reading derivedStateOf (currentState) on another thread while Main writes its
    // inputs can cache a stale value that never recomputes.
    @OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
    private val mainThread = newSingleThreadContext("details-test-main")

    // Polls on Main with real time: Room emits on its own dispatcher, outside runTest's virtual clock.
    // The app sends a snapshot apply notification every frame, so each poll sends one too.
    private suspend fun awaitCondition(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Main) {
            withTimeout(5_000) {
                while (true) {
                    Snapshot.sendApplyNotifications()
                    if (condition()) break
                    delay(10)
                }
            }
        }
    }

    // snapshotFlow only sees a write after the apply notification, which Compose sends every frame in the app
    private suspend fun setDescription(vm: DetailsViewModel, text: String) {
        // the load assigns the description right after Success, so let it land before overriding it
        awaitCondition { vm.description.isNotEmpty() }
        vm.description = text
        Snapshot.sendApplyNotifications()
    }

    private fun details(source: String = "ExampleService") = Screen.DetailsScreen.Details(
        title = "Example",
        description = "Example",
        url = "https://example.com/",
        imageUrl = "https://picsum.photos/200/300",
        source = source,
    )

    private fun viewModel(
        details: Screen.DetailsScreen.Details? = details(),
        sharedCoverBitmaps: SharedCoverBitmaps = SharedCoverBitmaps(),
        aiText: AiText = FakeAiText(),
        translationHandler: TranslationHandler = FakeTranslationHandler(),
        tldrCache: TldrCache = TldrCache(),
        notifier: InAppNotifier? = null,
        crashReporter: FakeCrashReporter = FakeCrashReporter(),
        settings: NewSettingsHandling = createTestNewSettingsHandling(),
    ) = DetailsViewModel(
        details = details,
        genericInfo = FakeKmpGenericInfo(),
        blurHashDao = blurHashDatabase.blurDao(),
        sourceRepository = sourceRepository,
        favoritesRepository = FavoritesRepository(
            dao = itemDatabase.itemDao(),
            systemAlerter = SystemAlerter(),
            authManager = FakeAuthManager(),
            sourceRepository = sourceRepository,
            analytics = analytics,
        ),
        translationHandler = translationHandler,
        exceptionDao = exceptionDatabase.exceptionDao(),
        imageModifier = ImageModifier(),
        bookmarkRepository = BookmarkRepository(
            dao = bookmarkDatabase.bookmarkDao(),
            authManager = FakeAuthManager(),
        ),
        sharedCoverBitmaps = sharedCoverBitmaps,
        aiText = aiText,
        tldrCache = tldrCache,
        moodRepository = com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository(itemDatabase.itemDao(), aiText),
        crashReporter = crashReporter,
        settings = settings,
        analytics = analytics,
        notifier = notifier,
    ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainThread)

        sourceRepository.setSources(listOf(ExampleService.getSourceInformation()))

        itemDbFile = File.createTempFile("details-vm-item-test", ".db").also { it.deleteOnExit() }
        itemDatabase = Room.databaseBuilder<ItemDatabase>(name = itemDbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()

        bookmarkDbFile = File.createTempFile("details-vm-bookmark-test", ".db").also { it.deleteOnExit() }
        bookmarkDatabase = Room.databaseBuilder<BookmarkDatabase>(name = bookmarkDbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()

        blurHashDbFile = File.createTempFile("details-vm-blurhash-test", ".db").also { it.deleteOnExit() }
        blurHashDatabase = Room.databaseBuilder<BlurHashDatabase>(name = blurHashDbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()

        exceptionDbFile = File.createTempFile("details-vm-exception-test", ".db").also { it.deleteOnExit() }
        exceptionDatabase = Room.databaseBuilder<ExceptionDatabase>(name = exceptionDbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()

        // Open each DB now: a first open (driver load + schema create) can't be cancelled, so if a test
        // tears down before the ViewModel's first read finishes, clearAndJoin would have to wait it out.
        runBlocking {
            itemDatabase.itemDao().getAllFavoritesSync()
            bookmarkDatabase.bookmarkDao().getAllBookmarksSync()
            blurHashDatabase.blurDao().getHash(null).first()
            exceptionDatabase.exceptionDao().getExceptionCount().first()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        mainThread.close()
        // cleanUp() only drops expired entries; every test here uses the same url, so drop it outright.
        runBlocking { Cached.cache.remove("https://example.com/") }
        itemDatabase.close()
        itemDbFile.delete()
        bookmarkDatabase.close()
        bookmarkDbFile.delete()
        blurHashDatabase.close()
        blurHashDbFile.delete()
        exceptionDatabase.close()
        exceptionDbFile.delete()
    }

    @Test
    fun `starts with the cover handed off by the tapped card`() {
        val bitmaps = SharedCoverBitmaps()
        val cover = FakeImageBitmap(width = 2, height = 3)
        bitmaps.offer(SharedItemKey(url = "https://example.com/", source = "ExampleService"), cover)

        val vm = viewModel(sharedCoverBitmaps = bitmaps)

        assertNotNull(vm.imageBitmap)
        assertEquals(2, vm.imageBitmap?.width)
        // Taken once, so a later Details for the same item loads normally
        assertNull(bitmaps.take(SharedItemKey(url = "https://example.com/", source = "ExampleService")))
    }

    @Test
    fun `ignores a handed off cover for a different item`() {
        val bitmaps = SharedCoverBitmaps()
        bitmaps.offer(SharedItemKey(url = "https://other.com/", source = "ExampleService"), FakeImageBitmap(width = 2, height = 3))

        val vm = viewModel(sharedCoverBitmaps = bitmaps)

        assertNull(vm.imageBitmap)
    }

    @Test
    fun `uses cached info instead of refetching from source`() = runTest {
        val service = ExampleService()
        val cachedInfo = service.itemInfo(
            KmpItemModel(
                title = "Cached Title",
                description = "Cached Description",
                url = "https://example.com/",
                imageUrl = "https://picsum.photos/200/300",
                source = service,
            )
        ).copy(title = "Cached Title")
        Cached.cache["https://example.com/"] = cachedInfo

        val vm = viewModel()

        awaitCondition { vm.currentState is DetailState.Success }

        val state = vm.currentState as DetailState.Success
        assertEquals("Cached Title", state.info.title)
    }

    // A source whose answer each test sets, so a refresh can see a different title than the first load.
    private class ControlledService : KmpApiService {
        override val baseUrl = "https://example.com/"
        var calls = 0
        var next: suspend () -> KmpInfoModel = { info("New") }

        override suspend fun itemInfo(model: KmpItemModel): KmpInfoModel {
            calls++
            return next()
        }

        fun info(title: String) = KmpInfoModel(
            title = title,
            description = "$title description",
            url = "https://example.com/",
            imageUrl = "https://picsum.photos/200/300",
            chapters = emptyList(),
            genres = emptyList(),
            alternativeNames = emptyList(),
            source = this,
        )
    }

    private val controlled = ControlledService()
    private val notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)))

    private val crashReporter = FakeCrashReporter()

    private fun controlledViewModel(): DetailsViewModel {
        sourceRepository.setSources(
            listOf(KmpSourceInformation(apiService = controlled, name = "Controlled", icon = null, packageName = "com.controlled"))
        )
        return viewModel(details = details(source = "ControlledService"), notifier = notifier, crashReporter = crashReporter)
    }

    private fun DetailsViewModel.title() = (currentState as? DetailState.Success)?.info?.title

    @Test
    fun `refresh skips the cache`() = runTest {
        Cached.cache["https://example.com/"] = controlled.info("Old")
        val vm = controlledViewModel()
        awaitCondition { vm.title() == "Old" }
        assertEquals(0, controlled.calls)

        withContext(Dispatchers.Main) { vm.refresh() }

        awaitCondition { vm.title() == "New" && !vm.isRefreshing }
        assertEquals(1, controlled.calls)
        assertEquals("New", Cached.cache["https://example.com/"]?.title)
    }

    @Test
    fun `refresh failure keeps old details and shows an error banner`() = runTest {
        Cached.cache["https://example.com/"] = controlled.info("Old")
        controlled.next = { error("offline") }
        val vm = controlledViewModel()
        awaitCondition { vm.title() == "Old" }

        withContext(Dispatchers.Main) { vm.refresh() }

        awaitCondition { controlled.calls == 1 && !vm.isRefreshing }
        assertEquals("Old", vm.title())
        awaitCondition { notifier.banners.value.isNotEmpty() }
        assertEquals("Couldn't refresh", notifier.banners.value.single().title)
    }

    @Test
    fun `a failed first load shows the error and refresh retries`() = runTest {
        controlled.next = { error("offline") }
        val vm = controlledViewModel()
        awaitCondition { vm.currentState is DetailState.Error }

        controlled.next = { controlled.info("New") }
        withContext(Dispatchers.Main) { vm.refresh() }

        awaitCondition { vm.title() == "New" }
        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun `a source failure is not sent to crash reporting`() = runTest {
        controlled.next = { error("offline") }
        val vm = controlledViewModel()
        awaitCondition { vm.currentState is DetailState.Error }

        assertTrue(crashReporter.exceptions.isEmpty())
        assertTrue(analytics.events.any { it is SourceError })
    }

    @Test
    fun `second refresh while refreshing is ignored`() = runTest {
        Cached.cache["https://example.com/"] = controlled.info("Old")
        val gate = CompletableDeferred<KmpInfoModel>()
        controlled.next = { gate.await() }
        val vm = controlledViewModel()
        awaitCondition { vm.title() == "Old" }

        withContext(Dispatchers.Main) {
            vm.refresh()
            vm.refresh()
        }
        awaitCondition { controlled.calls == 1 }
        assertTrue(vm.isRefreshing)

        gate.complete(controlled.info("New"))
        awaitCondition { vm.title() == "New" && !vm.isRefreshing }
        assertEquals(1, controlled.calls)
    }

    @Test
    fun `stopRefresh cancels and keeps the old details`() = runTest {
        Cached.cache["https://example.com/"] = controlled.info("Old")
        controlled.next = { CompletableDeferred<KmpInfoModel>().await() }
        val vm = controlledViewModel()
        awaitCondition { vm.title() == "Old" }

        withContext(Dispatchers.Main) { vm.refresh() }
        awaitCondition { controlled.calls == 1 }
        withContext(Dispatchers.Main) { vm.stopRefresh() }

        awaitCondition { !vm.isRefreshing }
        assertEquals("Old", vm.title())
        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun `item_viewed fires once across a refresh`() = runTest {
        val vm = controlledViewModel()
        awaitCondition { vm.title() == "New" }
        withContext(Dispatchers.Main) { vm.refresh() }
        awaitCondition { controlled.calls == 2 && !vm.isRefreshing }

        assertEquals(1, analytics.events.filterIsInstance<ItemViewed>().size)
    }

    @Test
    fun `item_viewed fires once with source, media type and origin`() = runTest {
        val vm = viewModel(details = details().copy(from = OpenedFrom.RECENT))
        awaitCondition { vm.currentState is DetailState.Success }

        assertEquals<List<AnalyticsEvent>>(listOf(ItemViewed("ExampleService", "", OpenedFrom.RECENT)), analytics.events)
    }

    @Test
    fun `favorite from details sends favorite_added with details origin`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        vm.favoriteAction((vm.currentState as DetailState.Success).action as DetailFavoriteAction.Add)
        awaitCondition { vm.favoriteListener }

        assertTrue(FavoriteAdded("ExampleService", OpenedFrom.DETAILS) in analytics.events, analytics.events.toString())
    }

    @Test
    fun `favoriteAction Add persists favorite and flips currentState to Remove`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }

        val addAction = (vm.currentState as DetailState.Success).action as DetailFavoriteAction.Add
        vm.favoriteAction(addAction)

        awaitCondition { vm.favoriteListener }

        assertTrue(itemDatabase.itemDao().getDbModelSync("https://example.com/") != null)
        assertTrue((vm.currentState as DetailState.Success).action is DetailFavoriteAction.Remove)
    }

    @Test
    fun `favoriteAction Remove deletes favorite and flips currentState back to Add`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }

        val addAction = (vm.currentState as DetailState.Success).action as DetailFavoriteAction.Add
        vm.favoriteAction(addAction)
        awaitCondition { vm.favoriteListener }

        val removeAction = (vm.currentState as DetailState.Success).action as DetailFavoriteAction.Remove
        vm.favoriteAction(removeAction)
        awaitCondition { !vm.favoriteListener }

        assertTrue(itemDatabase.itemDao().getDbModelSync("https://example.com/") == null)
        assertTrue((vm.currentState as DetailState.Success).action is DetailFavoriteAction.Add)
    }

    @Test
    fun `toggleBookmark adds then removes a bookmark for a chapter`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }

        val chapter = (vm.currentState as DetailState.Success).info.chapters.first()

        vm.toggleBookmark(chapter)
        awaitCondition { vm.bookmarkedChapterUrls.contains(chapter.url) }
        assertTrue(chapter.url in vm.bookmarkedChapterUrls)

        vm.toggleBookmark(chapter)
        awaitCondition { !vm.bookmarkedChapterUrls.contains(chapter.url) }
        assertTrue(chapter.url !in vm.bookmarkedChapterUrls)
    }

    @Test
    fun `markAs true adds a watched chapter and reread clears it`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }

        val chapter = (vm.currentState as DetailState.Success).info.chapters.first()

        vm.markAs(chapter, true)
        awaitCondition { vm.chapters.any { it.url == chapter.url } }
        assertTrue(vm.chapters.any { it.url == chapter.url })

        vm.reread()
        awaitCondition { vm.chapters.isEmpty() }
        assertTrue(vm.chapters.isEmpty())
    }

    @Test
    fun `markAs does not stamp a read time, so it never counts as reading that day`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }

        val chapter = (vm.currentState as DetailState.Success).info.chapters.first()

        vm.markAs(chapter, true)
        awaitCondition { vm.chapters.any { it.url == chapter.url } }
        assertEquals(0L, vm.chapters.first { it.url == chapter.url }.createdAt)
    }

    @Test
    fun `selection toggle selectAll invert and clear`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        val chapters = (vm.currentState as DetailState.Success).info.chapters

        vm.toggleSelection(chapters[0].url)
        assertTrue(vm.isSelecting)
        assertEquals(setOf(chapters[0].url), vm.selectedChapterUrls.toSet())

        vm.toggleSelection(chapters[0].url)
        assertTrue(vm.selectedChapterUrls.isEmpty())
        assertFalse(vm.isSelecting)

        vm.toggleSelection(chapters[0].url)
        vm.selectAllChapters()
        assertEquals(10, vm.selectedChapterUrls.size)

        vm.clearSelection()
        assertTrue(vm.selectedChapterUrls.isEmpty())

        vm.toggleSelection(chapters[0].url)
        vm.toggleSelection(chapters[1].url)
        vm.invertSelection()
        assertEquals(8, vm.selectedChapterUrls.size)
        assertFalse(chapters[0].url in vm.selectedChapterUrls)
        assertFalse(chapters[1].url in vm.selectedChapterUrls)

        vm.selectAllChapters()
        vm.invertSelection()
        assertTrue(vm.selectedChapterUrls.isEmpty())
        assertFalse(vm.isSelecting)
    }

    @Test
    fun `setBookmarked true on mixed selection bookmarks all`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        val chapters = (vm.currentState as DetailState.Success).info.chapters
        val picked = chapters.take(3)

        vm.toggleBookmark(picked[0])
        awaitCondition { picked[0].url in vm.bookmarkedChapterUrls }

        vm.setBookmarked(picked, true)
        awaitCondition { picked.all { it.url in vm.bookmarkedChapterUrls } }
        assertTrue(picked.all { it.url in vm.bookmarkedChapterUrls })

        vm.setBookmarked(picked, false)
        awaitCondition { picked.none { it.url in vm.bookmarkedChapterUrls } }
        assertTrue(picked.none { it.url in vm.bookmarkedChapterUrls })
    }

    @Test
    fun `restoreReadState restores per-chapter prior state`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        val chapters = (vm.currentState as DetailState.Success).info.chapters
        val picked = chapters.take(2)

        vm.markAs(picked[0], true)
        awaitCondition { vm.chapters.any { it.url == picked[0].url } }

        vm.markChaptersAs(picked, true)
        awaitCondition { picked.all { c -> vm.chapters.any { it.url == c.url } } }

        vm.restoreReadState(picked, setOf(picked[0].url))
        awaitCondition {
            vm.chapters.any { it.url == picked[0].url } && vm.chapters.none { it.url == picked[1].url }
        }
        assertTrue(vm.chapters.any { it.url == picked[0].url })
        assertTrue(vm.chapters.none { it.url == picked[1].url })
    }

    @Test
    fun `markChaptersAs leaves already read chapters untouched`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        val chapters = (vm.currentState as DetailState.Success).info.chapters
        val picked = chapters.take(2)

        itemDatabase.itemDao().insertChapter(
            ChapterWatched(
                url = picked[0].url,
                name = picked[0].name,
                favoriteUrl = "https://example.com/",
                supabaseId = "synced-id",
                createdAt = 123L,
            )
        )
        awaitCondition { vm.chapters.any { it.url == picked[0].url } }

        vm.markChaptersAs(picked, true)
        awaitCondition { vm.chapters.any { it.url == picked[1].url } }

        val kept = vm.chapters.first { it.url == picked[0].url }
        assertEquals("synced-id", kept.supabaseId)
        assertEquals(123L, kept.createdAt)
    }

    @Test
    fun `restoreBookmarkState restores per-chapter prior state`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        val chapters = (vm.currentState as DetailState.Success).info.chapters
        val picked = chapters.take(2)

        vm.toggleBookmark(picked[0])
        awaitCondition { picked[0].url in vm.bookmarkedChapterUrls }

        vm.setBookmarked(picked, true)
        awaitCondition { picked.all { it.url in vm.bookmarkedChapterUrls } }

        vm.restoreBookmarkState(picked, setOf(picked[0].url))
        awaitCondition {
            picked[0].url in vm.bookmarkedChapterUrls && picked[1].url !in vm.bookmarkedChapterUrls
        }
        assertTrue(picked[0].url in vm.bookmarkedChapterUrls)
        assertTrue(picked[1].url !in vm.bookmarkedChapterUrls)
    }

    @Test
    fun `translateDescription updates description via TranslationHandler`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }

        val progress = mutableStateOf(false)
        vm.translateDescription(progress)

        awaitCondition { !progress.value }
        assertEquals("Example", vm.description)
    }

    @Test
    fun `tldr chip hidden for short description`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(AiTextPrompts.TLDR_MIN_CHARS + 1))
        awaitCondition { vm.tldrAvailable.value }

        setDescription(vm, "a".repeat(AiTextPrompts.TLDR_MIN_CHARS))
        awaitCondition { !vm.tldrAvailable.value }
        assertFalse(vm.tldrAvailable.value)
    }

    @Test
    fun `tldr chip hidden when no engine`() = runTest {
        val ai = FakeAiText()
        val vm = viewModel(aiText = ai)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))
        awaitCondition { vm.tldrAvailable.value }

        ai.engine = null
        setDescription(vm, "a".repeat(501))
        awaitCondition { !vm.tldrAvailable.value }
        assertFalse(vm.tldrAvailable.value)
    }

    @Test
    fun `tldr chip appears once engine becomes ready`() = runTest {
        val ai = FakeAiText(engine = null)
        val vm = viewModel(aiText = ai)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))
        assertFalse(vm.tldrAvailable.value)

        // Same description: only the retry can pick up the engine
        ai.engine = FakeAiText.ENGINE
        awaitCondition { vm.tldrAvailable.value }
    }

    @Test
    fun `tldr chip hidden for blank description`() = runTest {
        val vm = viewModel()
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))
        awaitCondition { vm.tldrAvailable.value }

        setDescription(vm, " ".repeat(500))
        awaitCondition { !vm.tldrAvailable.value }
        assertFalse(vm.tldrAvailable.value)
    }

    @Test
    fun `showTldr streams bullets to Done`() = runTest {
        val ai = FakeAiText(output = { _, _ -> flowOf("- one\n", "- two") })
        val vm = viewModel(aiText = ai)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))

        vm.showTldr()
        awaitCondition { vm.tldr.value is AiTextState.Done }

        val done = vm.tldr.value as AiTextState.Done
        assertEquals("- one\n- two", done.text)
        assertEquals(FakeAiText.ENGINE, done.engine)
        assertFalse(vm.tldrTranslated.value)
        assertFalse(vm.tldrTranslating.value)
    }

    @Test
    fun `showTldr uses cache on second call`() = runTest {
        val ai = FakeAiText()
        val vm = viewModel(aiText = ai)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))

        vm.showTldr()
        awaitCondition { vm.tldr.value is AiTextState.Done }
        vm.hideTldr()
        vm.showTldr()
        awaitCondition { vm.tldr.value is AiTextState.Done }

        assertEquals(1, ai.tldrCalls.size)
    }

    @Test
    fun `hiding right after the summary finishes still caches it`() = runTest {
        // Hide can land before the background cache write; the result must not be lost either way
        repeat(25) {
            val ai = FakeAiText()
            val cache = TldrCache()
            val vm = viewModel(aiText = ai, tldrCache = cache)
            awaitCondition { vm.currentState is DetailState.Success }
            setDescription(vm, "a".repeat(500))

            vm.showTldr()
            awaitCondition { vm.tldr.value is AiTextState.Done }
            vm.hideTldr()
            vm.showTldr()
            awaitCondition { vm.tldr.value is AiTextState.Done }

            assertEquals(1, ai.tldrCalls.size, "iteration $it")
        }
    }

    @Test
    fun `translated description marks footer`() = runTest {
        val ai = FakeAiText()
        val translator = object : TranslationHandler by FakeTranslationHandler() {
            override suspend fun translate(textToTranslate: String): String = "TRANSLATED"
        }
        val vm = viewModel(aiText = ai, translationHandler = translator)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))

        vm.showTldr()
        awaitCondition { vm.tldr.value is AiTextState.Done }

        assertEquals(listOf("TRANSLATED"), ai.tldrCalls)
        assertTrue(vm.tldrTranslated.value)
    }

    @Test
    fun `translation failure summarizes the original`() = runTest {
        val ai = FakeAiText()
        val translator = object : TranslationHandler by FakeTranslationHandler() {
            override suspend fun translate(textToTranslate: String): String = error("no model")
        }
        val vm = viewModel(aiText = ai, translationHandler = translator)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))

        vm.showTldr()
        awaitCondition { vm.tldr.value is AiTextState.Done }

        assertEquals(listOf("a".repeat(500)), ai.tldrCalls)
        assertFalse(vm.tldrTranslated.value)
        assertFalse(vm.tldrTranslating.value)
    }

    @Test
    fun `hideTldr returns to Idle and does not cancel cache`() = runTest {
        val cache = TldrCache()
        val vm = viewModel(tldrCache = cache)
        awaitCondition { vm.currentState is DetailState.Success }
        setDescription(vm, "a".repeat(500))

        vm.showTldr()
        awaitCondition { vm.tldr.value is AiTextState.Done }
        vm.hideTldr()

        awaitCondition { vm.tldr.value == AiTextState.Idle }
        assertEquals(AiTextState.Idle, vm.tldr.value)
        assertNotNull(cache["https://example.com/"])
    }

    // Other-source search on a load failure: "Failing" is the item's source; the rest are searched.
    private fun failingSource(
        onItemInfo: suspend FakeApiService.(KmpItemModel) -> KmpInfoModel = { throw IllegalStateException("down") },
    ) = FakeApiService(serviceName = "Failing", onItemInfo = onItemInfo)

    private fun searchViewModel(
        autoSearch: Boolean,
        vararg services: KmpApiService,
        details: Screen.DetailsScreen.Details = details(source = "Failing"),
        settings: NewSettingsHandling = createTestNewSettingsHandling(),
    ): DetailsViewModel {
        sourceRepository.setSources(emptyList())
        sourceRepository.register(*services)
        runBlocking { settings.detailsErrorAutoSearch.set(autoSearch) }
        return viewModel(details = details, settings = settings)
    }

    private fun DetailsViewModel.searchDone() =
        otherSources?.let { rows -> rows.isNotEmpty() && rows.none { it.status == OtherSourceStatus.Searching } } == true

    @Test
    fun settingOffNoSearch() = runTest {
        val searches = AtomicInteger(0)
        val vm = searchViewModel(
            false,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { searches.incrementAndGet(); listOf("Example") }),
        )
        awaitCondition { vm.currentState is DetailState.Error }

        assertNull(vm.otherSources)
        assertEquals(1, vm.failedLoads)
        assertEquals(0, searches.get())
    }

    @Test
    fun firstFailureSearchesOtherSourcesSkippingFailing() = runTest {
        val vm = searchViewModel(
            true,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { listOf("Example") }),
            FakeApiService(serviceName = "B", onSearch = { emptyList() }),
        )
        awaitCondition { vm.searchDone() }

        val rows = vm.otherSources!!
        assertEquals(listOf("A", "B"), rows.map { it.serviceName })
        assertEquals("A Display", rows[0].sourceName)
        assertEquals(OtherSourceStatus.Found, rows[0].status)
        assertEquals(1, rows[0].items.size)
        assertEquals(OtherSourceStatus.NoMatch, rows[1].status)
        assertTrue(rows[1].items.isEmpty())
    }

    @Test
    fun searchErrorCountsAsNoMatchAndIsLogged() = runTest {
        val vm = searchViewModel(
            true,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { error("search down") }),
        )
        awaitCondition { vm.searchDone() }

        assertEquals(OtherSourceStatus.NoMatch, vm.otherSources!!.single().status)
        // One for the failed load, one for the failed search
        awaitCondition { exceptionDatabase.exceptionDao().getExceptionCount().first() == 2 }
    }

    @Test
    fun retryFailureDoesNotSearchAgain() = runTest {
        val searches = AtomicInteger(0)
        val vm = searchViewModel(
            true,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { searches.incrementAndGet(); listOf("Example") }),
        )
        awaitCondition { vm.searchDone() }
        val before = searches.get()

        withContext(Dispatchers.Main) { vm.refresh() }
        awaitCondition { vm.failedLoads == 2 && !vm.isRefreshing }

        assertEquals(1, before)
        assertEquals(before, searches.get())
        assertTrue(vm.searchDone())
    }

    @Test
    fun promoteAfterTwoFailedRetries() = runTest {
        val vm = searchViewModel(false, failingSource())
        awaitCondition { vm.currentState is DetailState.Error }
        assertFalse(vm.promoteFindElsewhere)

        withContext(Dispatchers.Main) { vm.refresh() }
        awaitCondition { vm.failedLoads == 2 && !vm.isRefreshing }
        assertFalse(vm.promoteFindElsewhere)

        withContext(Dispatchers.Main) { vm.refresh() }
        awaitCondition { vm.failedLoads == 3 && !vm.isRefreshing }
        assertTrue(vm.promoteFindElsewhere)
    }

    @Test
    fun successfulRetryCancelsSearch() = runTest {
        val loads = AtomicInteger(0)
        val neverAnswers = CompletableDeferred<List<String>>()
        val vm = searchViewModel(
            true,
            failingSource { if (loads.incrementAndGet() == 1) throw IllegalStateException("down") else infoModel(it.url, chapters = 0) },
            FakeApiService(serviceName = "A", onSearch = { neverAnswers.await() }),
        )
        awaitCondition { vm.otherSources?.singleOrNull()?.status == OtherSourceStatus.Searching }

        withContext(Dispatchers.Main) { vm.refresh() }

        awaitCondition { vm.currentState is DetailState.Success }
        assertNull(vm.otherSources)
        assertEquals(1, vm.failedLoads)
    }

    @Test
    fun noOtherSourcesGivesEmptyList() = runTest {
        val vm = searchViewModel(true, failingSource())
        awaitCondition { vm.otherSources != null }

        assertEquals(emptyList(), vm.otherSources)
    }

    @Test
    fun blankTitleSkipsSearch() = runTest {
        val searches = AtomicInteger(0)
        val vm = searchViewModel(
            true,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { searches.incrementAndGet(); listOf("Example") }),
            details = details(source = "Failing").copy(title = " "),
        )
        awaitCondition { vm.currentState is DetailState.Error && vm.autoSearchOnError.value }

        assertNull(vm.otherSources)
        assertEquals(0, searches.get())
    }

    @Test
    fun togglingSettingOnErrorStartsAndClearsSearch() = runTest {
        val searches = AtomicInteger(0)
        val vm = searchViewModel(
            false,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { searches.incrementAndGet(); listOf("Example") }),
        )
        awaitCondition { vm.currentState is DetailState.Error }
        assertNull(vm.otherSources)

        withContext(Dispatchers.Main) { vm.setAutoSearchOnError(true) }
        awaitCondition { vm.searchDone() }
        assertEquals(1, searches.get())

        withContext(Dispatchers.Main) { vm.setAutoSearchOnError(false) }
        // Only the settings collector clears it, so this also waits for it to see "off"
        awaitCondition { vm.otherSources == null && !vm.autoSearchOnError.value }

        withContext(Dispatchers.Main) { vm.setAutoSearchOnError(true) }
        awaitCondition { vm.searchDone() }
        assertEquals(2, searches.get())
    }

    @Test
    fun searchingOnRequestLeavesTheSettingOff() = runTest {
        val searches = AtomicInteger(0)
        val settings = createTestNewSettingsHandling()
        val vm = searchViewModel(
            false,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { searches.incrementAndGet(); listOf("Example") }),
            settings = settings,
        )
        awaitCondition { vm.currentState is DetailState.Error }

        withContext(Dispatchers.Main) { vm.searchOtherSources() }

        awaitCondition { vm.searchDone() }
        assertEquals(1, searches.get())
        assertFalse(settings.detailsErrorAutoSearch.get())
    }

    @Test
    fun turningSettingOffElsewhereClearsSearch() = runTest {
        val settings = createTestNewSettingsHandling()
        val vm = searchViewModel(
            false,
            failingSource(),
            FakeApiService(serviceName = "A", onSearch = { listOf("Example") }),
            settings = settings,
        )
        awaitCondition { vm.currentState is DetailState.Error }

        // Written straight to the setting (as the Behavior page would), so only the collector sees it
        settings.detailsErrorAutoSearch.set(true)
        awaitCondition { vm.searchDone() }

        settings.detailsErrorAutoSearch.set(false)
        awaitCondition { vm.otherSources == null }
    }

    @Test
    fun `null details produces null itemModel and Loading never resolves`() = runTest {
        val vm = viewModel(details = null)

        assertEquals(null, vm.itemModel)
        assertEquals(DetailState.Loading, vm.currentState)
    }
}

// The JVM test runtime has no Compose graphics backend, so a real ImageBitmap can't be created here
private class FakeImageBitmap(
    override val width: Int,
    override val height: Int,
) : ImageBitmap {
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = false
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
    override fun prepareToDraw() = Unit
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit
}

private val FakeAiText.tldrCalls get() = inputsFor<AiFeature.Tldr>()
