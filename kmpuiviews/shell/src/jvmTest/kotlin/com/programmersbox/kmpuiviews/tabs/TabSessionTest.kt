package com.programmersbox.kmpuiviews.tabs

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import dev.nucleusframework.window.tao.TabGroupSnapshot
import dev.nucleusframework.window.tao.TabLayoutSnapshot
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import org.koin.core.annotation.KoinExperimentalAPI
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Stands in for an app's reader key, which lives outside kmpuiviews. */
@Serializable
private data class FakeReader(val downloaded: Boolean, val url: String = "chapter") : NavKey

private val FakeReaderSerializers = NavKeySerializers(
    SerializersModule { polymorphic(NavKey::class) { subclass(FakeReader::class) } },
    restorable = { it !is FakeReader || it.downloaded },
)

/** How a session saved the All screen, before Browse replaced it. */
private const val SAVED_ALL_SCREEN = """{"type":"com.programmersbox.kmpuiviews.presentation.Screen.AllScreen"}"""

class TabSessionTest {

    private val dir: File = Files.createTempDirectory("tab-session").toFile()
    private val file = File(dir, "tabs-session.json")
    private val store = TabSessionStore(file, navKeyJson(listOf(CoreNavKeySerializers)))

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun newController() = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )

    private fun title(name: String) = Screen.DetailsScreen.Details(
        title = name,
        description = "d",
        url = "url-$name",
        imageUrl = "img-$name",
        source = "src",
    )

    private val TabsController.main get() = windows.first()
    private val BrowserWindowState.active get() = tabs.first { it.id == activeId.value }
    private fun BrowserWindowState.stacks(): List<List<NavKey>> = tabs.map { it.nav.history.entries.toList() }

    private fun unknownKey(): JsonElement = buildJsonObject { put("type", JsonPrimitive("com.example.GoneRoute")) }

    private fun encoded(key: NavKey): JsonElement = assertNotNull(store.encode(key))

    /** A session with Home plus one title tab in the main window, and a torn-out window with one tab. */
    private fun sampleSession() = TabSession(
        windows = listOf(
            WindowSession(
                bounds = WindowBounds(10.dp, 20.dp, 900.dp, 700.dp),
                activeIndex = 1,
                tabs = listOf(
                    TabSessionEntry(pinned = true, backStack = listOf(encoded(Screen.RecentScreen))),
                    TabSessionEntry(pinned = false, backStack = listOf(encoded(title("A")))),
                ),
            ),
            WindowSession(
                bounds = WindowBounds(300.dp, 200.dp, 640.dp, 480.dp),
                activeIndex = 0,
                tabs = listOf(TabSessionEntry(pinned = false, backStack = listOf(encoded(title("B"))))),
            ),
        )
    )

    @Test
    fun roundTripRestoresWindowsTabsStacksAndActive() {
        val before = newController()
        val homeId = before.main.tabs.first().id
        // Home: a title opened in place on top of Recent.
        before.main.tabs.first().nav.navigate(title("H"))
        val a = before.open(title("A"), TabOpenMode.Foreground, homeId)
        before.main.tabs.first { it.id == a }.nav.navigate(Screen.WebViewScreen("https://a"))
        val b = before.open(title("B"), TabOpenMode.Background, homeId)
        val c = before.open(title("C"), TabOpenMode.NewWindow, homeId)
        val torn = before.windowOf(c)
        torn.tabs.first().nav.navigate(Screen.WebViewScreen("https://c"))
        torn.bounds.value = WindowBounds(300.dp, 200.dp, 640.dp, 480.dp)
        before.main.bounds.value = WindowBounds(10.dp, 20.dp, 900.dp, 700.dp)
        before.activate(b)

        assertTrue(store.save(before))
        val session = assertNotNull(store.load())

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { true })

        assertEquals(2, after.windows.size)
        assertEquals(before.main.stacks(), after.main.stacks())
        assertEquals(listOf(true, false, false), after.main.tabs.map { it.pinned })
        assertEquals(title("B"), after.main.active.current)
        assertEquals(WindowBounds(10.dp, 20.dp, 900.dp, 700.dp), after.main.bounds.value)

        val restoredTorn = after.windows[1]
        assertEquals(torn.stacks(), restoredTorn.stacks())
        assertEquals(WindowBounds(300.dp, 200.dp, 640.dp, 480.dp), restoredTorn.bounds.value)
        assertEquals(after.main.id, after.focusedWindow)
        // Restored tabs still route through the controller.
        assertEquals(after, after.main.active.nav.interceptor)
    }

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun restoreDropsKeysWithNoPage() {
        // Only Recent, Details and Favorites have pages; Settings' top-level key has none in a tab.
        val routes = NavKeyRoutes(
            listOf(
                { entry<Screen.RecentScreen> {} },
                { entry<Screen.DetailsScreen.Details> {} },
                { entry<Screen.FavoriteScreen> {} },
            )
        )
        val routed = TabSessionStore(file, navKeyJson(listOf(CoreNavKeySerializers)), routes::routable)
        assertTrue(routes.routable(title("A")))
        assertFalse(routes.routable(Screen.SettingsScreen))

        val session = TabSession(
            windows = listOf(
                WindowSession(
                    bounds = null,
                    activeIndex = 1,
                    tabs = listOf(
                        TabSessionEntry(pinned = true, backStack = listOf(encoded(Screen.RecentScreen))),
                        TabSessionEntry(pinned = false, backStack = listOf(encoded(title("A")), encoded(Screen.SettingsScreen))),
                        TabSessionEntry(pinned = false, backStack = listOf(encoded(Screen.SettingsScreen))),
                    ),
                ),
                WindowSession(
                    bounds = null,
                    activeIndex = 0,
                    tabs = listOf(TabSessionEntry(pinned = false, backStack = listOf(encoded(Screen.SettingsScreen)))),
                ),
            )
        )
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = routed::decode)

        // The stack stops before the page-less key, a tab left empty is dropped, and so is a window left empty.
        assertEquals(1, after.windows.size)
        assertEquals(listOf(listOf<NavKey>(Screen.RecentScreen), listOf<NavKey>(title("A"))), after.main.stacks())
    }

    @Test
    fun restoredTornWindowOffScreenGetsDefaultBounds() {
        val offScreen = WindowBounds(300.dp, 200.dp, 640.dp, 480.dp)
        val session = sampleSession().let { s ->
            s.copy(windows = s.windows.mapIndexed { i, it -> if (i == 0) it else it.copy(bounds = offScreen) })
        }
        val after = newController()
        after.startSession(
            OnLaunch.Restore,
            onboardingDone = true,
            session = session,
            decode = store::decode,
            onScreen = { it != offScreen },
        )

        assertEquals(TabsController.DefaultWindowBounds, after.windows[1].bounds.value)
        // The main window's bounds are checked when its window opens (rememberMainWindowState).
        assertEquals(WindowBounds(10.dp, 20.dp, 900.dp, 700.dp), after.main.bounds.value)
    }

    @Test
    fun titleBarOnScreenNeedsTheTopStripOnSomeScreen() {
        val primary = DpRect(0.dp, 0.dp, 1440.dp, 900.dp)
        val leftOfPrimary = DpRect((-1920).dp, 0.dp, 0.dp, 1080.dp)
        val screens = listOf(primary, leftOfPrimary)

        assertTrue(titleBarOnScreen(WindowBounds(100.dp, 100.dp, 800.dp, 600.dp), screens))
        // On the screen to the left, at negative x.
        assertTrue(titleBarOnScreen(WindowBounds((-1500).dp, 50.dp, 800.dp, 600.dp), screens))
        // Hanging off the right edge with its title bar still partly showing.
        assertTrue(titleBarOnScreen(WindowBounds(1400.dp, 100.dp, 800.dp, 600.dp), screens))
        // Title bar just above the top: the body overlaps, but nothing to grab.
        assertFalse(titleBarOnScreen(WindowBounds(100.dp, (-40).dp, 800.dp, 600.dp), screens))
        // Where a since-unplugged screen to the right was.
        assertFalse(titleBarOnScreen(WindowBounds(1440.dp, 100.dp, 800.dp, 600.dp), screens))
        assertFalse(titleBarOnScreen(WindowBounds(100.dp, 100.dp, 800.dp, 600.dp), emptyList()))
    }

    @Test
    fun homeHistoryIsSaved() {
        val before = newController()
        val home = before.main.tabs.first().nav
        home.navigate(Screen.FavoriteScreen)
        home.navigate(title("A"))

        store.save(before)
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        val restored = after.main.tabs.first().nav
        assertEquals(listOf<NavKey>(Screen.RecentScreen, Screen.FavoriteScreen, title("A")), restored.history.entries)
        assertEquals(2, restored.history.index)
        assertTrue(restored.history.canGoBack)
    }

    @Test
    fun homeSavesItsWholeHistory() {
        val before = newController()
        val home = before.main.tabs.first().nav
        home.navigate(title("H"))
        home.settings()
        home.navigate(Screen.GeneralSettings)

        store.save(before)
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        assertEquals(
            listOf<NavKey>(Screen.RecentScreen, title("H"), Screen.Settings, Screen.GeneralSettings),
            after.main.tabs.first().nav.history.entries,
        )
    }

    @Test
    fun sessionRoundTripsHistoryAndIndex() {
        val before = newController()
        val id = before.open(title("A"), TabOpenMode.Foreground, before.main.tabs.first().id)
        val nav = before.main.tabs.first { it.id == id }.nav
        nav.navigate(Screen.HistoryScreen)
        nav.navigate(Screen.FavoriteScreen)
        nav.history.jumpTo(1)

        store.save(before)
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        val restored = after.main.tabs.last().nav
        assertEquals(listOf<NavKey>(title("A"), Screen.HistoryScreen, Screen.FavoriteScreen), restored.history.entries)
        assertEquals(1, restored.history.index)
    }

    @Test
    fun restoreSkipsUnrestorableEntriesAndRemapsIndex() {
        val session = TabSession(
            windows = listOf(
                WindowSession(
                    bounds = null,
                    activeIndex = 1,
                    tabs = listOf(
                        TabSessionEntry(pinned = true, backStack = listOf(encoded(Screen.RecentScreen))),
                        TabSessionEntry(
                            pinned = false,
                            backStack = listOf(encoded(title("A")), unknownKey(), encoded(Screen.HistoryScreen), encoded(Screen.FavoriteScreen)),
                            index = 2,
                        ),
                    ),
                ),
            )
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode)

        val nav = after.main.tabs.last().nav
        assertEquals(listOf<NavKey>(title("A"), Screen.HistoryScreen, Screen.FavoriteScreen), nav.history.entries)
        assertEquals(1, nav.history.index)
    }

    @Test
    fun oldSessionWithoutIndexOpensOnLastEntry() {
        val json = """{"windows":[{"isMain":true,"activeIndex":1,"tabs":[
            {"pinned":true,"backStack":[${encoded(Screen.RecentScreen)}]},
            {"pinned":false,"backStack":[${encoded(title("A"))},${encoded(Screen.HistoryScreen)}]}]}],"version":1}"""
        file.writeText(json)

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        assertEquals(Screen.HistoryScreen, after.main.active.current)
        assertEquals(2, after.main.tabs.last().nav.history.entries.size)
    }

    @Test
    fun removedKeyTabIsSkippedFromSavedFile() {
        val recent = store.encode(Screen.RecentScreen).toString()
        val blur = store.encode(Screen.Settings.Blur).toString()
        file.writeText(
            """{"windows":[{"isMain":true,"activeIndex":0,"tabs":[
                {"pinned":true,"backStack":[$recent]},
                {"pinned":false,"backStack":[{"type":"details_settings"},$blur]},
                {"pinned":false,"backStack":[$blur,{"type":"details_settings"}]}
            ]}],"version":1}"""
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        assertEquals(
            listOf(listOf<NavKey>(Screen.RecentScreen), listOf<NavKey>(Screen.Settings.Blur)),
            after.main.stacks(),
        )
    }

    @Test
    fun savedAllTabIsSkippedOnRestore() {
        val recent = encoded(Screen.RecentScreen)
        // All was opened from the sidebar, was the selected tab, and was the only tab of a second window.
        file.writeText(
            """{"windows":[
                {"activeIndex":1,"tabs":[
                    {"pinned":true,"backStack":[$recent,$SAVED_ALL_SCREEN,${encoded(title("H"))}],"index":1},
                    {"pinned":false,"backStack":[$SAVED_ALL_SCREEN],"index":0},
                    {"pinned":false,"backStack":[${encoded(title("A"))},$SAVED_ALL_SCREEN],"index":1}
                ]},
                {"activeIndex":0,"tabs":[{"pinned":false,"backStack":[$SAVED_ALL_SCREEN],"index":0}]}
            ],"version":1}"""
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        assertEquals(1, after.windows.size)
        assertEquals(listOf(listOf(Screen.RecentScreen, title("H")), listOf<NavKey>(title("A"))), after.main.stacks())
        // Home was on All, so it falls back to the page before it, and it is shown in place of the All tab.
        assertTrue(after.main.active.pinned)
        assertEquals(Screen.RecentScreen, after.main.active.current)
    }

    @Test
    fun aSkippedKeyDoesNotLeaveTheSamePageTwice() {
        val recent = encoded(Screen.RecentScreen)
        val a = encoded(title("A"))
        val history = encoded(Screen.HistoryScreen)
        file.writeText(
            """{"windows":[{"activeIndex":0,"tabs":[
                {"pinned":true,"backStack":[$recent,$SAVED_ALL_SCREEN,$recent,$history],"index":2},
                {"pinned":false,"backStack":[$a,$SAVED_ALL_SCREEN,$SAVED_ALL_SCREEN,$a,$history],"index":4},
                {"pinned":false,"backStack":[$a,$a,$SAVED_ALL_SCREEN,$history,$history],"index":3}
            ]}],"version":1}"""
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        assertEquals(
            listOf(
                listOf(Screen.RecentScreen, Screen.HistoryScreen),
                listOf(title("A"), Screen.HistoryScreen),
                // Repeats with nothing skipped between them were there on purpose
                listOf(title("A"), title("A"), Screen.HistoryScreen, Screen.HistoryScreen),
            ),
            after.main.stacks(),
        )
        assertEquals(listOf(0, 1, 2), after.main.tabs.map { it.nav.history.index })
    }

    @Test
    fun onlyAllSavedOpensOnHome() {
        file.writeText(
            """{"windows":[{"activeIndex":0,"tabs":[{"pinned":true,"backStack":[$SAVED_ALL_SCREEN],"index":0}]}],"version":1}"""
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = store.load(), decode = store::decode)

        assertEquals(listOf(listOf<NavKey>(Screen.RecentScreen)), after.main.stacks())
    }

    @Test
    fun restoreSkipsUnknownKeys() {
        val session = TabSession(
            windows = listOf(
                WindowSession(
                    bounds = null,
                    activeIndex = 1,
                    tabs = listOf(
                        TabSessionEntry(pinned = true, backStack = listOf(encoded(Screen.RecentScreen))),
                        // Its only page is gone: the tab is dropped, and it was the active one.
                        TabSessionEntry(pinned = false, backStack = listOf(unknownKey())),
                        // Keeps every decodable entry.
                        TabSessionEntry(
                            pinned = false,
                            backStack = listOf(encoded(title("A")), unknownKey(), encoded(Screen.WebViewScreen("x"))),
                        ),
                        // Garbage that is not even an object.
                        TabSessionEntry(pinned = false, backStack = listOf(JsonPrimitive(42))),
                    ),
                ),
                WindowSession(
                    bounds = null,
                    activeIndex = 0,
                    tabs = listOf(TabSessionEntry(pinned = false, backStack = listOf(unknownKey()))),
                ),
            )
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode)

        assertEquals(1, after.windows.size)
        assertEquals(
            listOf(listOf<NavKey>(Screen.RecentScreen), listOf<NavKey>(title("A"), Screen.WebViewScreen("x"))),
            after.main.stacks(),
        )
        assertTrue(after.main.active.pinned)
    }

    @Test
    fun restoredPagesAreTakenOnceAndOpenedPagesNever() {
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = sampleSession(), decode = store::decode)
        val restoredA = after.main.tabs.first { it.current == title("A") }
        val torn = after.windows[1].tabs.first { !it.pinned }
        val home = after.main.tabs.first { it.pinned }

        // A restored player opens paused, once; showing it again (a reopened player) plays as usual.
        assertTrue(after.takeRestored(restoredA.id, title("A")))
        assertFalse(after.takeRestored(restoredA.id, title("A")))
        assertTrue(after.takeRestored(torn.id, title("B")))
        assertTrue(after.takeRestored(home.id, Screen.RecentScreen))
        // Not the page it restored, or a tab opened after launch.
        assertFalse(after.takeRestored(restoredA.id, title("B")))
        val opened = after.open(title("C"), TabOpenMode.Foreground, home.id)
        assertFalse(after.takeRestored(opened, title("C")))
    }

    @Test
    fun forwardPagesOfARestoredHistoryAreNotRestored() {
        val session = TabSession(
            windows = listOf(
                WindowSession(
                    bounds = null,
                    activeIndex = 1,
                    tabs = listOf(
                        TabSessionEntry(pinned = true, backStack = listOf(encoded(Screen.RecentScreen))),
                        TabSessionEntry(
                            pinned = false,
                            backStack = listOf(encoded(title("A")), encoded(title("B")), encoded(title("C"))),
                            index = 1,
                        ),
                    ),
                ),
            )
        )
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode)
        val tab = after.main.tabs.first { !it.pinned }

        assertTrue(after.takeRestored(tab.id, title("B")))
        assertTrue(after.takeRestored(tab.id, title("A")))
        // A forward page the user opens later is a fresh visit.
        assertFalse(after.takeRestored(tab.id, title("C")))
    }

    @Test
    fun sessionFileCarriesItsVersion() {
        assertTrue(store.write(sampleSession()))
        assertTrue("\"version\":1" in file.readText().replace(" ", ""))
        assertEquals(1, assertNotNull(store.load()).version)
    }

    @Test
    fun sessionWithoutVersionLoadsAsVersionOne() {
        assertTrue(store.write(sampleSession()))
        val old = file.readText().replace(",\"version\":1", "").replace("\"version\":1,", "")
        assertFalse("version" in old)
        file.writeText(old)

        val loaded = assertNotNull(store.load())
        assertEquals(1, loaded.version)
        assertEquals(2, loaded.windows.size)
    }

    @Test
    fun sessionFromANewerVersionStartsFresh() {
        assertTrue(store.write(sampleSession().copy(version = TabSession.CURRENT_VERSION + 1)))

        val session = store.load()
        assertNull(session)
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode)
        assertEquals(listOf(listOf<NavKey>(Screen.RecentScreen)), after.main.stacks())
        assertEquals(1, after.windows.size)
    }

    @Test
    fun restoreCorruptFileStartsFresh() {
        assertNull(store.load())

        file.writeText("")
        assertNull(store.load())

        file.writeText("{\"windows\": [ {\"isMain\": tr")
        assertNull(store.load())

        file.writeText("[1, 2, 3]")
        val session = store.load()
        assertNull(session)

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode)
        assertEquals(listOf(listOf<NavKey>(Screen.RecentScreen)), after.main.stacks())
        assertEquals(1, after.windows.size)
    }

    @Test
    fun onLaunchHomeStartsWithHomeOnly() {
        val after = newController()
        after.startSession(OnLaunch.Home, onboardingDone = true, session = sampleSession(), decode = store::decode)

        assertEquals(1, after.windows.size)
        assertEquals(listOf(listOf<NavKey>(Screen.RecentScreen)), after.main.stacks())
        assertTrue(after.main.active.pinned)
    }

    @Test
    fun onLaunchNewTabStartsWithNewTabPage() {
        val after = newController()
        after.startSession(OnLaunch.NewTab, onboardingDone = true, session = sampleSession(), decode = store::decode)

        assertEquals(1, after.windows.size)
        assertEquals(
            listOf(listOf<NavKey>(Screen.RecentScreen), listOf<NavKey>(NewTabRoute)),
            after.main.stacks(),
        )
        assertEquals(NewTabRoute, after.main.active.current)
        assertTrue(after.main.active.isUntouchedNewTab)
    }

    @Test
    fun onboardingPendingRestoresHomeOnly() {
        for (onLaunch in OnLaunch.entries) {
            val after = newController()
            after.startSession(onLaunch, onboardingDone = false, session = sampleSession(), decode = store::decode)

            assertEquals(1, after.windows.size, "$onLaunch")
            assertEquals(listOf(listOf<NavKey>(Screen.RecentScreen)), after.main.stacks(), "$onLaunch")
            assertTrue(after.main.active.pinned, "$onLaunch")
        }
    }

    @Test
    fun missingBoundsUsesDefaultWindowSize() {
        val session = sampleSession().let { s ->
            s.copy(windows = s.windows.map { it.copy(bounds = null) })
        }
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode)

        assertNull(after.main.bounds.value)
        assertEquals(TabsController.DefaultWindowBounds, after.windows[1].bounds.value)
    }

    @Test
    fun queuedWritesLeaveTheNewestSessionLast() = runBlocking {
        val older = sampleSession()
        val newer = older.copy(windows = older.windows.take(1))
        val writes = PendingWrites(CoroutineScope(Dispatchers.IO))
        // An autosave in flight, then the quit save, on the same queue.
        writes.launch { store.write(older) }
        writes.launch { store.write(newer) }
        writes.awaitAll()
        assertEquals(newer, store.load())
    }

    @Test
    fun concurrentWritesNeverLeaveAHalfWrittenSession() {
        val sessions = List(8) { i ->
            sampleSession().let { s -> s.copy(windows = s.windows.map { it.copy(activeIndex = i) }) }
        }
        val failed = java.util.concurrent.atomic.AtomicInteger()
        val threads = sessions.map { session ->
            Thread { repeat(25) { if (!store.write(session)) failed.incrementAndGet() } }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)

        // Sharing the temp file, one write's rename takes another's file (or a half-written one) away.
        assertEquals(0, failed.get())
        assertTrue(store.load() in sessions)
        assertFalse(File(dir, "tabs-session.json.tmp").exists())
    }

    @Test
    fun streamedReadersAreLeftOutOfTheSavedHistory() {
        val readerStore = TabSessionStore(
            file,
            navKeyJson(listOf(CoreNavKeySerializers, FakeReaderSerializers)),
            listOf(CoreNavKeySerializers, FakeReaderSerializers).restorable(),
        )
        val before = newController()
        val homeId = before.main.tabs.first().id
        // Details, then a streamed reader opened from it: comes back as Details.
        val fromDetails = before.open(title("A"), TabOpenMode.Foreground, homeId)
        before.main.tabs.first { it.id == fromDetails }.nav.navigate(FakeReader(downloaded = false))
        // Only a streamed reader: dropped.
        before.open(FakeReader(downloaded = false, url = "only"), TabOpenMode.Background, homeId)
        // A downloaded reader reads its file: kept.
        before.open(FakeReader(downloaded = true, url = "file"), TabOpenMode.Background, homeId)

        assertTrue(readerStore.save(before))
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = readerStore.load(), decode = readerStore::decode)

        assertEquals(
            setOf(
                listOf<NavKey>(Screen.RecentScreen),
                listOf<NavKey>(title("A")),
                listOf<NavKey>(FakeReader(downloaded = true, url = "file")),
            ),
            after.main.stacks().toSet(),
        )
        assertEquals(3, after.main.tabs.size)

        // A file saved before the key was marked unrestorable still can't bring it back.
        val permissive = TabSessionStore(file, navKeyJson(listOf(CoreNavKeySerializers, FakeReaderSerializers)))
        val streamed = assertNotNull(permissive.encode(FakeReader(downloaded = false)))
        assertNull(readerStore.decode(streamed))
        assertEquals(FakeReader(downloaded = true), readerStore.decode(assertNotNull(permissive.encode(FakeReader(downloaded = true)))))
    }

    @Test
    fun saveIsAtomic() {
        val good = sampleSession()
        assertTrue(store.write(good))

        // A crash mid-write left a partial temp file behind: the good session still loads, and the next save works.
        val temp = File(dir, "tabs-session.json.tmp")
        temp.writeText("{\"windows\": [")
        assertEquals(good, store.load())

        // A write that fails part way (here the temp path cannot be written) never touches the good session.
        temp.delete()
        temp.mkdirs()
        File(temp, "child").writeText("x")
        assertFalse(store.write(TabSession(emptyList())))
        assertEquals(good, store.load())

        temp.deleteRecursively()
        val next = good.copy(windows = good.windows.take(1))
        assertTrue(store.write(next))
        assertEquals(next, store.load())
        assertFalse(temp.exists())
    }

    private fun home() = TabSessionEntry(pinned = true, backStack = listOf(encoded(Screen.RecentScreen)))
    private fun page(name: String) = TabSessionEntry(pinned = false, backStack = listOf(encoded(title(name))))

    private fun assertOneHomeFirstEverywhere(controller: TabsController) {
        controller.windows.forEach { window ->
            assertTrue(window.tabs.first().pinned, "window ${window.id} starts with Home")
            assertEquals(1, window.tabs.count { it.pinned }, "window ${window.id} has one Home")
        }
    }

    @Test
    fun `restores three windows each with one Home`() {
        val session = TabSession(
            windows = listOf("A", "B", "C").map { name ->
                WindowSession(activeIndex = 1, tabs = listOf(home(), page(name)))
            }
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { true })

        assertEquals(3, after.windows.size)
        assertOneHomeFirstEverywhere(after)
        assertEquals(listOf(title("A"), title("B"), title("C")), after.windows.map { it.active.current })
    }

    @Test
    fun `restore drops empty windows`() {
        val session = TabSession(
            windows = listOf(
                // Nothing left once decoded: no window for it, even as the first one.
                WindowSession(activeIndex = 0, tabs = listOf(TabSessionEntry(pinned = false, backStack = listOf(unknownKey())))),
                WindowSession(activeIndex = 1, tabs = listOf(home(), page("B"))),
                // Its Home and its tab no longer decode.
                WindowSession(
                    activeIndex = 0,
                    tabs = listOf(
                        TabSessionEntry(pinned = true, backStack = listOf(unknownKey())),
                        TabSessionEntry(pinned = false, backStack = listOf(unknownKey())),
                    ),
                ),
                // Only its Home, as ⌘N leaves the window it came from: a window still.
                WindowSession(activeIndex = 0, tabs = listOf(home())),
                WindowSession(activeIndex = 1, tabs = listOf(home(), page("D"))),
            )
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { true })

        assertEquals(listOf(title("B"), Screen.RecentScreen, title("D")), after.windows.map { window -> window.tabs.last().current })
        assertOneHomeFirstEverywhere(after)
        assertEquals(after.windows.first().id, after.focusedWindow)
    }

    @Test
    fun `restore after a crash never duplicates Home`() {
        // A file written mid-change: two Home entries in one window, Home not first in another.
        val session = TabSession(
            windows = listOf(
                WindowSession(activeIndex = 0, tabs = listOf(home(), page("A"), home())),
                WindowSession(activeIndex = 0, tabs = listOf(page("B"), home(), home())),
            )
        )

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { true })
        // Restoring twice (a relaunch reading the same file into a live controller) adds no Home either.
        after.restore(session, store::decode, onScreen = { true })

        assertOneHomeFirstEverywhere(after)
        assertEquals(after.windows.size, after.windows.sumOf { window -> window.tabs.count { it.pinned } })
    }

    @Test
    fun `old session file without layout still restores into one window`() {
        val json = """{"windows":[{"isMain":true,"bounds":{"x":10.0,"y":20.0,"width":900.0,"height":700.0},"activeIndex":2,"tabs":[
            {"pinned":true,"backStack":[${encoded(Screen.RecentScreen)}]},
            {"pinned":false,"backStack":[${encoded(title("A"))}]},
            {"pinned":false,"backStack":[${encoded(title("B"))}]}]}],"version":1}"""
        file.writeText(json)

        val session = assertNotNull(store.load())
        assertNull(session.layout)
        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { true })

        assertEquals(1, after.windows.size)
        assertEquals(listOf(Screen.RecentScreen, title("A"), title("B")), after.main.tabs.map { it.current })
        assertEquals(title("B"), after.main.active.current)
        assertEquals(WindowBounds(10.dp, 20.dp, 900.dp, 700.dp), after.main.bounds.value)
    }

    @Test
    fun `saved layout gives every window its live position and size`() {
        val before = newController()
        val second = before.windowOf(before.open(title("B"), TabOpenMode.NewWindow, before.main.tabs.first().id))
        // Stale: what the windows were opened with, not where the user moved them.
        before.main.bounds.value = WindowBounds(0.dp, 0.dp, 100.dp, 100.dp)
        val layout = TabLayoutSnapshot(
            groups = listOf(
                TabGroupSnapshot("w-main", emptyList(), null, DpOffset(10.dp, 20.dp), DpSize(900.dp, 700.dp)),
                TabGroupSnapshot("w-second", emptyList(), null, DpOffset(300.dp, 200.dp), DpSize(640.dp, 480.dp)),
            )
        )
        val groups = mapOf(before.main.id to "w-main", second.id to "w-second")

        assertTrue(store.write(before.toSession(store::encode, layout, groupOf = { groups.getValue(it) })))
        val session = assertNotNull(store.load())
        assertEquals(2, session.layout?.groups?.size)

        val after = newController()
        after.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { true })

        assertEquals(WindowBounds(10.dp, 20.dp, 900.dp, 700.dp), after.main.bounds.value)
        assertEquals(WindowBounds(300.dp, 200.dp, 640.dp, 480.dp), after.windows[1].bounds.value)
    }

    @Test
    fun `workspace layout puts each restored window where it was`() {
        val controller = newController()
        controller.main.bounds.value = WindowBounds(10.dp, 20.dp, 900.dp, 700.dp)
        val second = controller.windowOf(controller.open(title("B"), TabOpenMode.NewWindow, controller.main.tabs.first().id))
        second.bounds.value = WindowBounds(300.dp, 200.dp, 640.dp, 480.dp)

        val layout = restoredLayout(controller, groupOf = { it.key() })

        assertEquals(
            listOf(
                TabGroupSnapshot(
                    controller.main.id.key(), controller.main.tabs.map { it.id.key() }, controller.main.activeId.value.key(),
                    DpOffset(10.dp, 20.dp), DpSize(900.dp, 700.dp),
                ),
                TabGroupSnapshot(
                    second.id.key(), second.tabs.map { it.id.key() }, second.activeId.value.key(),
                    DpOffset(300.dp, 200.dp), DpSize(640.dp, 480.dp),
                ),
            ),
            layout.groups,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `moving a window autosaves its new bounds a second later`() = runTest {
        val controller = newController()
        // Live window bounds, as TabWorkspace.snapshot() reads them: not Compose state.
        var position = DpOffset(10.dp, 20.dp)
        val layout = {
            TabLayoutSnapshot(listOf(TabGroupSnapshot(controller.main.id.key(), emptyList(), null, position, DpSize(900.dp, 700.dp))))
        }
        val changes = WindowLayoutChanges()
        val writes = PendingWrites(backgroundScope)
        backgroundScope.launch { store.autosave(controller, writes, layout, layoutChanges = changes) }
        advanceTimeBy(TAB_SESSION_SAVE_DEBOUNCE_MS + 100)
        runCurrent()
        assertEquals(WindowBounds(10.dp, 20.dp, 900.dp, 700.dp), store.load()?.windows?.first()?.bounds)

        // The user drags the window: nothing in the controller changes.
        position = DpOffset(300.dp, 200.dp)
        changes.changed()
        Snapshot.sendApplyNotifications()
        advanceTimeBy(TAB_SESSION_SAVE_DEBOUNCE_MS / 2)
        runCurrent()
        assertEquals(WindowBounds(10.dp, 20.dp, 900.dp, 700.dp), store.load()?.windows?.first()?.bounds)

        advanceTimeBy(TAB_SESSION_SAVE_DEBOUNCE_MS)
        runCurrent()
        assertEquals(WindowBounds(300.dp, 200.dp, 900.dp, 700.dp), store.load()?.windows?.first()?.bounds)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a drag's stream of moves reads the layout once, after they settle`() = runTest {
        val controller = newController()
        var position = DpOffset(10.dp, 20.dp)
        var layoutReads = 0
        val layout = {
            layoutReads++
            TabLayoutSnapshot(listOf(TabGroupSnapshot(controller.main.id.key(), emptyList(), null, position, DpSize(900.dp, 700.dp))))
        }
        val changes = WindowLayoutChanges()
        val writes = PendingWrites(backgroundScope)
        backgroundScope.launch { store.autosave(controller, writes, layout, layoutChanges = changes) }
        advanceTimeBy(TAB_SESSION_SAVE_DEBOUNCE_MS + 100)
        runCurrent()
        val readsAfterFirstSave = layoutReads

        // A drag: a move event every frame for half a second.
        repeat(30) { i ->
            position = DpOffset((10 + i * 10).dp, 20.dp)
            changes.changed()
            Snapshot.sendApplyNotifications()
            advanceTimeBy(16)
            runCurrent()
        }
        assertEquals(readsAfterFirstSave, layoutReads)

        advanceTimeBy(TAB_SESSION_SAVE_DEBOUNCE_MS + 100)
        runCurrent()
        assertEquals(readsAfterFirstSave + 1, layoutReads)
        assertEquals(WindowBounds(300.dp, 20.dp, 900.dp, 700.dp), store.load()?.windows?.first()?.bounds)
    }

    @Test
    fun `restore puts an off-screen first window at the default spot`() {
        val offScreen = WindowBounds(5000.dp, 4000.dp, 900.dp, 700.dp)
        val session = TabSession(
            windows = listOf(WindowSession(bounds = offScreen, activeIndex = 1, tabs = listOf(home(), page("A")))),
        )

        val restored = newController()
        restored.startSession(OnLaunch.Restore, onboardingDone = true, session = session, decode = store::decode, onScreen = { it != offScreen })
        assertEquals(TabsController.DefaultWindowBounds, restored.main.bounds.value)
        // What the workspace is told to place it at.
        assertEquals(
            DpOffset(TabsController.DefaultWindowBounds.x, TabsController.DefaultWindowBounds.y),
            restoredLayout(restored, groupOf = { it.key() }).groups.single().position,
        )

        // "When the app opens: Home" still brings back the first window's bounds, checked the same way.
        val home = newController()
        home.startSession(OnLaunch.Home, onboardingDone = true, session = session, decode = store::decode, onScreen = { it != offScreen })
        assertEquals(TabsController.DefaultWindowBounds, home.main.bounds.value)
    }
}
