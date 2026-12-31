package com.programmersbox.anime.shared

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlin.test.Test
import kotlin.test.assertEquals

class OpenInsteadOfPlayerTest {
    private val navigation = Navigation3Actions()

    private fun episode(number: Int) = VideoScreen("https://cdn/$number.mp4", "Episode $number", false, "", episodeUrl = "https://site/$number")

    @Test
    fun the_first_player_opens_on_top() {
        navigation.navigate(Screen.HistoryScreen)

        navigation.openInsteadOfPlayer(episode(1))

        assertEquals(listOf(Screen.RecentScreen, Screen.HistoryScreen, episode(1)), navigation.backStack.toList())
    }

    @Test
    fun the_next_episode_takes_the_place_of_the_last() {
        navigation.navigate(Screen.HistoryScreen)
        repeat(3) { navigation.openInsteadOfPlayer(episode(it)) }

        assertEquals(listOf(Screen.RecentScreen, Screen.HistoryScreen, episode(2)), navigation.backStack.toList())
        navigation.popBackStack()
        assertEquals(Screen.HistoryScreen, navigation.backStack.last())
    }

    @Test
    fun another_page_takes_its_place_too() {
        navigation.openInsteadOfPlayer(episode(1))

        navigation.openInsteadOfPlayer(Screen.HistoryScreen)

        assertEquals(listOf(Screen.RecentScreen, Screen.HistoryScreen), navigation.backStack.toList())
    }

    @Test
    fun a_page_takes_the_place_of_the_player_that_asked() {
        navigation.openInsteadOfPlayer(episode(1))

        navigation.openInsteadOf(episode(1), Screen.HistoryScreen)

        assertEquals(listOf(Screen.RecentScreen, Screen.HistoryScreen), navigation.backStack.toList())
    }

    @Test
    fun a_late_page_leaves_the_next_episode_alone() {
        navigation.openInsteadOfPlayer(episode(1))
        navigation.openInsteadOfPlayer(episode(2))

        navigation.openInsteadOf(episode(1), Screen.HistoryScreen)

        assertEquals(listOf(Screen.RecentScreen, episode(2)), navigation.backStack.toList())
    }
}
