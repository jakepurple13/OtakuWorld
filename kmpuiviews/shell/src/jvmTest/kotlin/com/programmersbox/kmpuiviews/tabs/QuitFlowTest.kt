package com.programmersbox.kmpuiviews.tabs

import com.programmersbox.kmpuiviews.motion.FadeOutMotion
import com.programmersbox.kmpuiviews.motion.QuitController
import com.programmersbox.kmpuiviews.motion.QuitHost
import com.programmersbox.kmpuiviews.motion.QuitPlan
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuitFlowTest {

    private val controller = TabsController(
        homeNav = TabNavigation3Actions(Screen.RecentScreen),
        keys = TabKeys(listOf(CoreTabKeyProvider)),
        prefs = TabPrefsSnapshot(clickOpensNewTab = false),
    )
    private var exits = 0
    private var quitting = false
    private val quit = QuitController({ QuitPlan(FadeOutMotion, QuitHost.Overlay) }, { null }, { exits++ })
    private val flow = QuitFlow(
        controller = controller,
        quit = quit,
        confirmEnabled = { true },
        isQuitting = { quitting },
    )

    private fun title(name: String) = Screen.DetailsScreen.Details(
        title = name,
        description = "d",
        url = "url-$name",
        imageUrl = "img-$name",
        source = "src",
    )

    private val first get() = controller.windows.first()
    private val homeId get() = first.tabs.first().id

    /** A second window holding Home and one tab: 3 tabs across 2 windows. */
    private fun secondWindow(): WindowId = controller.windowOf(controller.open(title("A"), TabOpenMode.NewWindow, homeId)).id

    @Test
    fun `closing a non-last window does not quit`() {
        val second = secondWindow()

        flow.onWindowCloseRequest(second)

        assertEquals(listOf(first.id), controller.windows.map { it.id })
        assertEquals(QuitController.State.Idle, quit.state)
        assertFalse(flow.asking)
    }

    @Test
    fun `last window closed requests quit`() {
        flow.onWindowCloseRequest(first.id)

        assertIs<QuitController.State.Playing>(quit.state)
        // Its tabs stay for the saved session; the quit closes the window.
        assertEquals(1, controller.windows.size)
    }

    @Test
    fun `quit with 3 tabs across 2 windows asks to confirm`() {
        secondWindow()

        flow.requestQuit(QuitSource.OsQuit)

        assertTrue(flow.asking)
        assertEquals(QuitController.State.Idle, quit.state)
    }

    @Test
    fun `cancel on confirm keeps all windows and tabs`() {
        secondWindow()
        val before = controller.windows.map { window -> window.id to window.tabs.map { it.id } }

        flow.requestQuit(QuitSource.OsQuit)
        flow.cancel()

        assertFalse(flow.asking)
        assertEquals(QuitController.State.Idle, quit.state)
        assertEquals(before, controller.windows.map { window -> window.id to window.tabs.map { it.id } })
        assertTrue(controller.recentlyClosed.isEmpty())
    }

    @Test
    fun `system quit asking every window keeps them all for one confirm`() {
        val second = secondWindow()
        val before = controller.windows.map { window -> window.id to window.tabs.map { it.id } }

        // A system quit asks each window to close, newest first.
        quitting = true
        flow.onWindowCloseRequest(second)
        flow.onWindowCloseRequest(first.id)

        assertTrue(flow.asking)
        assertEquals(0, flow.askAgain)
        assertEquals(before, controller.windows.map { window -> window.id to window.tabs.map { it.id } })
        assertTrue(controller.recentlyClosed.isEmpty())

        flow.confirm()
        assertIs<QuitController.State.Playing>(quit.state)
        assertEquals(0, exits)
    }

    @Test
    fun `system quit without a confirm plays the quit motion once`() {
        quitting = true
        flow.onWindowCloseRequest(first.id)
        // A second window's request in the same quit must not skip the motion.
        flow.onWindowCloseRequest(first.id)

        assertIs<QuitController.State.Playing>(quit.state)
        assertEquals(0, exits)
    }

    @Test
    fun `quit motion stays in the window focused when the quit started`() {
        val second = secondWindow()
        controller.focus(second)

        flow.requestQuit(QuitSource.OsQuit)
        flow.confirm()
        controller.focus(first.id)

        assertEquals(second, flow.motionWindow)
    }

    @Test
    fun `close window shortcut on the last window requests quit`() {
        controller.onWindowCloseRequest = flow::onWindowCloseRequest

        controller.perform(TabShortcut.CloseWindow, first)

        assertIs<QuitController.State.Playing>(quit.state)
    }

    @Test
    fun `dialogs stay in the oldest window until it closes`() {
        val second = secondWindow()
        controller.focus(second)
        assertEquals(first.id, dialogHostWindow(controller.windows))

        val firstId = first.id
        controller.closeWindow(firstId)
        assertEquals(second, dialogHostWindow(controller.windows))
    }

    @Test
    fun `system quit through the helper window asks once and cancel closes nothing`() {
        secondWindow()
        val before = controller.windows.map { window -> window.id to window.tabs.map { it.id } }

        flow.onSystemQuit()
        assertTrue(flow.asking)
        flow.cancel()

        assertEquals(QuitController.State.Idle, quit.state)
        assertEquals(before, controller.windows.map { window -> window.id to window.tabs.map { it.id } })
        assertTrue(controller.recentlyClosed.isEmpty())
        assertEquals(0, exits)
    }

    @Test
    fun `system quit through the helper window with few tabs plays the quit motion`() {
        flow.onSystemQuit()

        assertIs<QuitController.State.Playing>(quit.state)
        assertEquals(1, controller.windows.size)
    }

    @Test
    fun `second OS quit while the quit motion plays does not exit early`() {
        flow.onSystemQuit()
        assertIs<QuitController.State.Playing>(quit.state)

        flow.onSystemQuit()
        flow.requestQuit(QuitSource.OsQuit)

        assertIs<QuitController.State.Playing>(quit.state)
        assertEquals(0, exits)
    }

    @Test
    fun `closing a window during the quit motion keeps its tabs for the save`() {
        val second = secondWindow()
        val before = controller.windows.map { window -> window.id to window.tabs.map { it.id } }
        flow.onSystemQuit()
        flow.confirm()
        assertIs<QuitController.State.Playing>(quit.state)

        flow.onWindowCloseRequest(second)

        assertEquals(before, controller.windows.map { window -> window.id to window.tabs.map { it.id } })
        assertTrue(controller.recentlyClosed.isEmpty())
        assertEquals(0, exits)
    }
}
