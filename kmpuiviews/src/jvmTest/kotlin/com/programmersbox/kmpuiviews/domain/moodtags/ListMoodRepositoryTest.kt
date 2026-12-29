package com.programmersbox.kmpuiviews.domain.moodtags

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.favoritesdatabase.ListMoodRow
import com.programmersbox.favoritesdatabase.MoodTagRow
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListMoodRepositoryTest {
    private lateinit var itemDb: ItemDatabase
    private lateinit var listDb: ListDatabase
    private lateinit var listDao: ListDao
    private val analytics = FakeAnalytics()

    private fun repo(ai: FakeAiText = FakeAiText(), features: PlatformFeatures = EveryPlatformFeature): ListMoodRepository {
        val dao = itemDb.itemDao()
        return ListMoodRepository(dao, listDao, ai, MoodRepository(dao, ai, analytics), analytics, features)
    }

    @BeforeTest
    fun setUp() {
        itemDb = createTestItemDatabase()
        val file = File.createTempFile("list-mood-test", ".db").also { it.deleteOnExit() }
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

    private suspend fun newList(name: String = "List", urls: List<String> = emptyList()): String {
        listDao.create(name)
        val uuid = listDao.getAllLists().first().first { it.item.name == name }.item.uuid
        urls.forEach { listDao.addToList(uuid, "T $it", "", it, "", "Source") }
        return uuid
    }

    private suspend fun tag(url: String, vararg moods: String) = itemDb.itemDao().upsertMoods(
        MoodTagRow(url, moods.joinToString(",", "[", "]") { "\"$it\"" }, 1)
    )

    @Test
    fun `pin and remove update pinned moods`() = runTest {
        val uuid = newList()
        val repo = repo()
        repo.pin(uuid, "cozy")
        repo.pin(uuid, "Cozy")
        repo.pin(uuid, "dark")
        assertEquals(listOf("cozy", "dark"), repo.moods(uuid).first()?.pinned)
        repo.remove(uuid, "COZY")
        assertEquals(listOf("dark"), repo.moods(uuid).first()?.pinned)
    }

    @Test
    fun `toggle adds then removes`() = runTest {
        val uuid = newList()
        val repo = repo()
        repo.toggle(uuid, "cozy")
        assertEquals(listOf("cozy"), repo.moods(uuid).first()?.pinned)
        repo.toggle(uuid, "cozy")
        assertNull(itemDb.itemDao().listMoodsOnce(uuid))
    }

    @Test
    fun `create cleans custom names`() = runTest {
        val uuid = newList()
        val repo = repo()
        assertTrue(repo.create(uuid, "  Rainy   Day "))
        assertFalse(repo.create(uuid, "   "))
        assertEquals(listOf("Rainy Day"), repo.moods(uuid).first()?.pinned)
    }

    @Test
    fun `removing the last pinned mood deletes the row`() = runTest {
        val uuid = newList()
        val repo = repo()
        repo.pin(uuid, "cozy")
        repo.remove(uuid, "cozy")
        assertNull(itemDb.itemDao().listMoodsOnce(uuid))
    }

    @Test
    fun `fromTitles counts moods of the list's items`() = runTest {
        val uuid = newList(urls = listOf("a", "b", "c"))
        tag("a", "cozy")
        tag("b", "cozy")
        assertEquals(listOf(MoodCount("cozy", 2)), repo().moods(uuid).first()?.fromTitles)
    }

    @Test
    fun `pinned moods are left out of fromTitles`() = runTest {
        val uuid = newList(urls = listOf("a", "b"))
        tag("a", "cozy", "dark")
        tag("b", "cozy")
        val repo = repo()
        repo.pin(uuid, "cozy")
        val moods = repo.moods(uuid).first()
        assertEquals(listOf(MoodCount("dark", 1)), moods?.fromTitles)
        assertEquals(listOf("cozy", "dark"), moods?.all)
    }

    @Test
    fun `locked list is marked locked`() = runTest {
        val uuid = newList()
        val item = listDao.getAllLists().first().single().item
        listDao.updateList(item.copy(useBiometric = true))
        assertTrue(repo().moods(uuid).first()!!.locked)
        // Nothing asks for the lock there, so the list and its moods can be edited
        assertFalse(repo(features = NoPlatformFeature).moods(uuid).first()!!.locked)
    }

    @Test
    fun `row for a missing list is ignored`() = runTest {
        newList()
        itemDb.itemDao().upsertListMoods(ListMoodRow("gone", """["cozy"]""", 1))
        assertFalse("gone" in repo().lists.first())
    }

    @Test
    fun `delete removes the row`() = runTest {
        val uuid = newList()
        val repo = repo()
        repo.pin(uuid, "cozy")
        repo.delete(uuid)
        assertNull(itemDb.itemDao().listMoodsOnce(uuid))
    }

    @Test
    fun `suggest keeps only allowed moods, max 3`() = runTest {
        val uuid = newList(urls = listOf("a"))
        val ai = FakeAiText(output = { _, _ -> flowOf("cozy\nbanana\ndark\nepic\nfunny") })
        val repo = repo(ai)
        assertTrue(repo.suggest(uuid))
        assertEquals(listOf("cozy", "dark", "epic"), repo.moods(uuid).first()?.pinned)
        assertEquals(AiFeature.ListMoods, ai.runs.single().first)
    }

    @Test
    fun `suggest returns false with no engine`() = runTest {
        val uuid = newList()
        val ai = FakeAiText(engine = null, output = { _, _ -> throw IllegalStateException("no engine") })
        assertFalse(repo(ai).suggest(uuid))
    }
}
