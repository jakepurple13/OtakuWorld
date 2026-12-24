package com.programmersbox.kmpuiviews.datastore

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.MiddleMultipleActions
import com.programmersbox.datastore.MiddleNavigationAction
import com.programmersbox.datastore.MiddleNavigationAction.All
import com.programmersbox.datastore.MiddleNavigationAction.Favorites
import com.programmersbox.datastore.MiddleNavigationAction.Notifications
import com.programmersbox.datastore.MiddleNavigationAction.Search
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.datastore.orFavorites
import com.programmersbox.datastore.selectableMiddleActions
import com.programmersbox.datastore.withoutAll
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MiddleNavigationActionsTest {
    @Test
    fun savedAllBecomesFavorites() = assertEquals(Favorites, All.orFavorites())

    @Test
    fun otherChoicesAreKept() = (MiddleNavigationAction.entries - All).forEach { assertEquals(it, it.orFavorites()) }

    @Test
    fun multiplePairNeverRepeatsFavorites() {
        assertEquals(MiddleMultipleActions(Search, Favorites), MiddleMultipleActions(All, Favorites).withoutAll())
        assertEquals(MiddleMultipleActions(Favorites, Search), MiddleMultipleActions(Favorites, All).withoutAll())
        assertEquals(MiddleMultipleActions(Favorites, Notifications), MiddleMultipleActions(All, Notifications).withoutAll())
        assertEquals(MiddleMultipleActions(Favorites, Search), MiddleMultipleActions(All, All).withoutAll())
    }

    @Test
    fun allIsNotSelectable() = assertFalse(All in selectableMiddleActions)

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun savedSettingsNeverReadAsAll() = runComposeUiTest {
        val file = File.createTempFile("settings-test", ".preferences_pb").also {
            it.delete()
            it.deleteOnExit()
        }
        val store = createProtobuf(serializer = SettingsSerializer(), fileName = file.absolutePath)
        fun save(action: MiddleNavigationAction, pair: MiddleMultipleActions) =
            runBlocking { store.updateData { it.copy(middleNavigationAction = action, multipleActions = pair) } }

        val handling = NewSettingsHandling(store)
        lateinit var action: MiddleNavigationAction
        var pair: MiddleMultipleActions? = null
        setContent {
            action = handling.rememberMiddleNavigationAction().value
            pair = handling.rememberMiddleMultipleActions().value
        }

        // Favorites is also what shows before the first read, so start from another choice
        save(Notifications, MiddleMultipleActions(Favorites, Notifications))
        waitUntil(timeoutMillis = 5_000) { action == Notifications }

        save(All, MiddleMultipleActions(All, Favorites))
        waitUntil(timeoutMillis = 5_000) { action != Notifications && pair?.endAction == Favorites }
        assertEquals(Favorites, action)
        assertEquals(MiddleMultipleActions(Search, Favorites), pair)
    }
}
