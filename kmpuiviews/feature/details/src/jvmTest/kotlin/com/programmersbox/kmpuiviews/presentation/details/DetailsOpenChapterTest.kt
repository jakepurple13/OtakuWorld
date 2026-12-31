package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.favoritesdatabase.BlurHashDatabase
import com.programmersbox.favoritesdatabase.BookmarkDatabase
import com.programmersbox.favoritesdatabase.ExceptionDatabase
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.CHAPTER_TRANSLATE_BADGE_TAG
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeCrashReporter
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.FakeTranslationHandler
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestHeatMapDatabase
import com.programmersbox.kmpuiviews.testing.createTestHistoryDatabase
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.testing.createTestNotesDatabase
import com.programmersbox.kmpuiviews.utils.Cached
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.LocalHistoryDao
import com.programmersbox.kmpuiviews.utils.LocalItemDao
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.notify.DesktopNotificationType
import com.programmersbox.sharedcomponents.notify.DesktopNotifier
import com.programmersbox.sharedcomponents.qrcode.QrCodeRepository
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.NoOpAnalytics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The whole Details screen: tapping a chapter puts the title in History only where the app can open it, and
 * translation badges show for an app that shows translation status.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
class DetailsOpenChapterTest {
    private val viewModelStore = ViewModelStore()
    private val itemDatabase = createTestItemDatabase()
    private val historyDatabase = createTestHistoryDatabase()
    private val heatMapDatabase = createTestHeatMapDatabase()
    private val notesDatabase = createTestNotesDatabase()
    private val listDatabase = Room.databaseBuilder<ListDatabase>(file("list")).setDriver(BundledSQLiteDriver()).build()
    private val bookmarkDatabase = Room.databaseBuilder<BookmarkDatabase>(file("bookmark")).setDriver(BundledSQLiteDriver()).build()
    private val blurHashDatabase = Room.databaseBuilder<BlurHashDatabase>(file("blur")).setDriver(BundledSQLiteDriver()).build()
    private val exceptionDatabase = Room.databaseBuilder<ExceptionDatabase>(file("exception")).setDriver(BundledSQLiteDriver()).build()

    private fun file(name: String) = File.createTempFile("details-open-$name", ".db").also { it.deleteOnExit() }.absolutePath

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        runBlocking { Cached.cache.remove(URL) }
        listOf(itemDatabase, historyDatabase, heatMapDatabase, notesDatabase, listDatabase, bookmarkDatabase, blurHashDatabase, exceptionDatabase)
            .forEach { it.close() }
    }

    /** Taps the first chapter and returns the titles in History once the tap was handled. */
    private fun historyAfterTap(canOpen: Boolean): List<String> {
        val clicked = CompletableDeferred<Unit>()
        val genericInfo = object : KmpGenericInfo by FakeKmpGenericInfo() {
            override val opensChapters = canOpen

            override suspend fun chapterOnClick(
                model: KmpChapterModel,
                allChapters: List<KmpChapterModel>,
                infoModel: KmpInfoModel,
                navController: NavigationActions,
                seedColor: Int?,
            ) {
                clicked.complete(Unit)
            }
        }
        onDetails(genericInfo) {
            onAllNodesWithTag("chapter_row").onFirst().performClick()
            waitUntil(timeoutMillis = 10_000) { clicked.isCompleted }
            if (canOpen) waitUntil(timeoutMillis = 10_000) { history().isNotEmpty() }
            waitForIdle()
        }
        return history()
    }

    /** Draws Details for [genericInfo] at [width] and runs [block] once the chapters are listed. */
    private fun onDetails(genericInfo: KmpGenericInfo, width: Dp = 400.dp, block: ComposeUiTest.() -> Unit) {
        val sources = SourceRepository().apply { setSources(listOf(ExampleService.getSourceInformation())) }
        val favorites = FavoritesRepository(itemDatabase.itemDao(), SystemAlerter(), FakeAuthManager(), sources)
        val settings = createTestNewSettingsHandling()
        val aiText = FakeAiText()
        val viewModel = DetailsViewModel(
            details = Screen.DetailsScreen.Details(
                title = "Example", description = "", url = URL, imageUrl = "", source = "ExampleService",
            ),
            genericInfo = genericInfo,
            blurHashDao = blurHashDatabase.blurDao(),
            sourceRepository = sources,
            favoritesRepository = favorites,
            translationHandler = FakeTranslationHandler(),
            exceptionDao = exceptionDatabase.exceptionDao(),
            imageModifier = ImageModifier(),
            bookmarkRepository = BookmarkRepository(bookmarkDatabase.bookmarkDao(), FakeAuthManager()),
            sharedCoverBitmaps = SharedCoverBitmaps(),
            aiText = aiText,
            tldrCache = TldrCache(),
            moodRepository = MoodRepository(itemDatabase.itemDao(), aiText),
            crashReporter = FakeCrashReporter(),
            settings = settings,
        )
        val notes = DetailsNotesViewModel(URL, "Example", notesDatabase.notesDao(), aiText, FakeAuthManager())
        viewModelStore.put("details", viewModel)
        viewModelStore.put("notes", notes)
        val koinModule = module {
            single<KmpGenericInfo> { genericInfo }
            single<ItemDao> { itemDatabase.itemDao() }
            single<HeatMapDao> { heatMapDatabase.heatMapDao() }
            single<Analytics> { NoOpAnalytics }
            single<InAppNotifier> { DefaultInAppNotifier() }
            single { settings }
            single { favorites }
            single { createTestDataStoreHandling() }
            single { ListRepository(listDatabase.listDao(), SystemAlerter(), FakeAuthManager()) }
            single { NotificationRepository(itemDatabase.itemDao()) }
            // Only sharing uses it.
            single { QrCodeRepository(AppDirs { appName = "DetailsOpenChapterTest"; appAuthor = "test" }, NoOpDesktopNotifier) }
            factory { notes }
        }
        runComposeUiTest {
            setContent {
                KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
                    CompositionLocalProvider(
                        LocalNavActions provides Navigation3Actions(),
                        LocalItemDao provides itemDatabase.itemDao(),
                        LocalHistoryDao provides historyDatabase.historyDao(),
                        LocalSettingsHandling provides settings,
                        LocalNavHostPadding provides PaddingValues(0.dp),
                    ) {
                        MaterialTheme {
                            DetailsScreen(
                                windowSize = WindowSizeClass.calculateFromSize(DpSize(width, 900.dp)),
                                details = viewModel,
                            )
                        }
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("chapter_row").fetchSemanticsNodes().isNotEmpty() }
            block()
        }
    }

    private fun history() = runBlocking { historyDatabase.historyDao().getAllRecentlyViewedSync().map { it.title } }

    @Test
    fun `a chapter the app opens puts the title in History`() = assertEquals(listOf("Example"), historyAfterTap(canOpen = true))

    @Test
    fun `a chapter the app can't open leaves History alone`() = assertEquals(emptyList(), historyAfterTap(canOpen = false))

    /** Phone and wide layouts both get the flag, and the states arrive. */
    private fun assertStatusWithoutTranslate(width: Dp) {
        val genericInfo = object : KmpGenericInfo by FakeKmpGenericInfo() {
            override val showsChapterTranslationStatus = flowOf(true)

            override fun observeChapterTranslationStates(chapters: List<KmpChapterModel>, mangaTitle: String) =
                flowOf(chapters.associate { it.url to ChapterTranslationUiState.Translated("en") })
        }
        onDetails(genericInfo, width) {
            waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    @Test
    fun `an app that only shows status gets badges on a phone`() = assertStatusWithoutTranslate(400.dp)

    @Test
    fun `an app that only shows status gets badges on a wide window`() = assertStatusWithoutTranslate(1200.dp)

    @Test
    fun `an app that offers Translate gets badges without asking for status`() {
        // A subclass, not `by` delegation: delegation would skip the default of showsChapterTranslationStatus.
        val genericInfo = object : FakeKmpGenericInfo() {
            override val supportsChapterTranslation = flowOf(true)

            override fun observeChapterTranslationStates(chapters: List<KmpChapterModel>, mangaTitle: String) =
                flowOf(chapters.associate { it.url to ChapterTranslationUiState.Translated("en") })
        }
        onDetails(genericInfo) {
            waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private object NoOpDesktopNotifier : DesktopNotifier {
        override fun notify(title: String, message: String, type: DesktopNotificationType) = Unit
    }

    private companion object {
        const val URL = "https://example.com/"
    }
}
