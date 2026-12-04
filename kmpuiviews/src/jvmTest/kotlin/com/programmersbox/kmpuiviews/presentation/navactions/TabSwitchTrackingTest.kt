package com.programmersbox.kmpuiviews.presentation.navactions

import com.programmersbox.kmpuiviews.presentation.Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TabSwitchTrackingTest {

    @Test fun `switching tabs records from and to`() {
        val a = Navigation3Actions(); a.settings()
        assertEquals(TabSwitch(Screen.RecentScreen, Screen.Settings), a.navBackStack.lastTabSwitch)
    }

    @Test fun `push clears the switch`() {
        val a = Navigation3Actions(); a.settings(); a.appearance()
        assertNull(a.navBackStack.lastTabSwitch)
    }

    @Test fun `same tab again is not a switch`() {
        val a = Navigation3Actions(); a.settings(); a.settings()
        assertNull(a.navBackStack.lastTabSwitch)
    }

    @Test fun `back out of a tab root records the switch`() {
        val a = Navigation3Actions(); a.homeScreenNavigate(Screen.FavoriteScreen); a.popBackStack()
        assertEquals(TabSwitch(Screen.FavoriteScreen, Screen.RecentScreen), a.navBackStack.lastTabSwitch)
    }

    @Test fun `back inside a tab is not a switch`() {
        val a = Navigation3Actions(); a.settings(); a.appearance(); a.popBackStack()
        assertNull(a.navBackStack.lastTabSwitch)
    }

    @Test fun `peek back from a tab root predicts the switch`() {
        val a = Navigation3Actions(); a.settings()
        assertEquals(TabSwitch(Screen.Settings, Screen.RecentScreen), a.navBackStack.peekBackTabSwitch())
    }

    @Test fun `peek back with a pushed page predicts none`() {
        val a = Navigation3Actions(); a.settings(); a.appearance()
        assertNull(a.navBackStack.peekBackTabSwitch())
    }

    @Test fun `peek back on the root predicts none`() {
        assertNull(Navigation3Actions().navBackStack.peekBackTabSwitch())
    }

    @Test fun `popTo across tabs records the switch`() {
        val a = Navigation3Actions(); a.settings(); a.popBackStack(Screen.RecentScreen, false)
        assertEquals(TabSwitch(Screen.Settings, Screen.RecentScreen), a.navBackStack.lastTabSwitch)
    }

    @Test fun `removeFromAll clears the switch`() {
        val a = Navigation3Actions(); a.settings(); a.remove(Screen.FavoriteScreen)
        assertNull(a.navBackStack.lastTabSwitch)
    }
}
