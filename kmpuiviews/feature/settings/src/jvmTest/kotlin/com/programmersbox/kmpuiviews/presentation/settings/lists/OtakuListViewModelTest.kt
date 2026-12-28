package com.programmersbox.kmpuiviews.presentation.settings.lists

import com.programmersbox.kmpuiviews.testing.clearAndJoin
import androidx.lifecycle.ViewModelStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.MoodTagRow
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import kotlin.test.assertTrue

class OtakuListViewModelTest {

    private val viewModelStore = ViewModelStore()
    private lateinit var dbFile: File
    private lateinit var database: ListDatabase
    private lateinit var itemDatabase: ItemDatabase

    // The ViewModel observes ListDao's Room-generated Flow, which emits on Room's own
    // (real, non-test-controlled) dispatcher. A test-dispatcher virtual-clock advance
    // doesn't drive that emission, so wait for it with real time instead.
    private suspend fun awaitCondition(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(5_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private fun dao(): ListDao = database.listDao()

    private fun listMoods(): ListMoodRepository {
        val ai = FakeAiText()
        return ListMoodRepository(itemDatabase.itemDao(), dao(), ai, MoodRepository(itemDatabase.itemDao(), ai))
    }

    private fun viewModel(
        listMoods: ListMoodRepository = listMoods(),
        features: PlatformFeatures = EveryPlatformFeature,
    ) = OtakuListViewModel(
        listDao = dao(),
        listMoods = listMoods,
        features = features,
    ).also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        itemDatabase = createTestItemDatabase()
        dbFile = File.createTempFile("otaku-list-viewmodel-test", ".db").also { it.deleteOnExit() }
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

    @Test fun `starts with no custom lists`() = runTest {
        val vm = viewModel()

        assertTrue(vm.customLists.isEmpty())
    }

    @Test fun `created list shows up in customLists after collection`() = runTest {
        dao().create("My List")

        val vm = viewModel()
        awaitCondition { vm.customLists.isNotEmpty() }

        assertEquals(1, vm.customLists.size)
        assertEquals("My List", vm.customLists[0].item.name)
    }

    @Test fun `removed list disappears from customLists`() = runTest {
        dao().create("My List")
        val vm = viewModel()
        awaitCondition { vm.customLists.isNotEmpty() }

        dao().removeList(vm.customLists[0].item)
        awaitCondition { vm.customLists.isEmpty() }

        assertTrue(vm.customLists.isEmpty())
    }

    private val locked = CustomList(CustomListItem(uuid = "1", name = "Private", useBiometric = true), emptyList())

    /** What opening [list] did: "prompt", "open" or both. [unlocks] is the answer to the prompt. */
    private fun opening(list: CustomList, features: PlatformFeatures, unlocks: Boolean = false) = buildList {
        viewModel(features = features).open(
            list = list,
            authenticate = { onSuccess -> add("prompt"); if (unlocks) onSuccess() },
            navigate = { assertEquals(list, it); add("open") },
        )
    }

    @Test fun `a locked list asks before it opens`() {
        assertEquals(listOf("prompt"), opening(locked, EveryPlatformFeature))
        assertEquals(listOf("prompt", "open"), opening(locked, EveryPlatformFeature, unlocks = true))
    }

    @Test fun `a locked list opens without a prompt where nothing can unlock it`() {
        assertEquals(listOf("open"), opening(locked, NoPlatformFeature))
    }

    @Test fun `a list that isn't locked never asks`() {
        val open = locked.copy(item = locked.item.copy(useBiometric = false))
        assertEquals(listOf("open"), opening(open, EveryPlatformFeature))
    }

    @Test fun `moods map has pinned and from-titles moods per list`() = runTest {
        dao().create("My List")
        val uuid = dao().getAllListsSync()[0].item.uuid
        dao().addToList(uuid, "Title", "", "https://example.com/0", "", "src")
        itemDatabase.itemDao().upsertMoods(MoodTagRow("https://example.com/0", "[\"dark\"]", 1))
        val repo = listMoods()
        repo.pin(uuid, "cozy")

        val vm = viewModel(repo)
        awaitCondition { vm.moods.value[uuid]?.all == listOf("cozy", "dark") }

        val moods = vm.moods.value.getValue(uuid)
        assertEquals(listOf("cozy"), moods.pinned)
        assertEquals(listOf("dark"), moods.fromTitles.map { it.mood })
    }
}
