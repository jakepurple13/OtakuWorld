package com.programmersbox.desktop

import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.episodeload.isWatching
import com.programmersbox.anime.shared.link.DesktopTvRoute
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.videos.LibraryFoldersRoute
import com.programmersbox.anime.shared.videos.VideoViewerRoute
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.tabs.CoreNavKeySerializers
import com.programmersbox.kmpuiviews.tabs.CoreTabKeyProvider
import com.programmersbox.kmpuiviews.tabs.OnLaunch
import com.programmersbox.kmpuiviews.tabs.TabKey
import com.programmersbox.kmpuiviews.tabs.TabKeys
import com.programmersbox.kmpuiviews.tabs.TabNavigation3Actions
import com.programmersbox.kmpuiviews.tabs.TabOpenMode
import com.programmersbox.kmpuiviews.tabs.TabPrefsSnapshot
import com.programmersbox.kmpuiviews.tabs.TabSessionStore
import com.programmersbox.kmpuiviews.tabs.TabsController
import com.programmersbox.kmpuiviews.tabs.navKeyJson
import com.programmersbox.kmpuiviews.tabs.restorable
import com.programmersbox.kmpuiviews.tabs.startSession
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnimeTabKeyProviderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun newController() = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(AnimeTabKeyProvider, CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )

    @Test
    fun aSavedTabWithThisPageOpensAgain() {
        val file = folder.root.resolve("tabs.json")
        val keys = listOf(CoreNavKeySerializers, AnimeNavKeySerializers)
        val store = TabSessionStore(file, navKeyJson(keys), keys.restorable())
        val before = newController()
        val home = before.windows.single().activeId.value
        val settings = before.open(Screen.Settings, TabOpenMode.Foreground, home)
        before.windows.single().tabs.first { it.id == settings }.nav.navigate(DesktopTvRoute)
        before.open(PlatformSettings, TabOpenMode.NewWindow, home)
        assertTrue(store.save(before))

        fun restored(): List<List<NavKey>> {
            val after = newController()
            after.startSession(OnLaunch.Restore, onboardingDone = true, session = assertNotNull(store.load()), decode = store::decode)
            return after.windows.flatMap { it.tabs }.map { it.nav.history.entries.toList() }
        }
        // Each window begins with its Home
        val homePage = listOf(Screen.RecentScreen)
        assertEquals(listOf(homePage, listOf(Screen.Settings, DesktopTvRoute), homePage, listOf(PlatformSettings)), restored())
        // An older version of the app doesn't know the page, and opens the rest
        val saved = file.readText()
        assertTrue("DesktopTvRoute" in saved)
        file.writeText(saved.replace("DesktopTvRoute", "SomethingNew"))
        assertEquals(listOf(homePage, listOf(Screen.Settings), homePage, listOf(PlatformSettings)), restored())
    }

    @Test
    fun theTvPageBelongsToTheSettings() {
        assertEquals(TabKey.Settings, AnimeTabKeyProvider.keyOf(DesktopTvRoute))
        assertEquals("TV", AnimeTabKeyProvider.labelOf(DesktopTvRoute)?.text)
        val entry = AnimeDesktopSearchItems().addSearchItems().single { it.displayName == "TV" }
        assertEquals(DesktopTvRoute, entry.targetScreen)
    }

    /** As the banner about the TV asks for it. */
    @Test
    fun aVideoIsInFrontAsSoonAsItsTabIs() = runBlocking {
        val controller = newController()
        val loader = EpisodeLoader()
        val seen = Channel<Boolean>(Channel.UNLIMITED)
        val watching = launch(Dispatchers.Unconfined) { snapshotFlow { loader.isWatching(controller.focusedPage()) }.collect(seen::send) }
        suspend fun next(): Boolean {
            Snapshot.sendApplyNotifications()
            return withTimeout(10_000) { seen.receive() }
        }
        assertFalse(next())
        val home = controller.windows.single().activeId.value
        controller.open(VideoScreen("/video.mp4", "Episode 1", downloadOrStream = true, referer = ""), TabOpenMode.Foreground, home)
        assertTrue(next())
        controller.activate(home)
        assertFalse(next())
        watching.cancel()
    }

    /** That one decides whether a video is in front. */
    @Test
    fun theFocusedPageIsThatOfTheFocusedWindow() {
        val controller = newController()
        val first = controller.windows.single()
        val video = VideoScreen("/video.mp4", "Episode 1", downloadOrStream = true, referer = "")
        controller.open(video, TabOpenMode.NewWindow, first.activeId.value)
        val second = controller.windows.last()
        controller.focus(first.id)
        assertEquals(Screen.RecentScreen, controller.focusedPage())
        controller.focus(second.id)
        assertEquals(video, controller.focusedPage())
        val settings = controller.open(Screen.Settings, TabOpenMode.Background, second.activeId.value)
        assertEquals(video, controller.focusedPage())
        controller.activate(settings)
        assertEquals(Screen.Settings, controller.focusedPage())
    }

    @Test
    fun downloadsSubpagesAreNotSettingsKeys() {
        assertNull(AnimeTabKeyProvider.keyOf(LibraryFoldersRoute))
        assertNull(AnimeTabKeyProvider.keyOf(SubtitleSettingsRoute))
        assertEquals(TabKey.Settings, AnimeTabKeyProvider.keyOf(PlatformSettings))
        assertEquals(TabKey.Downloads, AnimeTabKeyProvider.keyOf(VideoViewerRoute))
    }

    @Test
    fun downloadsSubpagesStayInTheDownloadsTab() {
        val home = TabNavigation3Actions(Screen.RecentScreen)
        val controller = TabsController(
            homeNav = home,
            keys = TabKeys(listOf(AnimeTabKeyProvider, CoreTabKeyProvider)),
            prefs = TabPrefsSnapshot(clickOpensNewTab = false),
        )
        val main = controller.windows.single()
        // A Settings tab is open too; the subpages still stay in this tab.
        controller.open(Screen.Settings, TabOpenMode.Background, main.activeId.value)
        val downloads = controller.open(VideoViewerRoute, TabOpenMode.Foreground, main.activeId.value)
        val nav = main.tabs.first { it.id == downloads }.nav

        nav.navigate(LibraryFoldersRoute)
        nav.navigate(SubtitleSettingsRoute)

        assertEquals(downloads, main.activeId.value)
        assertEquals(listOf<NavKey>(VideoViewerRoute, LibraryFoldersRoute, SubtitleSettingsRoute), nav.backStack.toList())
        assertEquals(3, main.tabs.size)
    }
}
