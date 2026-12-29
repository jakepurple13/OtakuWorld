package com.programmersbox.kmpuiviews.tabs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.motion.MotionSettingsRoute
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TabKeysTest {
    private val keys = TabKeys(listOf(CoreTabKeyProvider))

    @Test
    fun detailsMapsToTitleByUrlAndSource() {
        fun details(title: String, source: String) = Screen.DetailsScreen.Details(
            title = title,
            description = "d",
            url = "https%3A%2F%2Fa.com%2F1",
            imageUrl = "https%3A%2F%2Fa.com%2Fi.png",
            source = source,
        )

        val a = details("One", "src")
        assertEquals(TabKey.Title("https%3A%2F%2Fa.com%2F1", "src"), keys.keyOf(a))
        assertEquals(keys.keyOf(a), keys.keyOf(details("Other title", "src")))
        assertTrue(keys.keyOf(a) != keys.keyOf(details("One", "other")))

        val label = keys.labelOf(a)
        assertEquals("One", label.text)
        assertEquals("https://a.com/i.png", label.imageUrl)
    }

    @Test
    fun allSettingsScreensMapToSettings() {
        listOf<NavKey>(
            Screen.Settings,
            Screen.Settings.AppInfo,
            Screen.Settings.Blur,
            Screen.Settings.Library,
            Screen.Settings.Discover,
            Screen.Settings.Sources,
            Screen.Settings.Integrations,
            Screen.Settings.Ai,
            Screen.Settings.Translation,
            Screen.Settings.TranslationModels,
            Screen.Settings.Appearance,
            Screen.Settings.Behavior,
            Screen.Settings.Layout,
            Screen.Settings.ContentReading,
            Screen.Settings.PrivacySecurity,
            Screen.Settings.Data,
            Screen.Settings.About,
            Screen.Settings.Diagnostics,
            Screen.Settings.Developer,
            Screen.SettingsScreen,
            Screen.GeneralSettings,
            Screen.MoreSettings,
            Screen.NotificationsSettings,
            Screen.UpdateSourcesSettings,
            Screen.ThemeSettings,
            Screen.SecuritySettings,
            Screen.DailyOverview.Settings,
            MotionSettingsRoute,
            TabsSettingsRoute,
        ).forEach { assertEquals(TabKey.Settings, keys.keyOf(it), "$it") }
    }

    @Test
    fun plainIconsFollowTheKey() {
        val book = Icons.AutoMirrored.Filled.MenuBook
        assertEquals(book, plainTabIcon(TabKey.Title("u", "s"), videoChapters = false))
        assertEquals(book, plainTabIcon(TabKey.Title("u", "s"), videoChapters = true))
        assertEquals(book, plainTabIcon(TabKey.Chapter("u"), videoChapters = false))
        assertEquals(Icons.Default.PlayArrow, plainTabIcon(TabKey.Chapter("u"), videoChapters = true))
        assertNull(plainTabIcon(TabKey.Settings, videoChapters = true))
        assertNull(plainTabIcon(null, videoChapters = false))
    }

    @Test
    fun searchWithDifferentQueriesSameKey() {
        assertEquals(TabKey.Search, keys.keyOf(Screen.GlobalSearchScreen("a")))
        assertEquals(TabKey.Search, keys.keyOf(Screen.GlobalSearchScreen("b")))
        assertEquals(TabKey.Search, keys.keyOf(Screen.GlobalSearchScreen.Home("c")))
    }

    @Test
    fun listItemsHaveOwnKey() {
        assertEquals(TabKey.Lists, keys.keyOf(Screen.CustomListScreen))
        assertEquals(TabKey.Lists, keys.keyOf(Screen.CustomListScreen.Home))
        assertEquals(TabKey.SingleList("x"), keys.keyOf(Screen.CustomListScreen.CustomListItem("x")))
        assertTrue(
            keys.keyOf(Screen.CustomListScreen.CustomListItem("x")) !=
                    keys.keyOf(Screen.CustomListScreen.CustomListItem("y"))
        )
        assertEquals(TabKey.Notifications, keys.keyOf(Screen.NotificationScreen))
        assertEquals(TabKey.Notifications, keys.keyOf(Screen.NotificationScreen.Home))
        assertEquals(TabKey.Notifications, keys.keyOf(Screen.NotificationScreen.CatchUp))
    }

    @Test
    fun homeSectionsHaveNoKey() {
        listOf<NavKey>(
            Screen.RecentScreen,
            Screen.FavoriteScreen,
            Screen.FavoriteScreen.Home,
            Screen.HistoryScreen,
            Screen.ExtensionListScreen,
            Screen.ExtensionListScreen.Home,
            Screen.ExtensionListScreen.Catalog("c"),
        ).forEach { assertNull(keys.keyOf(it), "$it") }
    }

    @Test
    fun firstProviderWins() {
        fun provider(text: String) = object : TabKeyProvider {
            override fun keyOf(key: NavKey): TabKey = TabKey.Chapter(text)
            override fun labelOf(key: NavKey): TabLabel = TabLabel(text, null, null)
        }

        val tabKeys = TabKeys(listOf(provider("first"), provider("second"), CoreTabKeyProvider))
        assertEquals(TabKey.Chapter("first"), tabKeys.keyOf(Screen.Settings))
        assertEquals("first", tabKeys.labelOf(Screen.Settings).text)
    }

    @Test
    fun unknownKeyFallsBackToClassNameLabel() {
        val label = keys.labelOf(Screen.HistoryScreen)
        assertEquals("HistoryScreen", label.text)
        assertNull(label.imageUrl)
    }

    @Test
    fun recentScreenIsLabeledBrowse() {
        assertEquals(TabLabel("Browse", null, Icons.Default.Explore), keys.labelOf(Screen.RecentScreen))
    }

    @Test
    fun sourcePreferencesHaveReadableLabel() {
        assertEquals("Source settings", keys.labelOf(Screen.SourcePreferences("some:source")).text)
    }

    @Test
    fun newTabRouteHasLabelButNoKey() {
        assertNull(keys.keyOf(NewTabRoute))
        assertEquals("New tab", keys.labelOf(NewTabRoute).text)
    }
}
