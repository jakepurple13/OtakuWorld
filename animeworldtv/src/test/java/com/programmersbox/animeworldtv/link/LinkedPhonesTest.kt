package com.programmersbox.animeworldtv.link

import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.datastore.DataStoreHandling
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkedPhonesTest {

    private val store = TestPreferences()
    private val phones = LinkedPhones { store }
    private val pixel = LinkedPhone("pixel", "Pixel 9", "the-token", "the-secret", 1)
    private val galaxy = LinkedPhone("galaxy", "Galaxy", "other-token", "other-secret", 2)

    @Test
    fun phones_are_remembered() = runBlocking {
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
        phones.add(pixel)
        phones.add(galaxy)
        // As after a restart
        val later = LinkedPhones { store }
        assertEquals(listOf(pixel, galaxy), later.phones.first())
        assertEquals(galaxy, later.find("galaxy"))
        later.remove("galaxy")
        assertNull(phones.find("galaxy"))
        assertEquals(listOf(pixel), phones.phones.first())
    }

    @Test
    fun linking_again_replaces_a_phone() = runBlocking {
        phones.add(pixel)
        phones.add(galaxy)
        val again = pixel.copy(token = "new-token")
        phones.add(again)
        assertEquals(setOf(galaxy, again), phones.phones.first().toSet())
        assertEquals(2, phones.phones.first().size)
    }

    @Test
    fun the_tv_keeps_its_id() = runBlocking {
        val id = phones.tvId()
        assertTrue(id.length > 20)
        assertEquals(id, LinkedPhones { store }.tvId())
        assertNotEquals(id, LinkedPhones { TestPreferences() }.tvId())
    }

    @Test
    fun what_cannot_be_read_is_no_phone() = runBlocking {
        store.updateData { prefs -> prefs.toMutablePreferences().also { it[stringPreferencesKey(DataStoreHandling.TV_LINKED_PHONES)] = "[{" } }
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
        phones.add(pixel)
        assertEquals(listOf(pixel), phones.phones.first())
    }

    @Test
    fun phones_are_not_in_backups() = runBlocking {
        phones.add(pixel)
        phones.tvId()
        val keys = store.data.value.asMap().keys.map { it.name }
        assertEquals(2, keys.size)
        assertTrue(DataStoreHandling.deviceOnlyKeys.containsAll(keys))
    }

    @Test
    fun printing_a_phone_shows_no_secret() {
        assertFalse("the-token" in pixel.toString())
        assertFalse("the-secret" in pixel.toString())
    }
}
