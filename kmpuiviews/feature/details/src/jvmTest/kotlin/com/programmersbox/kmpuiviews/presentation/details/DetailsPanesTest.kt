package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.spatial.RegisteringSpatialLayout
import com.programmersbox.kmpuiviews.spatial.SpatialSlots
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalItemDao
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope
import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterRevealOrigins
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.emptyFlow
import org.koin.compose.KoinApplication
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.io.File
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val WINDOW = "window"
private const val END_PANEL = "end panel"
private const val CHAPTERS = 60

/** The name of the source, which only the header shows. */
private const val HEADER_TEXT = "FakeService Display"

@OptIn(
    ExperimentalTestApi::class, ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class,
    ExperimentalAnimationApi::class, ExperimentalFoundationApi::class,
)
class DetailsPanesTest {

    private val slots = SpatialSlots()
    private val nav = Proxy.newProxyInstance(
        NavigationActions::class.java.classLoader,
        arrayOf(NavigationActions::class.java),
    ) { proxy, method, args -> if (method.name == "equals") proxy === args[0] else null } as NavigationActions

    private lateinit var items: ItemDatabase
    private lateinit var lists: ListDatabase

    private var fullSpace by mutableStateOf(false)
    private var selected by mutableStateOf(emptySet<String>())
    private var opened by mutableStateOf<String?>(null)

    @BeforeTest
    fun setUp() {
        items = createTestItemDatabase()
        lists = Room.databaseBuilder<ListDatabase>(
            name = File.createTempFile("details-panes-lists", ".db").also { it.deleteOnExit() }.absolutePath
        ).setDriver(BundledSQLiteDriver()).build()
    }

    @AfterTest
    fun tearDown() {
        // KoinApplication reuses a running Koin, which would hand the next test this one's databases
        stopKoin()
        items.close()
        lists.close()
    }

    /** Draws the app window and the end panel next to each other, each with the locals it gets on a headset. */
    private fun ComposeUiTest.show() {
        val settings = createTestNewSettingsHandling()
        val koinModule = module {
            single<KmpGenericInfo> { FakeKmpGenericInfo() }
            single<InAppNotifier> { DefaultInAppNotifier() }
            single<NewSettingsHandling> { settings }
            single { ListRepository(lists.listDao(), SystemAlerter(), FakeAuthManager()) }
            single { NotificationRepository(items.itemDao()) }
        }
        setContent {
            Row {
                Box(Modifier.size(1000.dp, 700.dp).testTag(WINDOW)) {
                    val layout = remember { RegisteringSpatialLayout(slots) }
                    MaterialTheme {
                        KoinApplication(application = { modules(koinModule) }) {
                            CompositionLocalProvider(
                                LocalSpatialLayout provides layout.takeIf { fullSpace },
                                LocalSettingsHandling provides settings,
                                LocalNavHostPadding provides PaddingValues(),
                                LocalNavActions provides nav,
                                LocalItemDao provides items.itemDao(),
                            ) { Details() }
                        }
                    }
                }
                Box(Modifier.size(400.dp, 700.dp).testTag(END_PANEL)) {
                    slots.panels?.end?.let { CompositionLocalProvider(it.locals, it.content) }
                }
            }
        }
    }

    @Composable
    private fun Details() {
        DetailsViewLandscape(
            info = remember { FakeApiService().infoModel("Title", chapters = CHAPTERS) },
            ui = remember { DetailsUiState() },
            isSaved = false,
            shareChapter = false,
            chapters = emptyList(),
            isFavorite = false,
            description = "",
            onTranslateDescription = {},
            showDownloadButton = { false },
            canNotify = false,
            onPaletteSet = {},
            detailsActions = DetailsActions(
                onClick = { opened = it.name },
                onDownload = {},
                onDeleteDownload = {},
                shareChapter = {},
                markAsRead = { _, _ -> },
                favoriteAction = {},
                notifyChange = {},
                globalSearch = {},
                addToList = { false },
                addToSaved = {},
                removeFromSaved = {},
                rereadClick = {},
                selection = ChapterSelectionActions(
                    selectedUrls = selected,
                    onToggle = { selected = if (it in selected) selected - it else selected + it },
                    onClear = { selected = emptySet() },
                ),
            ),
            downloadStates = emptyMap(),
            translationStates = emptyMap(),
            canTranslate = false,
            tldr = TldrUi(
                available = false, state = AiTextState.Idle, translating = false, translated = false, onShow = {}, onHide = {},
            ),
            moods = MoodUi(
                visible = false,
                moods = emptyList(),
                customMoods = emptyList(),
                canSuggest = false,
                suggesting = false,
                onSuggest = {},
                onToggle = {},
                onRemove = {},
                onCreate = {},
                suggestFailed = emptyFlow(),
                sheetOpen = false,
                onOpenSheet = {},
                onCloseSheet = {},
            ),
        )
    }

    private fun ComposeUiTest.enterFullSpace() {
        fullSpace = true
        waitForIdle()
    }

    private fun chapter(number: Int) = "Chapter $number"

    private fun ComposeUiTest.textIn(place: String, text: String): SemanticsNodeInteraction =
        onNode(hasText(text) and hasAnyAncestor(hasTestTag(place)))

    @Test
    fun both_panes_share_the_window_without_a_layout() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        textIn(WINDOW, HEADER_TEXT).assertExists()
        textIn(WINDOW, chapter(CHAPTERS)).assertIsDisplayed()
        assertNull(slots.panels)
    }

    @Test
    fun chapters_move_to_the_end_panel_in_full_space() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        enterFullSpace()
        textIn(END_PANEL, chapter(CHAPTERS)).assertIsDisplayed()
        textIn(WINDOW, chapter(CHAPTERS)).assertDoesNotExist()
        textIn(WINDOW, HEADER_TEXT).assertExists()
        textIn(END_PANEL, HEADER_TEXT).assertDoesNotExist()
        assertNull(slots.panels?.start)
    }

    @Test
    fun the_window_is_420_by_700() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        enterFullSpace()
        assertEquals(DpSize(420.dp, 700.dp), slots.panels?.main)
        assertEquals(400.dp, slots.panels?.sideWidth)
    }

    @Test
    fun chapter_scroll_survives_a_space_change() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag(WINDOW))).performScrollToIndex(30)
        // The header is item 0 and the newest chapter is item 1
        val scrolledTo = chapter(CHAPTERS - 30)
        textIn(WINDOW, scrolledTo).assertIsDisplayed()

        enterFullSpace()
        textIn(END_PANEL, scrolledTo).assertIsDisplayed()

        fullSpace = false
        textIn(WINDOW, scrolledTo).assertIsDisplayed()
    }

    @Test
    fun selecting_in_the_panel_updates_the_window() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        enterFullSpace()
        textIn(END_PANEL, chapter(CHAPTERS)).performTouchInput { longClick() }
        textIn(END_PANEL, chapter(CHAPTERS - 1)).performClick()
        textIn(WINDOW, "2 selected").assertIsDisplayed()
        onNode(hasContentDescription("Mark read") and hasAnyAncestor(hasTestTag(END_PANEL))).assertIsDisplayed()

        onNode(hasContentDescription("Clear selection") and hasAnyAncestor(hasTestTag(WINDOW))).performClick()
        onNode(hasContentDescription("Mark read") and hasAnyAncestor(hasTestTag(END_PANEL))).assertDoesNotExist()
    }

    @Test
    fun a_chapter_opened_in_the_window_reveals_from_the_tap() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        textIn(WINDOW, chapter(CHAPTERS)).performTouchInput { click() }
        assertEquals(chapter(CHAPTERS), opened)
        assertEquals(true, ChapterRevealOrigins.take("Title/$CHAPTERS") != null)
    }

    /** The reader opens in the window, so a point in the panel means nothing there. */
    @Test
    fun a_chapter_opened_in_the_panel_does_not_reveal_from_the_tap() = runDesktopComposeUiTest(width = 1400, height = 700) {
        show()
        enterFullSpace()
        textIn(END_PANEL, chapter(CHAPTERS)).performTouchInput { click() }
        assertEquals(chapter(CHAPTERS), opened)
        assertNull(ChapterRevealOrigins.take("Title/$CHAPTERS"))
    }

    /** The panel turns in on its own, and the screen's navigation runs in the window's composition. */
    @Test
    fun chapters_only_follow_the_navigation_in_the_window() = runDesktopComposeUiTest(width = 1400, height = 700) {
        var hasNavigation: Boolean? = null
        setContent {
            AnimatedVisibility(true) {
                CompositionLocalProvider(
                    LocalNavigationAnimatedScope provides this,
                    LocalSpatialLayout provides remember { RegisteringSpatialLayout(slots) }.takeIf { fullSpace },
                ) {
                    DetailsPanes(header = {}, chapters = { hasNavigation = LocalNavigationAnimatedScope.current != null })
                }
            }
            slots.panels?.end?.let { CompositionLocalProvider(it.locals, it.content) }
        }
        assertEquals(true, hasNavigation)
        enterFullSpace()
        assertEquals(false, hasNavigation)
    }
}
