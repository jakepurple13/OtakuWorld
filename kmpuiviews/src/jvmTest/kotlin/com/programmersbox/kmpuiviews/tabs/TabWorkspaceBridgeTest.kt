package com.programmersbox.kmpuiviews.tabs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.presentation.Screen
import dev.nucleusframework.window.tao.ApplicationScope
import dev.nucleusframework.window.tao.Tab
import dev.nucleusframework.window.tao.TabWindowGroup
import dev.nucleusframework.window.tao.TabWorkspace
import dev.nucleusframework.window.tao.TaoApplication
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TabWorkspaceBridgeTest {

    private val controller = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )
    private val workspace = TabWorkspace()
    private val bridge = TabWorkspaceBridge(controller, workspace)

    private fun title(name: String) = Screen.DetailsScreen.Details(
        title = name,
        description = "d",
        url = "url-$name",
        imageUrl = "img-$name",
        source = "src",
    )

    private val first get() = controller.windows.first()
    private val homeId get() = first.tabs.first().id

    /** `Tab` only needs the scope as a receiver; nothing here runs a Tao application. */
    private object App : ApplicationScope {
        override fun exitApplication() = Unit
        override val taoApplication: TaoApplication get() = error("Not used by Tab")
    }

    /** What the app's window host does: every controller tab declared once, in one flat keyed loop. */
    @Composable
    private fun Declarations() {
        controller.windows.flatMap { window -> window.tabs.map { window.id to it.id } }.forEach { (window, tab) ->
            key(tab.v, bridge.declaration(tab)) {
                with(App) { Tab(workspace, id = tab.key(), title = tab.key(), group = bridge.groupIdFor(window)) {} }
            }
        }
    }

    /** What the app's effects do: mirror every workspace change, let the declarations follow, until it settles. */
    private fun ComposeUiTest.settle() {
        repeat(3) {
            waitForIdle()
            bridge.onWorkspaceChanged()
        }
        waitForIdle()
    }

    private fun ComposeUiTest.start(): ComposeUiTest = apply {
        setContent { Declarations() }
        settle()
    }

    private fun groupOf(window: WindowId): TabWindowGroup = workspace.group(bridge.groupIdFor(window))!!

    private fun assertHomeFirstEverywhere() {
        controller.windows.forEach { window ->
            assertTrue(window.tabs.first().pinned, "window ${window.id} starts with Home")
            assertEquals(1, window.tabs.count { it.pinned }, "window ${window.id} has one Home")
        }
        workspace.groups.forEach { group ->
            val window = assertNotNull(bridge.windowFor(group), "group ${group.id} has a window")
            assertEquals(window.tabs.map { it.id.key() }, group.ids, "group ${group.id} matches its window")
        }
        assertEquals(controller.windows.size, workspace.groups.size)
    }

    @Test
    fun keys() {
        assertEquals("t7", TabId(7).key())
        assertEquals("w3", WindowId(3).key())
    }

    @Test
    fun newWindowFromTearOffGetsHomeAtIndexZero() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        controller.open(title("B"), TabOpenMode.Foreground, a)
        settle()

        val torn = workspace.tearOff(a.key(), Rect(100f, 100f, 900f, 700f), 1f)!!
        settle()

        assertEquals(2, controller.windows.size)
        val window = controller.windowOf(a)
        assertSame(window, bridge.windowFor(torn))
        assertTrue(window.tabs[0].pinned)
        assertEquals(a, window.tabs[1].id)
        assertEquals(window.tabs[0].id.key(), workspace.tabsOf(torn).first().id)
        assertEquals(a.key(), torn.selectedId)
        assertHomeFirstEverywhere()
    }

    @Test
    fun homeStaysFirstAfterReorder() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        settle()

        workspace.reorder(homeId.key(), 2)
        workspace.reorder(b.key(), 0)
        settle()

        assertEquals(listOf(homeId, b, a).map { it.key() }, groupOf(first.id).ids)
        assertEquals(listOf(homeId, b, a), first.tabs.map { it.id })
        assertHomeFirstEverywhere()
    }

    @Test
    fun closingHomeInWorkspaceIsRefused() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        settle()

        workspace.close(homeId.key())
        settle()

        assertNotNull(workspace.tab(homeId.key()))
        assertEquals(listOf(homeId, a).map { it.key() }, groupOf(first.id).ids)
        assertEquals(listOf(homeId, a), first.tabs.map { it.id })
        assertTrue(controller.recentlyClosed.isEmpty())
        assertHomeFirstEverywhere()
    }

    @Test
    fun tabMovedToAnotherGroupMirrorsIntoController() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        settle()
        val target = workspace.tearOff(b.key(), Rect(0f, 0f, 800f, 600f), 1f)!!
        settle()
        val source = first.id
        val events = mutableListOf<TabEvent>()
        controller.addListener { it?.let(events::add) }

        workspace.move(a.key(), target, 1)
        settle()

        val window = bridge.windowFor(target)!!
        assertSame(window, controller.windowOf(a))
        assertTrue(TabEvent.Moved(a, source, window.id) in events)
        assertEquals(a, window.activeId.value)
        assertHomeFirstEverywhere()
    }

    @Test
    fun closingLastNonHomeTabOfAWindowClosesTheWindow() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        settle()
        val torn = workspace.tearOff(b.key(), Rect(0f, 0f, 800f, 600f), 1f)!!
        settle()
        val tornWindow = bridge.windowFor(torn)!!.id

        workspace.close(b.key())
        settle()

        assertEquals(listOf(first.id), controller.windows.map { it.id })
        assertTrue(controller.windows.none { it.id == tornWindow })
        assertEquals(listOf(title("B")), controller.recentlyClosed.map { it.current })
        assertEquals(1, workspace.groups.size)
        assertEquals(listOf(homeId, a).map { it.key() }, workspace.groups.single().ids)
        assertHomeFirstEverywhere()
    }

    @Test
    fun closingAWindowWhoseBackgroundTabIsPlayingStopsBackgroundRun() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        settle()
        val torn = workspace.tearOff(b.key(), Rect(0f, 0f, 800f, 600f), 1f)!!
        settle()
        val window = bridge.windowFor(torn)!!.id
        val c = controller.open(title("C"), TabOpenMode.Background, b)
        settle()
        assertEquals(c, controller.backgroundRunOf(window))
        controller.windowOf(c).tabs.first { it.id == c }.playing.value = true

        // The window's close button: the window itself closes, with its tabs.
        controller.closeWindow(window)
        bridge.pushToWorkspace()
        settle()

        assertTrue(controller.windows.none { it.id == window })
        assertNull(controller.backgroundRunOf(window))
        assertTrue(title("C") in controller.recentlyClosed.map { it.current })
        assertTrue(title("B") in controller.recentlyClosed.map { it.current })
        assertEquals(listOf(homeId, a), first.tabs.map { it.id })
        assertHomeFirstEverywhere()
    }

    @Test
    fun closingHomeInAHomeOnlySoleWindowRequestsLastWindowClose() = runComposeUiTest {
        // The app's handler: the sole window is not closed here, the quit path decides (Task 7).
        val requested = mutableListOf<WindowId>()
        bridge.onWindowCloseRequest = { requested += it }
        start()
        val window = first.id

        workspace.close(homeId.key())
        settle()

        assertEquals(listOf(window), requested)
        // Not closed by the request: the Home is declared again, so the window stays usable if the quit is cancelled.
        assertEquals(listOf(window), controller.windows.map { it.id })
        assertEquals(listOf(homeId.key()), groupOf(window).ids)
        assertTrue(controller.recentlyClosed.isEmpty())
        assertHomeFirstEverywhere()
    }

    @Test
    fun controllerMoveNotYetPushedIsNotRevertedByAWorkspaceChange() = runComposeUiTest {
        start()
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        settle()
        val torn = workspace.tearOff(b.key(), Rect(0f, 0f, 800f, 600f), 1f)!!
        settle()
        val second = bridge.windowFor(torn)!!.id

        // The controller moves A to the second window; before that is pushed, the user selects a tab in the workspace.
        controller.move(a, second, 1)
        workspace.select(homeId.key())
        bridge.onWorkspaceChanged()
        settle()

        assertEquals(second, controller.windowOf(a).id)
        assertTrue(a.key() in groupOf(second).ids)
        assertHomeFirstEverywhere()
    }

    @Test
    fun closingHomeInAHomeOnlyWindowAmongOthersClosesThatWindow() = runComposeUiTest {
        start()
        val home = homeId
        val a = controller.open(title("A"), TabOpenMode.Foreground, home)
        settle()
        // A torn-off Home makes a Home-only window; the first window gets a fresh Home.
        val torn = workspace.tearOff(home.key(), Rect(0f, 0f, 800f, 600f), 1f)!!
        settle()
        val homeOnly = bridge.windowFor(torn)!!.id
        assertEquals(listOf(home.key()), groupOf(homeOnly).ids)

        workspace.close(home.key())
        settle()

        assertEquals(listOf(controller.windowOf(a).id), controller.windows.map { it.id })
        assertEquals(1, workspace.groups.size)
        assertTrue(controller.recentlyClosed.isEmpty())
        assertHomeFirstEverywhere()
    }

    @Test
    fun tearingOffTheLastNonHomeTabClosesTheHomeOnlySourceWindowWhenOthersExist() = runComposeUiTest {
        start()
        val home = homeId
        val a = controller.open(title("A"), TabOpenMode.Foreground, home)
        settle()

        // A tear-off always makes another window, so the source is never the sole window here.
        val torn = workspace.tearOff(a.key(), Rect(0f, 0f, 800f, 600f), 1f)!!
        settle()

        val window = controller.windows.single()
        assertSame(window, bridge.windowFor(torn))
        assertEquals(a, window.tabs[1].id)
        assertNull(workspace.tab(home.key()))
        assertEquals(listOf(torn), workspace.groups.toList())
        assertTrue(controller.recentlyClosed.isEmpty())
        assertHomeFirstEverywhere()
    }

    @Test
    fun noWindowIsEverLeftWithoutHome() = runComposeUiTest {
        // As the app does it: the last window is never closed by a request, quitting is asked instead.
        bridge.onWindowCloseRequest = { if (controller.windows.size > 1) controller.closeWindow(it) }
        start()
        // Three windows, three tabs each besides Home.
        val tabs = (0 until 9).map { controller.open(title("T$it"), TabOpenMode.Foreground, homeId) }
        settle()
        workspace.tearOff(tabs[3].key(), Rect(0f, 0f, 800f, 600f), 1f)
        settle()
        workspace.tearOff(tabs[6].key(), Rect(40f, 40f, 840f, 640f), 1f)
        settle()
        val second = controller.windowOf(tabs[3]).id
        val third = controller.windowOf(tabs[6]).id
        listOf(4, 5).forEach { controller.move(tabs[it], second, 9) }
        listOf(7, 8).forEach { controller.move(tabs[it], third, 9) }
        bridge.pushToWorkspace()
        settle()
        assertEquals(3, workspace.groups.size)
        assertHomeFirstEverywhere()

        val random = Random(2026)
        repeat(50) { step ->
            val groups = workspace.groups
            assertTrue(controller.windows.isNotEmpty(), "step $step: a window is left")
            assertTrue(groups.isNotEmpty(), "step $step: a group is left")
            val group = groups.random(random)
            val id = group.ids.random(random)
            when (random.nextInt(3)) {
                0 -> workspace.reorder(id, random.nextInt(group.ids.size))
                1 -> {
                    val to = groups.random(random)
                    workspace.move(id, to, random.nextInt(to.ids.size + 1))
                }
                else -> workspace.close(id)
            }
            settle()
            runCatching { assertHomeFirstEverywhere() }
                .onFailure { throw AssertionError("step $step", it) }
        }
    }
}
