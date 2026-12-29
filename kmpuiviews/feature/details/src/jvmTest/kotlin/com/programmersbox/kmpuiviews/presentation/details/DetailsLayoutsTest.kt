package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.ViewModelStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.NotesDatabase
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggester
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.emptyFlow
import org.koin.compose.KoinApplication
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class DetailsLayoutsTest {

    private val viewModelStore = ViewModelStore()
    private lateinit var items: ItemDatabase
    private lateinit var lists: ListDatabase
    private lateinit var notes: NotesDatabase

    private var expanded by mutableStateOf(false)
    private var moodSheetOpen by mutableStateOf(false)

    @BeforeTest
    fun setUp() {
        items = createTestItemDatabase()
        lists = Room.databaseBuilder<ListDatabase>(name = tempDb("lists"))
            .setDriver(BundledSQLiteDriver())
            .build()
        notes = Room.databaseBuilder<NotesDatabase>(name = tempDb("notes"))
            .setDriver(BundledSQLiteDriver())
            .build()
    }

    @AfterTest
    fun tearDown() {
        // KoinApplication reuses a running Koin, which would hand the next test this one's databases
        stopKoin()
        viewModelStore.clearAndJoin()
        items.close()
        lists.close()
        notes.close()
    }

    private fun tempDb(name: String) =
        File.createTempFile("details-layouts-$name", ".db").also { it.deleteOnExit() }.absolutePath

    private fun moods() = MoodUi(
        visible = true,
        moods = emptyList(),
        customMoods = emptyList(),
        canSuggest = false,
        suggesting = false,
        onSuggest = {},
        onToggle = {},
        onRemove = {},
        onCreate = {},
        suggestFailed = emptyFlow(),
        sheetOpen = moodSheetOpen,
        onOpenSheet = { moodSheetOpen = true },
        onCloseSheet = { moodSheetOpen = false },
    )

    private fun ComposeUiTest.show() {
        val aiText = FakeAiText(engine = null)
        val analytics = FakeAnalytics()
        val moodRepository = MoodRepository(items.itemDao(), aiText, analytics)
        val listMoods = ListMoodRepository(items.itemDao(), lists.listDao(), aiText, moodRepository, analytics)
        val notesVm = DetailsNotesViewModel("url", "Title", notes.notesDao(), aiText, FakeAuthManager())
            .also { viewModelStore.put("notes", it) }
        val koinModule = module {
            single { ListRepository(lists.listDao(), SystemAlerter(), FakeAuthManager()) }
            single { listMoods }
            single { ListSuggester(moodRepository, listMoods, aiText) }
            single<InAppNotifier> { DefaultInAppNotifier() }
        }
        val info = FakeApiService().infoModel("url", chapters = 1)

        setContent {
            MaterialTheme {
                KoinApplication(application = { modules(koinModule) }) {
                    DetailsLayouts(expanded = expanded, info = info, moods = moods(), notesVm = notesVm) { ui ->
                        Column {
                            Text(if (expanded) "wide" else "narrow")
                            Text(if (ui.reverseChapters) "oldest first" else "newest first")
                            TextButton(onClick = { ui.showNote = true }) { Text("open note") }
                            TextButton(onClick = { ui.showLists = true }) { Text("open lists") }
                            TextButton(onClick = { ui.reverseChapters = true }) { Text("reverse") }
                        }
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.rotate(wide: Boolean) {
        expanded = wide
        waitForIdle()
        onNodeWithText(if (wide) "wide" else "narrow").assertExists()
    }

    @Test
    fun noteSheetKeepsTypedTextWhenTheLayoutSwaps() = runComposeUiTest {
        show()
        onNodeWithText("open note").performClick()
        onNode(hasSetTextAction()).performTextInput("half typed")

        rotate(wide = true)
        onNode(hasSetTextAction() and hasText("half typed")).assertIsDisplayed()

        rotate(wide = false)
        onNode(hasSetTextAction() and hasText("half typed")).assertIsDisplayed()
    }

    @Test
    fun listsSheetKeepsTypedNameWhenTheLayoutSwaps() = runComposeUiTest {
        show()
        onNodeWithText("open lists").performClick()
        onNodeWithText("New list").performClick()
        onNode(hasSetTextAction()).performTextInput("Weekend")

        rotate(wide = true)
        onNode(hasSetTextAction() and hasText("Weekend")).assertIsDisplayed()
    }

    @Test
    fun moodSheetKeepsTypedTextWhenTheLayoutSwaps() = runComposeUiTest {
        show()
        moodSheetOpen = true
        onNode(hasSetTextAction()).performTextInput("cozy night")

        rotate(wide = true)
        onNode(hasSetTextAction() and hasText("cozy night")).assertIsDisplayed()
    }

    @Test
    fun chapterOrderIsKeptWhenTheLayoutSwaps() = runComposeUiTest {
        show()
        onNodeWithText("reverse").performClick()

        rotate(wide = true)
        onNodeWithText("oldest first").assertExists()
    }
}
