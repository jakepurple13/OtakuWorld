package com.programmersbox.anime.shared.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Settings that last as long as the test. */
internal class TestPreferences : DataStore<Preferences> {
    private val writing = Mutex()

    /** Changes fail. */
    @Volatile
    var isFull = false
    override val data = MutableStateFlow(emptyPreferences())
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
        writing.withLock {
            transform(data.value).also {
                if (isFull && it != data.value) throw IOException("No space left")
                data.value = it
            }
        }
}

class LinkedTvsTest {

    private val store = TestPreferences()
    private val tvs = LinkedTvs({ store })
    private val livingRoom = LinkedTv("living-room", "Living room", "the-token", "the-secret")
    private val bedroom = LinkedTv("bedroom", "Bedroom", "other-token", "other-secret")

    @Test
    fun tvs_are_remembered() = runBlocking {
        assertEquals(emptyList(), tvs.tvs.first())
        tvs.add(livingRoom)
        tvs.add(bedroom)
        // As after a restart
        val later = LinkedTvs({ store })
        assertEquals(listOf(bedroom, livingRoom), later.tvs.first())
        later.remove("bedroom")
        assertEquals(listOf(livingRoom), tvs.tvs.first())
    }

    @Test
    fun linking_again_replaces_a_tv() = runBlocking {
        tvs.add(livingRoom)
        tvs.add(bedroom)
        val again = livingRoom.copy(token = "new-token")
        tvs.add(again)
        assertEquals(listOf(again, bedroom), tvs.tvs.first())
    }

    @Test
    fun the_tv_used_last_comes_first() = runBlocking {
        tvs.add(livingRoom)
        tvs.add(bedroom)
        tvs.used(livingRoom, "Den")
        assertEquals(listOf(livingRoom.copy(name = "Den"), bedroom), tvs.tvs.first())
    }

    @Test
    fun using_a_tv_does_not_bring_it_back() = runBlocking {
        tvs.add(livingRoom)
        val again = livingRoom.copy(token = "new-token")
        tvs.add(again)
        tvs.used(livingRoom, "Den")
        tvs.used(bedroom, "Den")
        assertEquals(listOf(again), tvs.tvs.first())
    }

    @Test
    fun the_phone_keeps_its_id() = runBlocking {
        val id = tvs.phoneId()
        assertTrue(id.length > 20)
        assertEquals(id, LinkedTvs({ store }).phoneId())
        assertNotEquals(id, LinkedTvs({ TestPreferences() }).phoneId())
    }

    @Test
    fun what_cannot_be_read_is_no_tv() = runBlocking {
        store.updateData { prefs -> prefs.toMutablePreferences().also { it[stringPreferencesKey("tvs")] = "[{" } }
        assertEquals(emptyList(), tvs.tvs.first())
        tvs.add(livingRoom)
        assertEquals(listOf(livingRoom), tvs.tvs.first())
    }

    @Test
    fun printing_a_tv_shows_no_secret() {
        assertFalse("the-token" in livingRoom.toString())
        assertFalse("the-secret" in livingRoom.toString())
    }
}
