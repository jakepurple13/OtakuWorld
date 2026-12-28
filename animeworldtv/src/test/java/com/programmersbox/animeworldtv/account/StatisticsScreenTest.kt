package com.programmersbox.animeworldtv.account

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.tvColors
import com.programmersbox.favoritesdatabase.ActivityDao
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HeatMapItem
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoCount
import com.programmersbox.kmpuiviews.presentation.settings.accountinfo.AccountInfoViewModel
import com.programmersbox.kmpuiviews.utils.KmpHeat
import com.programmersbox.supabaseintegration.auth.AuthManager
import com.programmersbox.supabaseintegration.auth.AuthState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.toKotlinLocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class StatisticsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var backs = 0

    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun viewModel(favorites: Int, episodes: Int, days: List<HeatMapItem>) = AccountInfoViewModel(
        itemDao = proxy<ItemDao> { method, _ ->
            when (method) {
                "getAllFavoritesCount" -> flowOf(favorites)
                "getAllChaptersCount" -> flowOf(episodes)
                else -> error(method)
            }
        },
        heatMapDao = proxy<HeatMapDao> { method, _ ->
            when (method) {
                "getDailyAverage" -> flowOf(if (days.isEmpty()) 0 else 2)
                "getAllHeatMaps" -> flowOf(days)
                "getHighestActiveCountItem" -> flowOf(days.maxByOrNull { it.count })
                else -> error(method)
            }
        },
        activityDao = proxy<ActivityDao> { method, _ -> if (method == "observeActivity") flowOf(null) else error(method) },
        authManager = proxy<AuthManager> { method, _ ->
            if (method == "getAuthState") MutableStateFlow(AuthState.Unauthenticated) else error(method)
        },
        // Reading them could name titles
        providers = emptyList(),
    )

    private fun show(viewModel: AccountInfoViewModel) {
        compose.setContent { TvTheme { StatisticsContent(viewModel.accountInfo) { backs++ } } }
        compose.runUntil { compose.onAllNodes(hasText("Go back") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun statistics() {
        val today = LocalDate.now()
        // Years of days, of which the latest weeks are drawn
        val days = listOf(today.minusYears(3) to 9, today.minusDays(1) to 4, today to 1)
            .map { (date, count) -> HeatMapItem(date.toKotlinLocalDate(), count) }
        show(viewModel(favorites = 42, episodes = 137, days))
        compose.runUntil { shows("42") }
        assertTrue(shows("Favorites"))
        assertTrue(shows("137"))
        assertTrue(shows("Episodes watched"))
        assertFalse(shows("hapter"))
        assertTrue(shows("Most on one day: 9 episodes"))
        // Nothing measured it
        assertFalse(shows("Time watched"))

        val map = compose.onNode(hasContentDescription("Episodes for each day", substring = true)).getUnclippedBoundsInRoot()
        assertTrue("$map", map.right <= 912.dp && map.left >= 88.dp)
        val button = compose.onNode(hasText("Go back")).getUnclippedBoundsInRoot()
        assertTrue("$button", button.top >= map.bottom && button.bottom <= 512.dp)
        compose.press(Key.DirectionCenter)
        assertEquals(1, backs)
    }

    @Test
    fun without_favorites() {
        show(viewModel(favorites = 0, episodes = 0, emptyList()))
        compose.runUntil { shows("Watch an episode") }
        assertTrue(shows("Favorites"))
        assertFalse(shows("Most on one day"))
    }

    @Test
    fun nothing_is_claimed_before_it_is_known() {
        var info by mutableStateOf(AccountInfoCount.Empty)
        compose.setContent { TvTheme { StatisticsContent(info) {} } }
        compose.waitForIdle()
        assertFalse(shows("Favorites"))
        info = AccountInfoCount.Empty.copy(localFavorites = 1, timeSpentDoing = "3h 25m")
        compose.waitForIdle()
        assertTrue(shows("Favorite"))
        assertTrue(shows("3h 25m"))
        assertTrue(shows("Time watched"))
    }

    // Black on black there
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun days_without_episodes_can_be_seen() {
        val today = LocalDate.now()
        val info = AccountInfoCount.Empty.copy(heatMaps = listOf(KmpHeat(today.toKotlinLocalDate(), 1.0, 1)))
        compose.setContent { TvTheme(colors = tvColors(TvThemeColor.entries.first(), Color.Red, amoled = true)) { StatisticsContent(info) {} } }
        compose.waitForIdle()
        val picture = compose.onNode(hasContentDescription("Episodes for each day", substring = true)).captureToImage().toPixelMap()
        val empty = List(31) { week -> List(7) { day -> picture[48 + week * 24 + 10, 22 + day * 24 + 10] } }.flatten()
        assertTrue("${empty.distinct()}", empty.none { it == Color.Black || it.alpha == 0f })
        // Faint, or they would look like days with episodes
        assertTrue("${empty.distinct()}", empty.all { it.luminance() < .1f })
    }

    @Test
    fun the_grid() {
        // A Wednesday
        val last = LocalDate.of(2026, 12, 23)
        val counts = mapOf(last to 8, LocalDate.of(2026, 12, 1) to 1, LocalDate.of(2026, 11, 30) to 4, last.minusYears(1) to 99)
        val grid = heatGrid(counts, weeks = 5, Locale.GERMANY)
        // Weeks start on Monday there
        assertEquals(4 * 7 + 3, grid.days.size)
        assertEquals(HeatDay(4, 2, 4), grid.days.last())
        assertEquals(listOf(HeatDay(1, 0, 2), HeatDay(1, 1, 1), HeatDay(4, 2, 4)), grid.days.filter { it.level > 0 })
        assertEquals(listOf(1), grid.months.map { it.first })
        val english = heatGrid(counts, weeks = 5, Locale.US)
        assertEquals(HeatDay(4, 3, 4), english.days.last())
        assertEquals("Episodes for each day. November: 4 episodes on 1 day. December: 9 episodes on 2 days.", english.description)
        assertEquals("Episodes for each day. None in the last 5 weeks.", heatGrid(mapOf(last to 0), 5, Locale.US).description)
    }
}
