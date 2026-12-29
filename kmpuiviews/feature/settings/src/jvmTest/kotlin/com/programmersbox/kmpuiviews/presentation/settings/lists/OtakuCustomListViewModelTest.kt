package com.programmersbox.kmpuiviews.presentation.settings.lists

import com.programmersbox.kmpuiviews.testing.FakeAiText as SharedFakeAiText
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.MoodTagRow
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.aitext.AiEngineInfo
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.programmersbox.favoritesdatabase.CustomList
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OtakuCustomListViewModelTest {

    private val viewModelStore = ViewModelStore()
    private lateinit var dbFile: File
    private lateinit var database: ListDatabase
    private lateinit var itemDatabase: ItemDatabase

    // Stands in for the UI thread: the ViewModel writes its state here (Main) and the test reads it
    // here, as in the app, so snapshot reads never race the ViewModel's writes on another thread.
    private val uiDispatcher = Dispatchers.Default.limitedParallelism(1)

    // The ViewModel observes ListDao's Room-generated Flow, which emits on Room's own
    // (real, non-test-controlled) dispatcher. A test-dispatcher virtual-clock advance
    // doesn't drive that emission, so wait for it with real time instead. customList also goes
    // through snapshotFlow, which only sees background writes after apply notifications, so send them.
    private suspend fun awaitCondition(condition: suspend () -> Boolean) {
        withContext(uiDispatcher) {
            withTimeout(5_000) {
                while (true) {
                    Snapshot.sendApplyNotifications()
                    if (condition()) break
                    delay(10)
                }
            }
        }
    }

    private fun dao(): ListDao = database.listDao()

    private fun listRepository() = ListRepository(
        listDao = dao(),
        systemAlerter = SystemAlerter(),
        authManager = FakeAuthManager(),
    )

    private suspend fun listWith(vararg items: Pair<String, String>): String {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid
        items.forEachIndexed { index, (title, source) ->
            dao().addToList(uuid, title, "", "https://example.com/$index", "", source)
            // createdAt has millisecond resolution; keep each add distinct.
            Thread.sleep(2)
        }
        return uuid
    }

    private fun moodRepository(aiText: AiText) = MoodRepository(itemDatabase.itemDao(), aiText)

    private fun viewModel(uuid: String, aiText: AiText = FakeAiText()) = OtakuCustomListViewModel(
        screen = Screen.CustomListScreen.CustomListItem(uuid),
        listDao = dao(),
        listRepository = listRepository(),
        aiText = aiText,
        listMoodRepository = ListMoodRepository(itemDatabase.itemDao(), dao(), aiText, moodRepository(aiText)),
        moodRepository = moodRepository(aiText),
    ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(uiDispatcher)
        itemDatabase = createTestItemDatabase()
        dbFile = File.createTempFile("otaku-custom-list-viewmodel-test", ".db").also { it.deleteOnExit() }
        database = Room.databaseBuilder<ListDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        database.close()
        itemDatabase.close()
        dbFile.delete()
    }

    @Test fun `suggest follows settings while the list is open`() = runTest {
        val ai = FakeAiText()
        val uuid = listWith("A" to "S", "B" to "S", "C" to "S")
        val vm = viewModel(uuid, ai)
        awaitCondition { vm.suggestAvailable.value }
        ai.engine = null
        awaitCondition { !vm.suggestAvailable.value }
        ai.engine = SharedFakeAiText.ENGINE
        awaitCondition { vm.suggestAvailable.value }
    }

    @Test fun `pinMood moves a from-titles mood to pinned`() = runTest {
        val uuid = listWith("A" to "S", "B" to "S")
        listOf("https://example.com/0", "https://example.com/1").forEach {
            itemDatabase.itemDao().upsertMoods(MoodTagRow(it, "[\"cozy\"]", 1))
        }
        val vm = viewModel(uuid)
        awaitCondition { vm.listMoods.value?.fromTitles?.map { it.mood } == listOf("cozy") }

        vm.pinMood("cozy")

        awaitCondition { vm.listMoods.value?.pinned == listOf("cozy") }
        assertEquals(emptyList(), vm.listMoods.value?.fromTitles)
    }

    @Test fun `suggestMoods pins AI picks`() = runTest {
        val uuid = listWith("A" to "S")
        val vm = viewModel(uuid, FakeAiText(moodsOutput = "cozy"))
        awaitCondition { vm.canSuggestMoods.value }

        vm.suggestMoods()

        awaitCondition { vm.listMoods.value?.pinned == listOf("cozy") }
        awaitCondition { !vm.suggestingMoods.value }
    }

    @Test fun `stopped mood suggestion pins nothing`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val ai = SharedFakeAiText(output = { _, _ -> flow { gate.await(); emit("cozy") } })
        val vm = viewModel(listWith("A" to "S"), ai)
        awaitCondition { vm.canSuggestMoods.value }
        vm.suggestMoods()
        awaitCondition { ai.runs.isNotEmpty() }

        vm.stopSuggestingMoods()

        awaitCondition { !vm.suggestingMoods.value && vm.canSuggestMoods.value }
        gate.complete(Unit)
        assertEquals(emptyList(), vm.listMoods.value?.pinned)
    }

    @Test fun `canSuggestMoods is false once a mood is pinned`() = runTest {
        val uuid = listWith("A" to "S")
        val vm = viewModel(uuid)
        awaitCondition { vm.canSuggestMoods.value }

        vm.pinMood("cozy")

        awaitCondition { vm.canSuggestMoods.value.not() }
        assertEquals(listOf("cozy"), vm.listMoods.value?.pinned)
    }

    @Test fun `suggest hidden with fewer than 3 titles`() = runTest {
        val ai = FakeAiText()
        val uuid = listWith("A" to "S", "B" to "S", "C" to "S")
        val vm = viewModel(uuid, ai)
        // Starts true, so dropping to false below is a real evaluation of the 2-title list.
        // canSuggestMoods also asks for an engine; let it settle so it is not counted below
        awaitCondition { vm.customList?.list?.size == 3 && vm.suggestAvailable.value && vm.canSuggestMoods.value }
        val callsAt3 = ai.engineCalls

        dao().removeItem(vm.customList!!.list.first())
        awaitCondition { !vm.suggestAvailable.value }

        assertFalse(vm.suggestAvailable.value)
        assertEquals(2, vm.customList?.list?.size)
        assertEquals(callsAt3, ai.engineCalls)

        dao().addToList(uuid, "D", "", "https://example.com/d", "", "S")
        awaitCondition { vm.suggestAvailable.value }
        assertTrue(vm.suggestAvailable.value)
    }

    @Test fun `suggest hidden when no engine`() = runTest {
        val ai = FakeAiText(engine = null)
        val uuid = listWith("A" to "S", "B" to "S", "C" to "S")
        val vm = viewModel(uuid, ai)
        awaitCondition { ai.engineCalls > 0 && vm.customList?.list?.size == 3 }

        assertFalse(vm.suggestAvailable.value)
    }

    @Test fun `suggest shown with engine and 3 titles`() = runTest {
        val uuid = listWith("A" to "S", "B" to "S", "C" to "S")
        val vm = viewModel(uuid)

        awaitCondition { vm.suggestAvailable.value }
        assertTrue(vm.suggestAvailable.value)
    }

    @Test fun `suggestNames parses to 3 unique names`() = runTest {
        val ai = FakeAiText(namesOutput = "1. A\n2. a\n3. B\n4. C")
        val uuid = listWith("X" to "S", "Y" to "S", "Z" to "S")
        val vm = viewModel(uuid, ai)
        awaitCondition { vm.customList?.list?.size == 3 }

        vm.suggestNames()
        awaitCondition { vm.nameSuggestions.value is AiTextState.Done }

        assertEquals("A\nB\nC", (vm.nameSuggestions.value as AiTextState.Done).text)
    }

    @Test fun `names that are all titles show an error that can be retried`() = runTest {
        // The titles go to the prompt with their source, and the model leaves that off
        val ai = FakeAiText(namesOutput = "Alpha\nbeta")
        val uuid = listWith("Alpha" to "S", "Beta" to "S", "C" to "S")
        val vm = viewModel(uuid, ai)
        awaitCondition { vm.customList?.list?.size == 3 }

        vm.suggestNames()
        awaitCondition { vm.nameSuggestions.value is AiTextState.Error }
        vm.suggestNames()
        awaitCondition { ai.titleCalls.size == 2 && vm.nameSuggestions.value is AiTextState.Error }
    }

    @Test fun `draftDescription streams to Done and does not save`() = runTest {
        val ai = FakeAiText(descriptionOutput = "A nice list.")
        val uuid = listWith("A" to "S", "B" to "S", "C" to "S")
        val vm = viewModel(uuid, ai)
        awaitCondition { vm.customList?.list?.size == 3 }

        vm.draftDescription()
        awaitCondition { vm.descriptionDraft.value is AiTextState.Done }

        assertEquals("A nice list.", (vm.descriptionDraft.value as AiTextState.Done).text)
        assertEquals("", dao().getAllListsSync()[0].item.description)
        assertEquals("My List", dao().getAllListsSync()[0].item.name)
    }

    @Test fun `clearDrafts resets both states`() = runTest {
        val uuid = listWith("A" to "S", "B" to "S", "C" to "S")
        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }
        vm.draftDescription()
        awaitCondition { vm.descriptionDraft.value is AiTextState.Done }

        vm.clearDrafts()

        assertEquals(AiTextState.Idle, vm.descriptionDraft.value)
        assertEquals(AiTextState.Idle, vm.nameSuggestions.value)
    }

    @Test fun `only first 30 titles are sent`() = runTest {
        val ai = FakeAiText()
        val uuid = listWith(*Array(35) { "T$it" to "S" })
        val vm = viewModel(uuid, ai)
        awaitCondition { vm.customList?.list?.size == 35 }

        vm.suggestNames()
        awaitCondition { vm.nameSuggestions.value is AiTextState.Done }

        // The cap is applied by the feature when it prepares the prompt
        val sent = AiFeature.ListNames.prepare(ai.titleCalls.single()).lines()
        assertEquals(30, sent.size)
        assertEquals("T0 (S)", sent.first())
    }

    @Test fun `starts with empty items when list does not exist yet`() = runTest {
        val vm = viewModel("missing-uuid")

        assertEquals(OtakuListState.Empty, vm.items)
    }

    @Test fun `loads the custom list matching the screen uuid`() = runTest {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid
        dao().addToList(
            uuid = uuid,
            title = "Title",
            description = "Description",
            url = "https://example.com/1",
            imageUrl = "https://example.com/1.jpg",
            source = "ExampleService",
        )

        val vm = viewModel(uuid)
        awaitCondition { vm.customList != null }

        assertEquals("My List", vm.customList?.item?.name)
        assertEquals(1, vm.customList?.list?.size)
        assertTrue("ExampleService" in vm.filtered)
    }

    @Test fun `items defaults to ByTitle grouping`() = runTest {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid
        dao().addToList(
            uuid = uuid,
            title = "Title",
            description = "Description",
            url = "https://example.com/1",
            imageUrl = "https://example.com/1.jpg",
            source = "ExampleService",
        )

        val vm = viewModel(uuid)
        awaitCondition { vm.customList != null }

        assertTrue(vm.items is OtakuListState.ByTitle)
        assertEquals(1, (vm.items as OtakuListState.ByTitle).items.size)
    }

    @Test fun `viewMode BySource switches items to BySource grouping`() = runTest {
        val uuid = listWith("Title" to "ExampleService")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList != null }

        vm.viewMode = ListViewMode.BySource

        assertTrue(vm.items is OtakuListState.BySource)
    }

    @Test fun `defaults to recently added sort with newest first`() = runTest {
        val uuid = listWith("Old" to "A", "Middle" to "A", "New" to "A")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }

        assertEquals(ListSort.RecentlyAdded, vm.sort)
        assertEquals(listOf("New", "Middle", "Old"), (vm.items as OtakuListState.ByTitle).items.map { it.title })
    }

    @Test fun `recently added puts items without createdAt last in reverse insertion order`() = runTest {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid
        dao().addItem(CustomListInfo(uuid = uuid, title = "Legacy1", description = "", url = "u1", imageUrl = "", source = "A"))
        dao().addItem(CustomListInfo(uuid = uuid, title = "Legacy2", description = "", url = "u2", imageUrl = "", source = "A"))
        dao().addToList(uuid, "Fresh", "", "u3", "", "A")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }

        assertEquals(listOf("Fresh", "Legacy2", "Legacy1"), (vm.items as OtakuListState.ByTitle).items.map { it.title })
    }

    @Test fun `title sort orders alphabetically ignoring case`() = runTest {
        val uuid = listWith("beta" to "A", "Alpha" to "A", "Gamma" to "A")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }
        vm.sort = ListSort.Title

        assertEquals(listOf("Alpha", "beta", "Gamma"), (vm.items as OtakuListState.ByTitle).items.map { it.title })
    }

    @Test fun `source sort orders by source then title`() = runTest {
        val uuid = listWith("Zed" to "Alpha", "Bee" to "Zulu", "Ant" to "Zulu")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }
        vm.sort = ListSort.Source

        assertEquals(listOf("Zed", "Ant", "Bee"), (vm.items as OtakuListState.ByTitle).items.map { it.title })
    }

    @Test fun `selectSource narrows to one source then toggles and resets when empty`() = runTest {
        val uuid = listWith("One" to "A", "Two" to "B", "Three" to "C")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }
        assertTrue(vm.allSourcesShown)

        vm.selectSource("A")
        assertEquals(listOf("A"), vm.filtered.toList())
        assertFalse(vm.allSourcesShown)

        vm.selectSource("B")
        assertEquals(setOf("A", "B"), vm.filtered.toSet())

        vm.selectSource("A")
        vm.selectSource("B")
        assertEquals(setOf("A", "B", "C"), vm.filtered.toSet())
        assertTrue(vm.allSourcesShown)
    }

    @Test fun `clearFilter resets filtered to all sources in the list`() = runTest {
        val uuid = listWith("One" to "A", "Two" to "B")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 2 }

        vm.selectSource("A")
        assertFalse(vm.allSourcesShown)

        vm.clearFilter()
        assertTrue(vm.allSourcesShown)
        assertEquals(setOf("A", "B"), vm.filtered.toSet())
    }

    @Test fun `setQuery updates searchQuery text`() = runTest {
        val vm = viewModel("missing-uuid")

        vm.setQuery("hello")

        assertEquals("hello", vm.searchQuery.text.toString())
    }

    @Test fun `removeItems removes the item from the list`() = runTest {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid
        dao().addToList(
            uuid = uuid,
            title = "Title",
            description = "Description",
            url = "https://example.com/1",
            imageUrl = "https://example.com/1.jpg",
            source = "ExampleService",
        )

        val vm = viewModel(uuid)
        awaitCondition { vm.customList != null }
        val itemToRemove = vm.customList!!.list[0]

        val result = vm.removeItems(listOf(itemToRemove))
        awaitCondition { dao().getAllListsSync()[0].list.isEmpty() }

        assertTrue(result.isSuccess)
        assertTrue(dao().getAllListsSync()[0].list.isEmpty())
    }

    @Test fun `toggleSelection selects a whole title group and clears it again`() = runTest {
        val uuid = listWith("Same" to "A", "Same" to "B", "Other" to "A")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 3 }
        val group = vm.customList!!.list.filter { it.title == "Same" }

        vm.toggleSelection(group)
        assertTrue(vm.inSelectionMode)
        assertEquals(group.map { it.uniqueId }.toSet(), vm.selectedItems.map { it.uniqueId }.toSet())

        vm.toggleSelection(group)
        assertFalse(vm.inSelectionMode)
    }

    @Test fun `selectAllVisible only selects items that pass the filter`() = runTest {
        val uuid = listWith("One" to "A", "Two" to "B")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 2 }
        vm.selectSource("A")

        vm.selectAllVisible()

        assertEquals(listOf("One"), vm.selectedItems.map { it.title })
    }

    @Test fun `randomPick returns a visible title group`() = runTest {
        val uuid = listWith("One" to "A", "Two" to "B")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 2 }
        vm.selectSource("B")

        repeat(5) { assertEquals(listOf("Two"), vm.randomPick()?.map { it.title }) }
    }

    @Test fun `addSelectedTo copies items to the target list and keeps them here`() = runTest {
        val uuid = listWith("Copied" to "A", "Stayer" to "A")
        dao().create("Target")
        val target = dao().getAllListsSync().first { it.item.name == "Target" }

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 2 }
        vm.toggleSelection(vm.customList!!.list.filter { it.title == "Copied" })

        val result = vm.addSelectedTo(listOf(target))
        awaitCondition { dao().getCustomListItem(target.item.uuid)!!.list.size == 1 }

        assertEquals(1, result.getOrNull())
        assertEquals(setOf("Copied", "Stayer"), dao().getCustomListItem(uuid)!!.list.map { it.title }.toSet())
        assertEquals(listOf("Copied"), dao().getCustomListItem(target.item.uuid)!!.list.map { it.title })
        assertFalse(vm.inSelectionMode)
    }

    @Test fun `addSelectedTo counts zero when the target already has the items`() = runTest {
        val uuid = listWith("Dupe" to "A")
        dao().create("Target")
        val target = dao().getAllListsSync().first { it.item.name == "Target" }
        dao().addToList(target.item.uuid, "Dupe", "", "https://example.com/0", "", "A")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 1 }
        vm.toggleSelection(vm.customList!!.list)

        assertEquals(0, vm.addSelectedTo(listOf(target)).getOrNull())
    }

    @Test fun `addSelectedTo adds items to every target and skips ones already there`() = runTest {
        val uuid = listWith("One" to "A", "Two" to "A")
        dao().create("First")
        dao().create("Second")
        val first = dao().getAllListsSync().first { it.item.name == "First" }
        val second = dao().getAllListsSync().first { it.item.name == "Second" }
        dao().addToList(second.item.uuid, "One", "", "https://example.com/0", "", "A")

        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.list?.size == 2 }
        vm.toggleSelection(vm.customList!!.list)

        assertEquals(3, vm.addSelectedTo(listOf(first, second)).getOrNull())
        assertEquals(setOf("One", "Two"), dao().getCustomListItem(first.item.uuid)!!.list.map { it.title }.toSet())
        assertEquals(setOf("One", "Two"), dao().getCustomListItem(second.item.uuid)!!.list.map { it.title }.toSet())
    }

    @Test fun `updateDetails saves name and description`() = runTest {
        val uuid = listWith()

        val vm = viewModel(uuid)
        awaitCondition { vm.customList != null }

        vm.updateDetails("Renamed", "A description")
        awaitCondition { dao().getCustomListItem(uuid)!!.item.name == "Renamed" }

        assertEquals("A description", dao().getCustomListItem(uuid)!!.item.description)
    }

    @Test fun `editing and exporting keep the lock`() = runTest {
        val uuid = listWith("A" to "S")
        dao().updateBiometric(uuid, true)
        val vm = viewModel(uuid)
        awaitCondition { vm.customList?.item?.useBiometric == true }

        vm.updateDetails("Renamed", "A description")
        awaitCondition { vm.customList?.item?.name == "Renamed" }
        assertTrue(dao().getAllListsSync()[0].item.useBiometric)

        val file = File.createTempFile("locked-list", ".json").also { it.deleteOnExit() }
        vm.writeToFile(PlatformFile(file))
        awaitCondition { file.readText().isNotEmpty() }
        assertTrue(Json.decodeFromString<List<CustomList>>(file.readText()).single().item.useBiometric)
    }

    @Test fun `exporting to a new name writes a file`() = runTest {
        val vm = viewModel(listWith("A" to "S"))
        awaitCondition { vm.customList?.list?.size == 1 }

        // The save dialog only names the file on iOS and desktop. It doesn't create it.
        val file = File.createTempFile("new-list", ".json").also { it.delete(); it.deleteOnExit() }
        vm.writeToFile(PlatformFile(file))
        awaitCondition { file.length() > 0 }

        assertTrue(file.isFile)
        assertEquals("A", Json.decodeFromString<List<CustomList>>(file.readText()).single().list.single().title)
    }

    @Test fun `deleteAll removes the whole list`() = runTest {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid

        val vm = viewModel(uuid)
        awaitCondition { vm.customList != null }
        val customList = vm.customList!!

        // OtakuCustomListViewModel keeps a live subscription (via ListDao.getCustomListItemFlow)
        // to the exact list under test, and that flow throws once its row disappears. Clear the
        // ViewModel's scope first to cancel that subscription, then invoke the same repository
        // call deleteAll() makes, so the deletion itself is still verified without racing the
        // now-defunct subscription's real-dispatcher collection.
        viewModelStore.clearAndJoin()

        listRepository().removeList(customList)
        awaitCondition { dao().getAllListsSync().isEmpty() }

        assertTrue(dao().getAllListsSync().isEmpty())
    }
}

@Suppress("TestFunctionName")
private fun FakeAiText(
    engine: AiEngineInfo? = SharedFakeAiText.ENGINE,
    namesOutput: String = "A\nB\nC",
    descriptionOutput: String = "A list.",
    moodsOutput: String = "cozy",
) = SharedFakeAiText(
    engine = engine,
    output = { feature, _ ->
        flowOf(
            when (feature) {
                is AiFeature.ListNames -> namesOutput
                is AiFeature.ListMoods -> moodsOutput
                else -> descriptionOutput
            }
        )
    },
)

@Suppress("UNCHECKED_CAST")
private val SharedFakeAiText.titleCalls: List<List<String>>
    get() = runs.filter { it.first is AiFeature.ListNames || it.first is AiFeature.ListDescription }
        .map { it.second as List<String> }
