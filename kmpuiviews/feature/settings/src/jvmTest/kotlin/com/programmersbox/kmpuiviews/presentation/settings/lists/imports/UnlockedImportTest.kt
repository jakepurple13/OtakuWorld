package com.programmersbox.kmpuiviews.presentation.settings.lists.imports

import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import kotlin.test.Test
import kotlin.test.assertEquals

class UnlockedImportTest {
    private val locked = CustomList(CustomListItem(uuid = "1", name = "Private", useBiometric = true), emptyList())

    @Test
    fun `a locked list is unlocked where nothing can unlock it later`() {
        assertEquals(locked.copy(item = locked.item.copy(useBiometric = false)), locked.unlockedWithout(NoPlatformFeature))
    }

    @Test
    fun `a locked list stays locked with biometrics`() {
        assertEquals(locked, locked.unlockedWithout(EveryPlatformFeature))
    }
}
