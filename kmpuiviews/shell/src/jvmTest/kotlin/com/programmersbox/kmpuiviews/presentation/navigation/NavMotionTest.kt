package com.programmersbox.kmpuiviews.presentation.navigation

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.TabSwitch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavMotionTest {
    @Test
    fun recentToSettingsGoesForward() =
        assertEquals(1, tabDirection(TabSwitch(Screen.RecentScreen, Screen.Settings), AndroidTabOrder))

    @Test
    fun settingsToRecentGoesBack() =
        assertEquals(-1, tabDirection(TabSwitch(Screen.Settings, Screen.RecentScreen), AndroidTabOrder))

    @Test
    fun middleToMiddleSlidesFromRight() =
        assertEquals(1, tabDirection(TabSwitch(Screen.FavoriteScreen, Screen.CustomListScreen), AndroidTabOrder))

    @Test
    fun middleToMiddleBackSlidesFromLeft() =
        assertEquals(-1, tabDirection(TabSwitch(Screen.FavoriteScreen, Screen.CustomListScreen), AndroidTabOrder, isPop = true))

    @Test
    fun noSwitchNoPager() =
        assertNull(tabDirection(null, AndroidTabOrder))

    @Test
    fun onboardingIsNotATab() =
        assertNull(tabDirection(TabSwitch(Screen.OnboardingScreen, Screen.RecentScreen), AndroidTabOrder))

    @Test
    fun noOrderNoPager() =
        assertNull(tabDirection(TabSwitch(Screen.RecentScreen, Screen.Settings), null))

    @Test
    fun tabSwitchWinsOverKind() =
        assertEquals(NavMotion.Pager(1), selectMotion(1, isPop = false, entering = NavMotionKind.CoverDive, leaving = null))

    @Test
    fun pushUsesEnteringKind() =
        assertEquals(NavMotion.Of(NavMotionKind.SheetRise), selectMotion(null, false, NavMotionKind.SheetRise, NavMotionKind.SlideUp))

    @Test
    fun popUsesLeavingKind() =
        assertEquals(NavMotion.Of(NavMotionKind.SlideUp), selectMotion(null, true, NavMotionKind.SheetRise, NavMotionKind.SlideUp))

    @Test
    fun noKindIsDefault() =
        assertEquals(NavMotion.Default, selectMotion(null, false, null, null))

    @Test
    fun scenePickWithSameTopPushIsDefault() =
        assertEquals(
            NavMotion.Default,
            selectMotion(1, isPop = false, entering = NavMotionKind.SheetRise, leaving = NavMotionKind.SlideUp, topChanged = false),
        )

    @Test
    fun scenePickWithSameTopPopIsDefault() =
        assertEquals(
            NavMotion.Default,
            selectMotion(-1, isPop = true, entering = NavMotionKind.SheetRise, leaving = NavMotionKind.SlideUp, topChanged = false),
        )

    @Test
    fun listOrderRanksByPosition() {
        val order = listTabOrder(listOf(Screen.RecentScreen, Screen.NotificationScreen, Screen.CustomListScreen, Screen.Settings))
        assertEquals(1, order(Screen.NotificationScreen))
        assertEquals(2, order(Screen.CustomListScreen))
        assertNull(order(Screen.FavoriteScreen))
    }

    @Test
    fun railListsToNotificationsGoesUp() {
        val order = listTabOrder(listOf(Screen.RecentScreen, Screen.NotificationScreen, Screen.CustomListScreen, Screen.Settings))
        assertEquals(-1, tabDirection(TabSwitch(Screen.CustomListScreen, Screen.NotificationScreen), order))
        assertEquals(1, tabDirection(TabSwitch(Screen.NotificationScreen, Screen.CustomListScreen), order))
    }
}
