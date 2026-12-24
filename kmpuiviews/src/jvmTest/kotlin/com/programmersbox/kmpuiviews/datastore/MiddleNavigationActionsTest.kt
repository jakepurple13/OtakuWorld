package com.programmersbox.kmpuiviews.datastore

import com.programmersbox.datastore.MiddleMultipleActions
import com.programmersbox.datastore.MiddleNavigationAction
import com.programmersbox.datastore.MiddleNavigationAction.All
import com.programmersbox.datastore.MiddleNavigationAction.Favorites
import com.programmersbox.datastore.MiddleNavigationAction.Notifications
import com.programmersbox.datastore.MiddleNavigationAction.Search
import com.programmersbox.datastore.orFavorites
import com.programmersbox.datastore.selectableMiddleActions
import com.programmersbox.datastore.withoutAll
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
}
