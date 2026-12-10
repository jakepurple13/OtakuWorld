package com.programmersbox.kmpuiviews.domain.moodtags

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.ListMoodRow
import com.programmersbox.favoritesdatabase.MoodTagRow
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ListSuggesterTest {
    private lateinit var itemDb: ItemDatabase
    private lateinit var listDb: ListDatabase
    private lateinit var listDao: ListDao
    private val analytics = FakeAnalytics()

    private fun moodRepo(ai: FakeAiText) = MoodRepository(itemDb.itemDao(), ai, analytics)

    private fun suggester(ai: FakeAiText, moods: MoodRepository = moodRepo(ai)): ListSuggester {
        val dao = itemDb.itemDao()
        return ListSuggester(moods, ListMoodRepository(dao, listDao, ai, moods, analytics), ai)
    }

    @BeforeTest
    fun setUp() {
        itemDb = createTestItemDatabase()
        val file = File.createTempFile("list-suggester-test", ".db").also { it.deleteOnExit() }
        listDb = Room.databaseBuilder<ListDatabase>(name = file.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        listDao = listDb.listDao()
    }

    @AfterTest
    fun tearDown() {
        itemDb.close()
        listDb.close()
    }

    private suspend fun newList(name: String, vararg pinned: String, locked: Boolean = false): String {
        listDao.create(name)
        val item = listDao.getAllLists().first().first { it.item.name == name }.item
        if (locked) listDao.updateList(item.copy(useBiometric = true))
        if (pinned.isNotEmpty()) {
            itemDb.itemDao().upsertListMoods(
                ListMoodRow(item.uuid, pinned.joinToString(",", "[", "]") { "\"$it\"" }, 1)
            )
        }
        return item.uuid
    }

    private suspend fun tag(url: String, vararg moods: String) = itemDb.itemDao().upsertMoods(
        MoodTagRow(url, moods.joinToString(",", "[", "]") { "\"$it\"" }, 1)
    )

    private fun title(url: String) = TitleRef(url, "Title $url", "Description")

    private suspend fun ListSuggester.ready(titles: List<TitleRef>, exclude: Set<String> = emptySet()) =
        suggestions(titles, exclude).filterNot { it is ListSuggestions.Loading }.first()

    @Test
    fun `saved moods match without AI`() = runTest {
        val uuid = newList("A", "bittersweet")
        tag("u1", "bittersweet")
        val ai = FakeAiText()
        val result = suggester(ai).ready(listOf(title("u1")))
        assertEquals(listOf(uuid), assertIs<ListSuggestions.Ready>(result).lists.map { it.uuid })
        assertTrue(ai.runs.isEmpty())
    }

    @Test
    fun `untagged title asks the AI once per session`() = runTest {
        val uuid = newList("A", "bittersweet")
        val ai = FakeAiText(output = { _, _ -> flowOf("bittersweet") })
        val suggester = suggester(ai)
        repeat(2) {
            val result = suggester.ready(listOf(title("u1")))
            assertEquals(listOf(uuid), assertIs<ListSuggestions.Ready>(result).lists.map { it.uuid })
        }
        assertEquals(1, ai.runs.size)
    }

    @Test
    fun `saved moods win over the cache`() = runTest {
        newList("Dark", "dark")
        val cozy = newList("Cozy", "cozy")
        val ai = FakeAiText(output = { _, _ -> flowOf("dark") })
        val moods = moodRepo(ai)
        val suggester = suggester(ai, moods)
        assertIs<ListSuggestions.Ready>(suggester.ready(listOf(title("u1"))))
        moods.toggle("u1", "cozy")
        val result = suggester.ready(listOf(title("u1")))
        assertEquals(listOf(cozy), assertIs<ListSuggestions.Ready>(result).lists.map { it.uuid })
        assertEquals(1, ai.runs.size)
    }

    @Test
    fun `untagged title uses the SuggestedListMoods feature`() = runTest {
        newList("A", "bittersweet")
        val ai = FakeAiText(output = { _, _ -> flowOf("bittersweet") })
        suggester(ai).ready(listOf(title("u1")))
        assertEquals(AiFeature.SuggestedListMoods, ai.runs.single().first)
    }

    private fun switchOff(toggle: AiToggle) = FakeAiText(
        engineRule = { f, _ -> if (f.toggle == toggle) null else FakeAiText.ENGINE },
        output = { _, _ -> flowOf("bittersweet") },
    )

    @Test
    fun `suggested lists switch off skips the AI for untagged titles`() = runTest {
        newList("A", "bittersweet")
        val ai = switchOff(AiToggle.SuggestedLists)
        assertEquals(ListSuggestions.None, suggester(ai).ready(listOf(title("u1"))))
        assertTrue(ai.runs.isEmpty())
    }

    @Test
    fun `suggested lists switch off still matches saved moods`() = runTest {
        newList("A", "bittersweet")
        tag("u1", "bittersweet")
        assertIs<ListSuggestions.Ready>(suggester(switchOff(AiToggle.SuggestedLists)).ready(listOf(title("u1"))))
    }

    @Test
    fun `mood tags switch off does not block the sheet AI`() = runTest {
        newList("A", "bittersweet")
        assertIs<ListSuggestions.Ready>(suggester(switchOff(AiToggle.MoodTags)).ready(listOf(title("u1"))))
    }

    @Test
    fun `no engine and no saved moods gives None`() = runTest {
        newList("A", "cozy")
        val ai = FakeAiText(engine = null)
        assertEquals(ListSuggestions.None, suggester(ai).ready(listOf(title("u1"))))
        assertTrue(ai.runs.isEmpty())
    }

    @Test
    fun `locked lists are never suggested`() = runTest {
        newList("A", "cozy", locked = true)
        tag("u1", "cozy")
        assertEquals(ListSuggestions.None, suggester(FakeAiText()).ready(listOf(title("u1"))))
    }

    @Test
    fun `several titles use moods shared by half, no AI`() = runTest {
        val uuid = newList("A", "cozy")
        newList("B", "dark")
        tag("u1", "cozy")
        tag("u2", "cozy", "dark")
        tag("u3", "cozy")
        tag("u4", "dark")
        val ai = FakeAiText()
        val result = suggester(ai).ready(listOf("u1", "u2", "u3").map(::title))
        val ready = assertIs<ListSuggestions.Ready>(result)
        assertEquals(listOf("cozy"), ready.titleMoods)
        assertEquals(listOf(uuid), ready.lists.map { it.uuid })
        assertTrue(ai.runs.isEmpty())
    }

    @Test
    fun `excluded list is skipped`() = runTest {
        val a = newList("A", "cozy")
        val b = newList("B", "cozy")
        tag("u1", "cozy")
        val result = suggester(FakeAiText()).ready(listOf(title("u1")), exclude = setOf(a))
        assertEquals(listOf(b), assertIs<ListSuggestions.Ready>(result).lists.map { it.uuid })
    }
}
