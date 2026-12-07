package com.programmersbox.kmpuiviews.tabs

import com.programmersbox.kmpuiviews.utils.tabShortcutCaps
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabWindowsTest {

    private val controller = TabsController(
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

    private val main get() = controller.windows.first()
    private val homeId get() = main.tabs.first().id
    private val bounds = WindowBounds(0.dp, 0.dp, 800.dp, 600.dp)

    @Test
    fun newWindowAndOpenInNewWindowAlwaysOpenAWindow() {
        // The tear-out setting is gone: ⌘N and "Open in new window" always open one.
        controller.perform(TabShortcut.NewWindow, main)
        assertEquals(2, controller.windows.size)
        controller.open(title("B"), TabOpenMode.NewWindow, homeId)
        assertEquals(3, controller.windows.size)
    }

    @Test
    fun shortcutsListAlwaysShowsNewWindow() {
        assertTrue(tabShortcutCaps(isMac = true).any { it.first == "New window" })
        assertTrue(tabShortcutCaps(isMac = false).any { it.first == "New window" })
    }

    @Test
    fun newWindowShortcutOpensNewTabPageNextToItsOwnHome() {
        controller.perform(TabShortcut.NewWindow, main)

        assertEquals(2, controller.windows.size)
        val second = controller.windows[1]
        assertEquals(listOf<NavKey>(Screen.RecentScreen, NewTabRoute), second.tabs.map { it.current })
        assertEquals(listOf(true, false), second.tabs.map { it.pinned })
        assertEquals(second.tabs[1].id, second.activeId.value)
        assertEquals(second.id, controller.focusedWindow)
    }

    @Test
    fun closeWindowShortcutIgnoredOnLastWindow() {
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        controller.perform(TabShortcut.CloseWindow, main)
        assertEquals(listOf(homeId, a), main.tabs.map { it.id })

        val tornId = controller.tearOut(a, bounds)
        val w = controller.windows.first { it.id == tornId }
        controller.perform(TabShortcut.CloseWindow, w)
        assertEquals(listOf(main.id), controller.windows.map { it.id })
    }

    @Test
    fun closingTornWindowRecordsItsTabs() {
        // Keeps the first window open: a window left with only its Home closes.
        val keep = controller.open(title("K"), TabOpenMode.Foreground, homeId)
        val a = controller.open(title("A"), TabOpenMode.Foreground, keep)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        val c = controller.open(title("C"), TabOpenMode.Foreground, b)
        val torn = controller.tearOut(a, bounds)
        controller.move(b, torn, 2)
        controller.move(c, torn, 3)
        controller.activate(b)

        controller.closeWindow(torn)

        assertEquals(listOf(main.id), controller.windows.map { it.id })
        assertEquals(main.id, controller.focusedWindow)
        // Every tab is recorded; the active one last, so ⌘⇧T brings it back first.
        assertEquals(listOf<NavKey>(title("B"), title("C"), title("A")), controller.recentlyClosed.map { it.current })
    }

    @Test
    fun closeWindowClosesAnyWindowWithItsTabs() {
        val first = main.id
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        val torn = controller.tearOut(b, bounds)

        controller.closeWindow(first)

        assertEquals(listOf(torn), controller.windows.map { it.id })
        assertEquals(torn, controller.focusedWindow)
        // Its Home is not recorded.
        assertEquals(listOf<NavKey>(title("A")), controller.recentlyClosed.map { it.current })
    }

    @Test
    fun activateFromBackgroundCloseDoesNotStealFocus() {
        val a = controller.open(title("A"), TabOpenMode.Foreground, homeId)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        val torn = controller.tearOut(a, bounds)
        controller.move(b, torn, 1)
        controller.focus(main.id)

        // The torn window's active tab closes while the main window has focus: its neighbor becomes active there.
        controller.close(b)

        assertEquals(a, controller.windows.first { it.id == torn }.activeId.value)
        assertEquals(main.id, controller.focusedWindow)

        // A user's activation still focuses its window.
        controller.activate(a)
        assertEquals(torn, controller.focusedWindow)
    }

    @Test
    fun crossWindowActivationRaisesItsWindowButBackgroundCloseDoesNot() {
        // Keeps the first window open: a window left with only its Home closes.
        val keep = controller.open(title("K"), TabOpenMode.Foreground, homeId)
        val a = controller.open(title("A"), TabOpenMode.Foreground, keep)
        val b = controller.open(title("B"), TabOpenMode.Foreground, a)
        val torn = controller.tearOut(a, bounds)
        controller.move(b, torn, 1)
        controller.activate(homeId)
        controller.focus(main.id)
        val beforeClose = controller.raiseRequest
        assertEquals(main.id, beforeClose?.window)

        // A close in the torn window activates its neighbor there without asking it forward.
        controller.close(b)
        assertTrue(controller.raiseRequest === beforeClose)

        // Going to a tab in the torn window asks its window forward.
        controller.goTo(a)
        assertEquals(torn, controller.focusedWindow)
        val request = controller.raiseRequest
        assertEquals(torn, request?.window)

        // Only the request's window raises, and only while the OS has another window focused.
        assertTrue(shouldRaise(request, torn, osFocused = false))
        assertFalse(shouldRaise(request, torn, osFocused = true))
        assertFalse(shouldRaise(request, main.id, osFocused = false))
        assertFalse(shouldRaise(null, torn, osFocused = false))

        // Activating the same window again is a new request, so it raises again after the user left it.
        controller.activate(a)
        assertFalse(controller.raiseRequest === request)
    }

    @Test
    fun closedWindowForgetsItsUiState() {
        // Keeps the first window open: a window left with only its Home closes.
        val keep = controller.open(title("K"), TabOpenMode.Foreground, homeId)
        val a = controller.open(title("A"), TabOpenMode.Foreground, keep)
        val torn = controller.tearOut(a, bounds)
        controller.ui.contentHasFocus[torn] = true
        controller.motion.contentBounds[torn] = Rect(0f, 0f, 10f, 10f)

        controller.close(a)

        assertFalse(torn in controller.ui.contentHasFocus)
        assertFalse(torn in controller.motion.contentBounds)
    }

    @Test
    fun shouldConfirmQuitNeedsThreeTabsAndThePref() {
        assertFalse(shouldConfirmQuit(tabCount = 2, enabled = true))
        assertTrue(shouldConfirmQuit(tabCount = 3, enabled = true))
        assertTrue(shouldConfirmQuit(tabCount = 9, enabled = true))
        assertFalse(shouldConfirmQuit(tabCount = 9, enabled = false))
    }
}
