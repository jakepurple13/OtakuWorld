package com.programmersbox.kmpuiviews.presentation.notifications

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.domain.NotificationScreenInterface
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.FakeUpdateCheckReportStore
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.ResourceItem
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The AI card comes after the rows. It must be seen on a list that is longer than the screen. */
@OptIn(ExperimentalTestApi::class, InternalResourceApi::class)
class NotificationScreenTest {
    private val viewModelStore = ViewModelStore()
    private val database = createTestItemDatabase()
    private val now = System.currentTimeMillis()

    /** Nothing is ready until a test says so. */
    private val ai = FakeAiText(engine = null)
    private val paused = "AI is paused because a model closed the app."
    private var open by mutableStateOf(true)
    private lateinit var vm: NotificationScreenViewModel

    /** Does nothing, except compare by identity, which recomposition asks of remembered objects. */
    private inline fun <reified T> proxy() = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
        if (method.name == "equals") self === args[0] else null
    } as T

    private val koinModule = module {
        single<ItemDao> { database.itemDao() }
        single { NotificationRepository(get()) }
        single<InAppNotifier> { proxy() }
        single { DateTimeFormatHandler() }
        single { ChangingSettingsRepository() }
        single { JvmAppLogo(DrawableResource("drawable:test_logo", setOf(ResourceItem(emptySet(), "test_logo.xml", -1, -1)))) }
        single<NotificationScreenInterface> {
            object : NotificationScreenInterface {
                override suspend fun notifyItem(notificationItem: NotificationItem) = Unit
                override fun scheduleNotification(item: NotificationItem, time: Long) = Unit
            }
        }
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        database.close()
    }

    /** Opens the screen with 30 rows, "Row 1" on top, and waits for them. */
    private fun screen(
        width: Int = 412,
        height: Int = 800,
        features: PlatformFeatures = EveryPlatformFeature,
        check: ComposeUiTest.() -> Unit,
    ) {
        runBlocking {
            (1..30).forEach {
                database.itemDao().insertNotification(
                    NotificationItem(
                        id = it,
                        url = "https://example.com/$it",
                        summaryText = "",
                        notiTitle = "Row $it",
                        imageUrl = null,
                        source = if (it % 2 == 0) "Even" else "Odd",
                        contentTitle = "Row $it",
                        createdAt = now - it,
                    )
                )
            }
        }
        val report = UpdateCheckReport(
            startedAt = now - 1_000,
            finishedAt = now,
            favoriteCount = 30,
            checkedCount = 30,
            updatedCount = 30,
            sourceFailures = emptyList(),
            itemFailures = emptyList(),
        )
        runDesktopComposeUiTest(width, height) {
            vm = runOnUiThread {
                NotificationScreenViewModel(
                    db = database.itemDao(),
                    notificationRepository = NotificationRepository(database.itemDao()),
                    aiText = ai,
                    reportStore = FakeUpdateCheckReportStore(report),
                    summaryCache = UpdateSummaryCache(),
                    genericInfo = FakeKmpGenericInfo(),
                )
            }
            viewModelStore.put("vm", vm)
            setContent {
                KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
                    CompositionLocalProvider(
                        LocalNavHostPadding provides PaddingValues(0.dp),
                        LocalNavActions provides proxy<NavigationActions>(),
                        LocalSourcesRepository provides SourceRepository(),
                    ) {
                        MaterialTheme {
                            val saved = rememberSaveableStateHolder()
                            if (open) saved.SaveableStateProvider("screen") { NotificationScreen(vm = vm, features = features) }
                        }
                    }
                }
            }
            waitFor("Row 1")
            check()
        }
    }

    private fun ComposeUiTest.waitFor(text: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeUiTest.topOf(text: String) = onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun ComposeUiTest.scrollBy(pixels: Float) {
        onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Row 2")))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
        waitForIdle()
    }

    /** Waits for the view model, so it also ends when the card is out of sight. */
    private fun ComposeUiTest.waitForCard() {
        waitUntil(timeoutMillis = 5_000) { vm.updateSummary.value != null || vm.aiPaused.value }
        waitForIdle()
    }

    @Test
    fun `the summary shows on a list that is at the top`() = screen {
        ai.engine = FakeAiText.ENGINE
        waitForCard()
        waitFor("out")
        onNodeWithText("out").assertIsDisplayed()
        onNodeWithText("Row 1").assertIsDisplayed()
    }

    @Test
    fun `the summary shows in landscape`() = screen(width = 900, height = 400) {
        ai.engine = FakeAiText.ENGINE
        waitForCard()
        waitFor("out")
        onNodeWithText("out").assertIsDisplayed()
    }

    @Test
    fun `a list that was scrolled a little doesn't move`() = screen {
        scrollBy(20f)
        val before = topOf("Row 2")
        ai.engine = FakeAiText.ENGINE
        waitForCard()
        assertEquals(before, topOf("Row 2"))
        assertFalse(onNodeWithText("out").isDisplayed())
    }

    @Test
    fun `the paused line shows and turns into the growing summary`() {
        val more = CompletableDeferred<Unit>()
        ai.output = { _, _ ->
            flow {
                emit("First words")
                more.await()
                emit("\nand\nmany\nmore\nlines")
            }
        }
        ai.waitsForTap = true
        screen {
            ai.engine = FakeAiText.ENGINE
            waitForCard()
            waitFor(paused)
            onNodeWithText(paused).assertIsDisplayed()

            // The border and the star move until the text is there, so nothing may wait for idle
            mainClock.autoAdvance = false
            onNodeWithText("Turn on again").performClick()
            fun advanceUntilShown(text: String) = waitUntil(timeoutMillis = 5_000) {
                mainClock.advanceTimeBy(100)
                onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            advanceUntilShown("First words")
            mainClock.advanceTimeBy(2_000)
            onNodeWithText("First words", substring = true).assertIsDisplayed()
            val top = topOf("FROM THE LAST UPDATE CHECK")

            more.complete(Unit)
            advanceUntilShown("lines")
            mainClock.advanceTimeBy(2_000)
            assertEquals(top, topOf("FROM THE LAST UPDATE CHECK"))
        }
    }

    @Test
    fun `the summary shows after going back to all rows`() = screen {
        runOnIdle { vm.updateFilter(NotificationFilter.Source("Even")) }
        waitForIdle()
        ai.engine = FakeAiText.ENGINE
        waitForCard()
        runOnIdle { vm.updateFilter(NotificationFilter.All) }
        waitFor("out")
        onNodeWithText("out").assertIsDisplayed()
    }

    @Test
    fun `opening the screen again keeps the place`() = screen {
        ai.engine = FakeAiText.ENGINE
        waitForCard()
        waitFor("out")
        fun reopen() {
            open = false
            waitForIdle()
            open = true
            waitFor("Row 2")
        }
        reopen()
        onNodeWithText("out").assertIsDisplayed()

        scrollBy(250f)
        val before = topOf("Row 2")
        reopen()
        assertEquals(before, topOf("Row 2"))
    }

    private fun ComposeUiTest.select(row: String) {
        onNodeWithText(row).performTouchInput { longClick() }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription("Delete").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `without notifications a selection can only be deleted`() = screen(features = NoPlatformFeature) {
        select("Row 1")
        onNodeWithContentDescription("Notify").assertDoesNotExist()
        onNodeWithContentDescription("Notify At…").assertDoesNotExist()
    }

    @Test
    fun `with notifications a selection can be sent or scheduled`() = screen {
        select("Row 1")
        onNodeWithContentDescription("Notify").assertExists()
        onNodeWithContentDescription("Notify At…").assertExists()
    }

    private fun ComposeUiTest.swipeToRemind() {
        onNodeWithText("Row 1").performTouchInput { swipeRight(startX = left, endX = left + 350f) }
        waitForIdle()
    }

    @Test
    fun `swiping to be reminded needs notifications`() {
        screen(features = NoPlatformFeature) {
            swipeToRemind()
            onNodeWithText("Select Date to be Notified At").assertDoesNotExist()
        }
    }

    @Test
    fun `swiping to be reminded asks for a date`() = screen {
        swipeToRemind()
        waitFor("Select Date to be Notified At")
    }

    private fun ComposeUiTest.showDeck(features: PlatformFeatures) = setContent {
        KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
            CompositionLocalProvider(LocalSourcesRepository provides SourceRepository()) {
                MaterialTheme {
                    CatchUpDeck(
                        remaining = listOf(
                            NotificationItem(
                                id = 1, url = "https://example.com/1", summaryText = "", notiTitle = "Row 1", imageUrl = null, source = "Odd", contentTitle = "Row 1",
                            )
                        ),
                        index = 0,
                        total = 1,
                        title = "Catch up",
                        notificationScreenInterface = proxy(),
                        swipeDeletes = false,
                        onSwipeDeletesChange = {},
                        confirmDeletes = true,
                        onStopConfirmingDeletes = {},
                        onClose = {},
                        onSkip = {},
                        onDelete = {},
                        onRead = {},
                        onReminded = {},
                        features = features,
                    )
                }
            }
        }
    }

    @Test
    fun `the catch up deck reminds only with notifications`() {
        listOf(NoPlatformFeature to 0, EveryPlatformFeature to 1).forEach { (features, count) ->
            runDesktopComposeUiTest(412, 800) {
                showDeck(features)
                onNodeWithContentDescription("Read").assertExists()
                assertEquals(count, onAllNodesWithContentDescription("Remind").fetchSemanticsNodes().size)
            }
        }
    }
}
